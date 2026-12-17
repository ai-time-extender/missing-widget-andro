package app.missingwidget.core.data.direct

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import app.missingwidget.core.data.BuildConfig
import app.missingwidget.core.data.api.ApiException
import app.missingwidget.core.data.api.MissingApi
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.CaseDetail
import app.missingwidget.core.model.CaseGeo
import app.missingwidget.core.model.CasePriority
import app.missingwidget.core.model.ChangesResponse
import app.missingwidget.core.model.ConsentRecord
import app.missingwidget.core.model.GeoGrade
import app.missingwidget.core.model.LatLng
import app.missingwidget.core.model.NearbyRequest
import app.missingwidget.core.model.NearbyResponse
import app.missingwidget.core.model.Origin
import app.missingwidget.core.model.PhotoSize
import app.missingwidget.core.model.Proximity
import app.missingwidget.core.model.RemoteConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 개인 테스트용: 서버 없이 폰이 경찰청 안전Dream Open API에서 직접 받는다.
 * - 전국 목록(최근 1년 실종 + 최근 실종경보)을 30분에 한 번만 받아 기기에 둔다.
 * - 동네 이름을 폰 안에서 좌표로 바꾸고, 근처 판단도 폰 안에서 한다. 위치는 어디에도 보내지 않는다.
 * - 인증키가 APK에 들어가므로 이 빌드는 다른 사람에게 주면 안 된다. 배포용은 서버를 거친다.
 */
