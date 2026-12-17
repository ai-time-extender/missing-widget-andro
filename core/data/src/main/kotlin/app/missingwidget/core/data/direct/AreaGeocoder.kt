package app.missingwidget.core.data.direct

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import app.missingwidget.core.model.LatLng
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Clock
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * 동네 이름("서울 마포구 망원동")을 좌표로 바꾼다. 내 위치는 쓰지 않는다.
 * 1. 앱에 넣은 전국 행정동 목록(AreaTable)에서 같은 동을 찾는다. 네트워크가 필요 없다.
 * 2. 목록에 없는 이름(법정동 등)은 폰의 기본 주소 변환 기능에 묻고 결과를 기기 안에 저장한다.
 * 3. 둘 다 안 되면 목록의 시군구(또는 읍·면) 중심을 넓은 반경으로 쓴다.
 * 주소 변환이 잠깐 실패한 것과 "결과 없음"을 나눠, 실패는 30분부터 짧게 다시 시도한다.
 */
@Singleton
class AreaGeocoder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
    private val table: AreaTable,
) {
    /** fails: 연달아 실패한 횟수. error: 일시 오류(시간 초과·연결 실패)였는지, 아니면 결과가 없었는지. */
    @Serializable
    private data class Entry(
        val lat: Double? = null,
        val lng: Double? = null,
        val at: Long,
        val fails: Int = 0,
        val error: Boolean = false,
    )

    private sealed interface Lookup {
        data class Found(val address: Address) : Lookup
        data object NotFound : Lookup
        data object Failed : Lookup
    }

    private val file = File(context.noBackupFilesDir, "direct/geocode.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var cache: MutableMap<String, Entry>? = null

    val isAvailable: Boolean get() = Geocoder.isPresent()

    /** 지금 알 수 있는 좌표. 목록의 동 → 저장한 주소 변환 결과 → 목록의 읍·면·시군구 순서. 못 찾으면 null. */
    suspend fun locate(area: String): AreaPoint? {
        val fromTable = table.match(area)
        if (fromTable?.dongLevel == true) return fromTable
        val saved = mutex.withLock { load()[area] }?.takeIf { it.lat != null && it.lng != null }
        if (saved != null) {
            val dong = AreaMatcher.hasDong(area)
            return AreaPoint(
                LatLng(saved.lat!!, saved.lng!!),
                if (dong) AreaMatcher.DONG_UNCERTAINTY_M else AreaMatcher.SIGUNGU_UNCERTAINTY_M,
                dongLevel = dong,
            )
        }
        return fromTable
    }

    /**
     * 목록에서 동까지 찾지 못한 동네를 최대 budget개까지 폰의 주소 변환으로 찾는다.
     * 실패는 30분, 1시간, 2시간 … 최대 12시간 뒤에, "결과 없음"은 하루 뒤에 다시 시도한다.
     */
    suspend fun resolve(areas: List<String>, budget: Int) {
        if (!Geocoder.isPresent()) return
        val distinct = areas.distinct().filter { table.match(it)?.dongLevel != true }
        mutex.withLock {
            val map = load()
            val now = clock.millis()
            val todo = distinct.filter { area -> map[area].let { it == null || (it.lat == null && now >= retryAt(it)) } }.take(budget)
            if (todo.isEmpty()) return@withLock
            val geocoder = Geocoder(context, Locale.KOREA)
            todo.forEach { area ->
                val previous = map[area]
                map[area] = when (val result = lookup(geocoder, area)) {
                    is Lookup.Found -> Entry(result.address.latitude, result.address.longitude, now)
                    Lookup.NotFound -> Entry(at = now, fails = (previous?.fails ?: 0) + 1, error = false)
                    Lookup.Failed -> Entry(at = now, fails = (previous?.fails ?: 0) + 1, error = true)
                }
            }
            save(map)
        }
    }

    private suspend fun lookup(geocoder: Geocoder, area: String): Lookup = withContext(Dispatchers.IO) {
        val result: Lookup = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocationName(
                        area, 1,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                if (cont.isActive) cont.resume(addresses.firstOrNull()?.let { Lookup.Found(it) } ?: Lookup.NotFound)
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(Lookup.Failed)
                            }
                        },
                    )
                }
            } ?: Lookup.Failed
        } else {
            @Suppress("DEPRECATION")
            runCatching { geocoder.getFromLocationName(area, 1)?.firstOrNull() }
                .fold(onSuccess = { it?.let { a -> Lookup.Found(a) } ?: Lookup.NotFound }, onFailure = { Lookup.Failed })
        }
        // 한국 밖 좌표는 "결과 없음"으로 본다.
        if (result is Lookup.Found && !result.address.inKorea()) Lookup.NotFound else result
    }

    private fun Address.inKorea() = hasLatitude() && hasLongitude() && latitude in 33.0..39.0 && longitude in 124.0..132.0

    private fun load(): MutableMap<String, Entry> = cache ?: runCatching {
        json.decodeFromString<Map<String, Entry>>(file.readText()).toMutableMap()
    }.getOrDefault(mutableMapOf()).also { cache = it }

    private fun save(map: Map<String, Entry>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(map))
        }
    }

    suspend fun clear() = mutex.withLock {
        cache = null
        file.delete()
    }

    internal companion object {
        const val TIMEOUT_MS = 10_000L
        private const val ERROR_RETRY_MS = 30 * 60 * 1000L
        private const val MAX_ERROR_RETRY_MS = 12 * 60 * 60 * 1000L
        private const val NOT_FOUND_RETRY_MS = 24 * 60 * 60 * 1000L

        /** 다음 시도 시각. 예전 파일(fails 없음)의 실패 기록은 일시 오류로 보고 바로 다시 시도한다. */
        private fun retryAt(e: Entry): Long = e.at + retryDelayMs(e.fails, e.error)

        fun retryDelayMs(fails: Int, error: Boolean): Long = when {
            fails <= 0 -> 0L
            !error -> NOT_FOUND_RETRY_MS
            else -> minOf(ERROR_RETRY_MS shl (fails - 1).coerceAtMost(10), MAX_ERROR_RETRY_MS)
        }
    }
}
