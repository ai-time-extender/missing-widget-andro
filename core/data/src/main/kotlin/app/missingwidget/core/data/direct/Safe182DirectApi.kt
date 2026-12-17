package app.missingwidget.core.data.direct

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import app.missingwidget.core.data.BuildConfig
import app.missingwidget.core.data.api.ApiException
import app.missingwidget.core.data.api.MissingApi
import app.missingwidget.core.data.di.dataMode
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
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
 * 서버 없이 폰이 전국 목록(최근 1년 실종 + 최근 실종경보)을 받아 근처를 고른다.
 * - 배포판: 중계(tools/relay, GitHub Pages)가 30분마다 받아 둔 경찰청 응답을 받는다. 앱에 인증키가 없다.
 * - 개인 테스트: 빌드에 안전Dream 인증키가 있으면 안전Dream에 직접 묻는다(30분에 한 번).
 *   인증키가 APK에 들어가므로 이 빌드는 다른 사람에게 주면 안 된다(안전Dream 약관 6조).
 * - 동네 이름을 폰 안에서 좌표로 바꾸고, 근처 판단도 폰 안에서 한다. 위치는 어디에도 보내지 않는다.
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
        /** 경찰청에서 받은 시각(중계면 중계가 받은 시각). 예전 파일에는 없다. */
        val sourceAt: Long? = null,
        /** 중계 파일의 ETag. 같으면 다시 받지 않는다. */
        val relayEtag: String? = null,
        /** 자료를 일부만 받았으면 그 이유(경보 실패, 목록 누락 등). 다 받았으면 null. */
        val partialReason: String? = null,
        /** 이 기기가 처음 목록을 받은 시각. 이때 이미 있던 경보는 언제 공개됐는지 모른다. */
        val baselineAt: Long? = null,
        /** 응답 안에 들어 있던 사진(base64)의 짧은 해시. 사진이 바뀌면 토큰이 달라진다. */
        val inlineHashes: Map<String, String> = emptyMap(),
    )

    override val isDemo: Boolean = false

    /** 배포판(인증키 없음, 중계 주소 있음)이면 중계에서, 개인 테스트 빌드면 안전Dream에서 직접 받는다. */
    private val viaRelay = dataMode() == DataMode.RELAY

    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = File(context.noBackupFilesDir, "direct")
    private val snapshotFile = File(dir, "records.json")
    private val inlinePhotoDir = File(dir, "inline-photos")
    @Volatile private var snapshot: Snapshot? = null

    /** clearAll이 부를 때마다 늘어난다. 그 전에 시작한 받기는 결과를 저장하지 않는다. */
    @Volatile private var epoch = 0
    private val zone = ZoneId.of("Asia/Seoul")

    override suspend fun nearby(request: NearbyRequest): NearbyResponse {
        val snap = refreshIfStale()
        val now = clock.millis()
        val origin = Origin("direct", "direct", LatLng(request.lat, request.lng))
        val radius = request.radiusKm * 1000
        var unlocated = 0
        val cards = snap.records.mapNotNull { r ->
            val point = geocoder.locate(r.area)
            if (point == null) {
                unlocated++
                return@mapNotNull null
            }
            toCard(r, point, snap, now)
        }.filter { Proximity.isNear(origin, it.geo, radius) }
        val sorted = CasePriority.sort(cards, listOf(origin), now, LocalDate.now(clock.withZone(zone))).take(MAX_NEARBY)
        // 위치를 못 찾은 신고가 있거나 자료 일부만 받았으면 "근처에 없어요"라고 단정하지 않게 알린다.
        val partial = snap.partialReason != null || unlocated > 0
        return NearbyResponse(version = snap.fetchedAt, generatedAt = now, cases = sorted, partial = partial)
    }

    /** 변경 목록 대신 매번 전체를 다시 맞춘다. 실제 호출은 30분 캐시가 막아 준다. */
    override suspend fun changes(since: Long): ChangesResponse =
        ChangesResponse(version = maxOf(since, clock.millis()), fullResync = true)

    override suspend fun caseDetail(id: String): CaseDetail {
        val snap = mutex.withLock { snapshot ?: loadSnapshot() } ?: throw ApiException(404, "없는 건")
        val r = snap.records.firstOrNull { it.id == id } ?: throw ApiException(404, "없는 건")
        val point = geocoder.locate(r.area) ?: AreaPoint(LatLng(0.0, 0.0), 0, dongLevel = false)
        val now = clock.millis()
        return CaseDetail(
            card = toCard(r, point, snap, now),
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
                    val f = File(inlinePhotoDir, token.removePrefix(INLINE_PREFIX).substringBefore('#'))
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

    /**
     * "이 기기의 모든 데이터 삭제": 받아 둔 목록, 응답 안 사진, 동네 좌표, 상태를 메모리와 파일에서 모두 지운다.
     * 진행 중인 받기는 기다리지 않고, epoch를 올려 그 결과가 다시 저장되지 않게 한다.
     */
    suspend fun clearAll() {
        epoch++
        snapshot = null
        withContext(Dispatchers.IO) { dir.deleteRecursively() }
        geocoder.clear()
        statusStore.reset()
    }

    /** "지금 다시 받기": 다음 동기화에서 캐시를 건너뛴다. */
    fun invalidate() {
        snapshot = snapshot?.copy(fetchedAt = 0L) ?: loadSnapshot()?.copy(fetchedAt = 0L)
    }

    /** 서버가 없으므로 동의 기록은 기기 안에만 남는다. */
    override suspend fun recordConsent(record: ConsentRecord) = Unit

    private fun toCard(r: Safe182Record, point: AreaPoint, snap: Snapshot, now: Long): CaseCard {
        val firstSeenAt = snap.firstSeen[r.id] ?: now
        val occurred = runCatching { LocalDate.parse(r.occurredOn) }.getOrNull()
        val occurredAt = occurred?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
        val byDate = occurred?.plusDays(SEARCHING_DAYS)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
        // 경보는 공개 시각을 모른다. 이 기기가 목록을 받기 시작한 뒤 새로 나타난 경보만 처음 본 때부터 48시간,
        // 처음 받을 때 이미 있던 경보는 발생일부터 48시간으로 본다(새로 설치하면 지난 경보가 "찾는 중"이 되지 않게).
        val baseline = snap.baselineAt ?: snap.firstSeen.values.minOrNull()
        val seenLive = baseline != null && firstSeenAt > baseline
        val byAlert = when {
            !r.fromAlert -> null
            seenLive -> firstSeenAt + ALERT_SEARCHING_MS
            else -> occurredAt?.plus(ALERT_SEARCHING_MS)
        }
        val inlineHash = snap.inlineHashes[r.id]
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
                lat = point.point.lat,
                lng = point.point.lng,
                grade = GeoGrade.C,
                // 발생장소가 시군구까지만 있거나, 동을 못 찾아 시군구·읍면 중심을 쓰면 넓게 본다.
                uncertaintyMeters = if (r.dongLevel) point.uncertaintyMeters else maxOf(point.uncertaintyMeters, SIGUNGU_UNCERTAINTY_M),
                areaLabel = r.areaLabel,
            ),
            photoToken = when {
                inlineHash != null && File(inlinePhotoDir, r.id).exists() -> "$INLINE_PREFIX${r.id}#$inlineHash"
                File(inlinePhotoDir, r.id).exists() -> INLINE_PREFIX + r.id
                else -> r.photoUrl
            },
        )
    }

    private suspend fun refreshIfStale(): Snapshot = mutex.withLock {
        val startEpoch = epoch
        val now = clock.millis()
        val current = snapshot ?: loadSnapshot()
        val refreshMs = if (viaRelay) RELAY_REFRESH_MS else REFRESH_MS
        if (current != null && now - current.fetchedAt < refreshMs) return@withLock current

        statusStore.update { it.copy(lastAttemptAt = now, geocoderAvailable = geocoder.isAvailable) }
        try {
            val fetched = if (viaRelay) fetchRelay(current?.takeIf { it.relayEtag != null }) else fetchDirect()
            if (viaRelay) checkRelayAge(fetched?.sourceAt ?: current?.sourceAt, now)
            if (epoch != startEpoch) throw IOException("받는 사이 기기 자료를 모두 지웠어요")
            if (fetched == null) {
                // 중계 자료가 지난번과 같다(304). 받은 시각만 새로 적고, 못 찾은 동네는 다시 찾아본다.
                val same = current!!.copy(fetchedAt = now)
                geocoder.resolve(same.records.map { it.area }, budget = GEOCODE_BUDGET)
                snapshot = same
                saveSnapshot(same)
                updateStatus(same, now, located = countLocated(same.records))
                return@withLock same
            }
            val missing = fetched.missing
            val alerts = fetched.alerts

            val merged = LinkedHashMap<String, Safe182Record>()
            (alerts.records + missing.records).forEach { r -> merged.putIfAbsent(r.id, r) }
            val records = merged.values.sortedByDescending { it.occurredOn }.take(MAX_RECORDS)
            val inlineHashes = writeInlinePhotos(missing.inline + alerts.inline, records.mapTo(HashSet()) { it.id })

            geocoder.resolve(records.map { it.area }, budget = GEOCODE_BUDGET)
            val located = countLocated(records)

            // 끝까지 받지 못했으면 이유를 남긴다. 화면은 "일부만 확인"으로 보이고 "근처에 없어요"라고 단정하지 않는다.
            val skipped = missing.raw + alerts.raw - missing.records.size - alerts.records.size
            val partialReason = listOfNotNull(
                fetched.alertError?.let { "실종경보 목록을 받지 못했어요" },
                missing.incomplete?.let { "실종 목록: $it" },
                alerts.incomplete?.let { "실종경보: $it" },
                (merged.size - records.size).takeIf { it > 0 }?.let { "최근 ${MAX_RECORDS}건만 남기고 ${it}건은 뺐어요" },
                skipped.takeIf { it > 0 }?.let { "주소나 날짜를 읽지 못한 신고 ${it}건" },
            ).joinToString(" · ").ifEmpty { null }
            // 위치를 못 찾은 신고는 나중에 찾을 수 있어 근처를 고를 때마다 다시 센다(nearby).

            val firstSeen = records.associate { it.id to (current?.firstSeen?.get(it.id) ?: now) }
            val next = Snapshot(
                fetchedAt = now,
                records = records,
                firstSeen = firstSeen,
                sourceAt = fetched.sourceAt,
                relayEtag = fetched.etag,
                partialReason = partialReason,
                baselineAt = current?.baselineAt ?: current?.firstSeen?.values?.minOrNull() ?: now,
                inlineHashes = inlineHashes,
            )
            if (epoch != startEpoch) throw IOException("받는 사이 기기 자료를 모두 지웠어요")
            snapshot = next
            saveSnapshot(next)
            updateStatus(next, now, located)
            statusStore.update {
                it.copy(
                    received = records.size,
                    alerts = alerts.records.size,
                    skipped = skipped,
                    withPhoto = records.count { r -> r.photoUrl != null || File(inlinePhotoDir, r.id).exists() },
                    alertError = fetched.alertError,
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

    private suspend fun countLocated(records: List<Safe182Record>): Int = records.count { geocoder.locate(it.area) != null }

    private fun updateStatus(snap: Snapshot, now: Long, located: Int) {
        val notLocated = snap.records.size - located
        statusStore.update {
            it.copy(
                lastSuccessAt = now,
                located = located,
                notLocated = notLocated,
                lastError = null,
                partialReason = listOfNotNull(
                    snap.partialReason,
                    notLocated.takeIf { n -> n > 0 }?.let { n -> "위치를 찾지 못한 신고 ${n}건" },
                ).joinToString(" · ").ifEmpty { null },
            )
        }
    }

    private class FetchResult(
        val records: List<Safe182Record>,
        val raw: Int,
        val fields: List<String>,
        val inline: Map<String, String>,
        /** 끝까지 받지 못했으면 그 이유. */
        val incomplete: String? = null,
    )

    private class Fetched(
        val missing: FetchResult,
        val alerts: FetchResult,
        val alertError: String?,
        /** 경찰청에서 받은 시각. 직접 받기는 지금, 중계는 중계가 받은 시각. */
        val sourceAt: Long,
        val etag: String? = null,
    )

    /** 개인 테스트: 안전Dream에 직접 묻는다(빌드에 인증키가 있을 때만). */
    private suspend fun fetchDirect(): Fetched {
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
        return Fetched(missing, alerts, alertError, sourceAt = clock.millis())
    }

    /**
     * 배포판: 중계(GitHub Pages의 v1/latest.json)에서 경찰청 응답을 받는다. 인증키를 쓰지 않는다.
     * 지난번에 받은 것과 같으면(304) null.
     */
    private suspend fun fetchRelay(previous: Snapshot?): Fetched? {
        val request = Request.Builder()
            .url(BuildConfig.RELAY_BASE_URL.trimEnd('/') + RELAY_PATH)
            .apply { previous?.relayEtag?.let { header("If-None-Match", it) } }
            .get()
            .build()
        val (text, etag) = withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                if (response.code == 304) return@withContext null
                if (!response.isSuccessful) throw ApiException(response.code, "중계 HTTP ${response.code}")
                response.body.string() to response.header("ETag")
            }
        } ?: return null
        val root = runCatching { json.parseToJsonElement(text).jsonObject }
            .getOrElse { throw Safe182Exception("RELAY", "중계 자료를 해석하지 못했어요") }
        val sourceAt = (root["fetchedAt"] as? JsonPrimitive)?.longOrNull
            ?: throw Safe182Exception("RELAY", "중계 자료에 받은 시각이 없어요")
        val missing = (root["missing"] as? JsonObject)?.let { parseRelayPage(it, alert = false) }
            ?: throw Safe182Exception("RELAY", "중계 자료에 실종 목록이 없어요")
        var alertError = (root["alertError"] as? JsonPrimitive)?.contentOrNull
        val alertsPage = root["alerts"] as? JsonObject
        // 경보 목록이 없거나 읽지 못하면 실종 목록은 쓰고 경보만 실패로 남긴다(화면은 "일부만 확인").
        val alerts = runCatching { alertsPage?.let { parseRelayPage(it, alert = true) } }
            .getOrElse { e -> alertError = describe(e); null }
            ?: FetchResult(emptyList(), 0, emptyList(), emptyMap()).also { if (alertError == null) alertError = "중계 자료에 실종경보 목록이 없어요" }
        return Fetched(missing, alerts, alertError, sourceAt = sourceAt, etag = etag)
    }

    /** 중계는 경찰청 쪽들을 합친 한 쪽이다. 총건수보다 적거나 중계가 "일부만"이라고 적었으면 일부로 본다. */
    private fun parseRelayPage(page: JsonObject, alert: Boolean): FetchResult {
        val parsed = Safe182Parser.parse(page.toString(), fromAlert = alert)
        val collected = Safe182Collector(pageSize = Int.MAX_VALUE, maxPages = 1).apply { add(parsed) }.finish()
        val relayNote = (page["incomplete"] as? JsonPrimitive)?.contentOrNull
        return FetchResult(collected.records, collected.rawRows, collected.fields, collected.inline, relayNote ?: collected.incomplete)
    }

    /** 중계가 멈춰 자료가 오래되면 실패로 올려, 위젯이 "확인 지연"을 보이게 한다. */
    private fun checkRelayAge(sourceAt: Long?, now: Long) {
        if (sourceAt != null && now - sourceAt > RELAY_MAX_AGE_MS) {
            throw Safe182Exception("RELAY_OLD", "중계 자료가 ${(now - sourceAt) / 3_600_000}시간째 그대로예요")
        }
    }

    private suspend fun fetchAll(url: String, alert: Boolean, params: FormBody.Builder.() -> Unit): FetchResult {
        val collector = Safe182Collector(PAGE_SIZE, MAX_PAGES)
        var page = 1
        while (true) {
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
            if (!collector.add(Safe182Parser.parse(text, fromAlert = alert))) break
            page++
        }
        val c = collector.finish()
        return FetchResult(c.records, c.rawRows, c.fields, c.inline, c.incomplete)
    }

    /** 응답 안의 사진을 파일로 둔다. 건 ID → 내용의 짧은 해시(사진이 바뀌면 토큰도 바뀌게)를 돌려준다. */
    private fun writeInlinePhotos(photos: Map<String, String>, keep: Set<String>): Map<String, String> {
        inlinePhotoDir.mkdirs()
        val hashes = HashMap<String, String>()
        photos.filterKeys { it in keep }.forEach { (id, b64) ->
            runCatching { File(inlinePhotoDir, id).writeText(b64) }.onSuccess { hashes[id] = shortHash(b64) }
        }
        inlinePhotoDir.listFiles()?.filter { it.name !in keep || it.name !in photos }?.forEach { it.delete() }
        return hashes
    }

    private fun shortHash(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(6).joinToString("") { "%02x".format(it) }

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
        /** 쪽 상한. 30분마다 돌면 하루 최대 48 × 10 = 480회로 안전Dream API별 일일 한도(1,000회) 안이다. */
        private const val MAX_PAGES = 10
        private const val MAX_RECORDS = 1000
        private const val MAX_NEARBY = 10
        /** 목록에 없는 동네만 폰 주소 변환에 묻는다. 한 번에 너무 오래 걸리지 않게 줄여 둔다. */
        private const val GEOCODE_BUDGET = 40
        private const val REFRESH_MS = 30 * 60 * 1000L
        /** 중계는 30분마다 새로 올라온다. 받는 쪽은 10분 캐시 + ETag로 같은 파일을 다시 받지 않는다. */
        private const val RELAY_REFRESH_MS = 10 * 60 * 1000L
        /** 중계가 이보다 오래 멈추면 실패로 본다(GitHub 예약 작업은 늦게 돌 수 있어 넉넉히). */
        private const val RELAY_MAX_AGE_MS = 3 * 60 * 60 * 1000L
        private const val RELAY_PATH = "/v1/latest.json"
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