@Singleton
class Safe182DirectApi @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val clock: Clock,
    private val geocoder: AreaGeocoder,
    private val statusStore: DirectStatusStore,
) : MissingApi {

    @Serializable
    private data class Snapshot(
        val fetchedAt: Long,
        val records: List<Safe182Record>,
        /** 건 ID → 이 기기가 처음 본 시각 */
        val firstSeen: Map<String, Long>,
    )

    override val isDemo: Boolean = false

    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = File(context.noBackupFilesDir, "direct")
    private val snapshotFile = File(dir, "records.json")
    private val inlinePhotoDir = File(dir, "inline-photos")
    @Volatile private var snapshot: Snapshot? = null
    private val zone = ZoneId.of("Asia/Seoul")

    override suspend fun nearby(request: NearbyRequest): NearbyResponse {
        val snap = refreshIfStale()
        val now = clock.millis()
        val origin = Origin("direct", "direct", LatLng(request.lat, request.lng))
        val radius = request.radiusKm * 1000
        val cards = snap.records.mapNotNull { r ->
            val point = geocoder.cached(r.area) ?: return@mapNotNull null
            toCard(r, point, snap.firstSeen[r.id] ?: now, now)
        }.filter { Proximity.isNear(origin, it.geo, radius) }
        val sorted = CasePriority.sort(cards, listOf(origin), now, LocalDate.now(clock.withZone(zone))).take(MAX_NEARBY)
        return NearbyResponse(version = snap.fetchedAt, generatedAt = now, cases = sorted)
    }

    /** 변경 목록 대신 매번 전체를 다시 맞춘다. 실제 호출은 30분 캐시가 막아 준다. */
    override suspend fun changes(since: Long): ChangesResponse =
        ChangesResponse(version = maxOf(since, clock.millis()), fullResync = true)

    override suspend fun caseDetail(id: String): CaseDetail {
        val snap = mutex.withLock { snapshot ?: loadSnapshot() } ?: throw ApiException(404, "없는 건")
        val r = snap.records.firstOrNull { it.id == id } ?: throw ApiException(404, "없는 건")
        val point = geocoder.cached(r.area) ?: LatLng(0.0, 0.0)
        val now = clock.millis()
        return CaseDetail(
            card = toCard(r, point, snap.firstSeen[r.id] ?: now, now),
            dressFull = r.dressFull,
            bodyFeatures = r.bodyFeatures,
            areaFull = "${r.area} 부근",
            addressFull = r.address,
            weightKg = r.weightKg,
            targetLabel = r.target,
        )
    }

    override suspend fun photo(token: String, size: PhotoSize): ByteArray {
        val result = runCatching {
            val raw = withContext(Dispatchers.IO) {
                if (token.startsWith(INLINE_PREFIX)) {
                    val f = File(inlinePhotoDir, token.removePrefix(INLINE_PREFIX))
                    Base64.decode(f.readText(), Base64.DEFAULT)
                } else {
                    client.newCall(Request.Builder().url(token).get().build()).execute().use { response ->
                        if (!response.isSuccessful) throw ApiException(response.code, "사진 HTTP ${response.code}")
                        val type = response.header("Content-Type").orEmpty()
                        if (type.isNotEmpty() && !type.startsWith("image")) throw ApiException(415, "사진 대신 $type")
                        response.body.bytes()
                    }
                }
            }
            downscale(raw, size.px) ?: throw ApiException(422, "사진을 열 수 없음")
        }
        result.exceptionOrNull()?.let { e ->
            if (e is CancellationException) throw e
            statusStore.update { it.copy(photoFail = it.photoFail + 1, lastPhotoError = describe(e)) }
            throw e
        }
        statusStore.update { it.copy(photoOk = it.photoOk + 1) }
        return result.getOrThrow()
    }

    override suspend fun config(): RemoteConfig = RemoteConfig()

    /** "지금 다시 받기": 다음 동기화에서 캐시를 건너뛴다. */
    fun invalidate() {
        snapshot = snapshot?.copy(fetchedAt = 0L) ?: loadSnapshot()?.copy(fetchedAt = 0L)
    }

    /** 서버가 없으므로 동의 기록은 기기 안에만 남는다. */
    override suspend fun recordConsent(record: ConsentRecord) = Unit

    private fun toCard(r: Safe182Record, point: LatLng, firstSeenAt: Long, now: Long): CaseCard {
        val occurred = runCatching { LocalDate.parse(r.occurredOn) }.getOrNull()
        val byDate = occurred?.plusDays(SEARCHING_DAYS)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
        val byAlert = if (r.fromAlert) firstSeenAt + ALERT_SEARCHING_MS else null
        return CaseCard(
            id = r.id,
            name = r.name,
            ageAtMissing = r.ageAtMissing,
            ageNow = r.ageNow,
            sex = r.sex,
            occurredOn = r.occurredOn,
            firstSeenAt = firstSeenAt,
            searchingNowUntil = listOfNotNull(byDate, byAlert).filter { it > now }.maxOrNull(),
            dressSummary = Safe182Parser.shortSummary(r.dressFull),
            heightCm = r.heightCm,
            geo = CaseGeo(
                lat = point.lat,
                lng = point.lng,
                grade = GeoGrade.C,
                uncertaintyMeters = if (r.dongLevel) GeoGrade.C.defaultUncertaintyMeters else SIGUNGU_UNCERTAINTY_M,
                areaLabel = r.areaLabel,
            ),
            photoToken = when {
                File(inlinePhotoDir, r.id).exists() -> INLINE_PREFIX + r.id
                else -> r.photoUrl
            },
        )
    }

    private suspend fun refreshIfStale(): Snapshot = mutex.withLock {
        val now = clock.millis()
        val current = snapshot ?: loadSnapshot()
        if (current != null && now - current.fetchedAt < REFRESH_MS) return@withLock current

        statusStore.update { it.copy(lastAttemptAt = now, geocoderAvailable = geocoder.isAvailable) }
        try {
            val today = LocalDate.now(clock.withZone(zone))
            val missing = fetchAll(MISSING_URL, alert = false) {
                add("detailDate1", today.minusDays(MISSING_WINDOW_DAYS).toString())
                add("detailDate2", today.toString())
            }
            var alertError: String? = null
            val alerts = runCatching {
                fetchAll(ALERT_URL, alert = true) { add("occrde", today.minusDays(ALERT_WINDOW_DAYS).format(BASIC_DATE)) }
            }.getOrElse { e ->
                if (e is CancellationException) throw e
                alertError = describe(e)
                FetchResult(emptyList(), 0, emptyList(), emptyMap())
            }

            val merged = LinkedHashMap<String, Safe182Record>()
            (alerts.records + missing.records).forEach { r -> merged.putIfAbsent(r.id, r) }
            val records = merged.values.sortedByDescending { it.occurredOn }.take(MAX_RECORDS)
            writeInlinePhotos(missing.inline + alerts.inline, records.mapTo(HashSet()) { it.id })

            geocoder.resolve(records.map { it.area }, budget = GEOCODE_BUDGET)
            var located = 0
            records.forEach { if (geocoder.cached(it.area) != null) located++ }

            val firstSeen = records.associate { it.id to (current?.firstSeen?.get(it.id) ?: now) }
            val next = Snapshot(fetchedAt = now, records = records, firstSeen = firstSeen)
            snapshot = next
            saveSnapshot(next)
            statusStore.update {
                it.copy(
                    lastSuccessAt = now,
                    received = records.size,
                    alerts = alerts.records.size,
                    skipped = missing.raw + alerts.raw - missing.records.size - alerts.records.size,
                    located = located,
                    notLocated = records.size - located,
                    withPhoto = records.count { r -> r.photoUrl != null || File(inlinePhotoDir, r.id).exists() },
                    lastError = null,
                    alertError = alertError,
                    fields = (missing.fields + alerts.fields).distinct().sorted(),
                )
            }
            next
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            statusStore.update { it.copy(lastError = describe(e)) }
            // 동기화 엔진이 재시도하고, 위젯은 "확인 지연"을 보이도록 실패로 올린다.
            throw if (e is IOException) e else IOException(describe(e), e)
        }
    }

    private class FetchResult(val records: List<Safe182Record>, val raw: Int, val fields: List<String>, val inline: Map<String, String>)

    private suspend fun fetchAll(url: String, alert: Boolean, params: FormBody.Builder.() -> Unit): FetchResult {
        val records = mutableListOf<Safe182Record>()
        val inline = mutableMapOf<String, String>()
        var fields = emptyList<String>()
        var raw = 0
        for (page in 1..MAX_PAGES) {
            val body = FormBody.Builder()
                .add("esntlId", BuildConfig.SAFE182_ESNTL_ID)
                .add("authKey", BuildConfig.SAFE182_AUTH_KEY)
                .add("rowSize", PAGE_SIZE.toString())
                .add("page", page.toString())
                .apply(params)
                .build()
            val text = withContext(Dispatchers.IO) {
                client.newCall(Request.Builder().url(url).post(body).build()).execute().use { response ->
                    if (!response.isSuccessful) throw ApiException(response.code, "안전Dream HTTP ${response.code}")
                    response.body.string()
                }
            }
            val parsed = Safe182Parser.parse(text, fromAlert = alert)
            if (fields.isEmpty()) fields = parsed.fieldNames
            records += parsed.records
            inline += parsed.inlinePhotos
            raw += parsed.rawCount
            val total = parsed.totalCount
            if (parsed.rawCount < PAGE_SIZE || (total != null && raw >= total)) break
        }
        return FetchResult(records, raw, fields, inline)
    }

    private fun writeInlinePhotos(photos: Map<String, String>, keep: Set<String>) {
        inlinePhotoDir.mkdirs()
        photos.filterKeys { it in keep }.forEach { (id, b64) -> runCatching { File(inlinePhotoDir, id).writeText(b64) } }
        inlinePhotoDir.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
    }

    private fun downscale(bytes: ByteArray, maxPx: Int): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = maxPx.toFloat() / maxOf(decoded.width, decoded.height)
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
                .also { if (it !== decoded) decoded.recycle() }
        } else {
            decoded
        }
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun loadSnapshot(): Snapshot? =
        runCatching { json.decodeFromString(Snapshot.serializer(), snapshotFile.readText()) }.getOrNull()?.also { snapshot = it }

    private fun saveSnapshot(s: Snapshot) {
        runCatching {
            dir.mkdirs()
            val tmp = File(dir, "records.tmp")
            tmp.writeText(json.encodeToString(Snapshot.serializer(), s))
            tmp.renameTo(snapshotFile)
        }
    }

    /** 오류 설명. 응답 본문이나 개인 정보는 담지 않는다. */
    private fun describe(e: Throwable): String = when (e) {
        is Safe182Exception -> e.message ?: "안전Dream 오류 ${e.code}"
        is ApiException -> e.message ?: "HTTP ${e.code}"
        is javax.net.ssl.SSLException -> "보안 연결 실패(${e.javaClass.simpleName})"
        is java.net.UnknownHostException -> "인터넷 연결 없음"
        is java.net.SocketTimeoutException -> "응답 시간 초과"
        is IOException -> e.message?.take(80) ?: "연결 실패(${e.javaClass.simpleName})"
        else -> "${e.javaClass.simpleName}"
    }

    companion object {
        /** 빌드에 안전Dream 인증키가 들어 있으면 이 방식으로 돈다. */
        val isConfigured: Boolean get() = BuildConfig.SAFE182_ESNTL_ID.isNotBlank() && BuildConfig.SAFE182_AUTH_KEY.isNotBlank()

        private const val MISSING_URL = "https://www.safe182.go.kr/api/lcm/findChildList.do"
        private const val ALERT_URL = "https://www.safe182.go.kr/api/lcm/amberList.do"
        private const val PAGE_SIZE = 100
        private const val MAX_PAGES = 5
        private const val MAX_RECORDS = 600
        private const val MAX_NEARBY = 10
        private const val GEOCODE_BUDGET = 150
        private const val REFRESH_MS = 30 * 60 * 1000L
        private const val MISSING_WINDOW_DAYS = 365L
        private const val ALERT_WINDOW_DAYS = 7L
        /** 실종 후 며칠까지 "지금 찾는 중"으로 둘지(서버가 생기면 서버 규칙으로 바뀐다). */
        private const val SEARCHING_DAYS = 3L
        private const val ALERT_SEARCHING_MS = 48 * 60 * 60 * 1000L
        private const val SIGUNGU_UNCERTAINTY_M = 4_000
        private const val INLINE_PREFIX = "inline:"
        private val BASIC_DATE: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
    }
}
