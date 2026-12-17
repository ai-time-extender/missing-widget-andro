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
 * 동네 이름("서울 마포구 망원동")을 좌표로 바꾼다. 폰의 기본 주소 변환 기능을 쓰고,
 * 결과는 기기 안에 저장해 같은 동네를 다시 묻지 않는다. 내 위치는 쓰지 않는다.
 */
@Singleton
class AreaGeocoder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
) {
    @Serializable
    private data class Entry(val lat: Double? = null, val lng: Double? = null, val at: Long)

    private val file = File(context.noBackupFilesDir, "direct/geocode.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var cache: MutableMap<String, Entry>? = null

    val isAvailable: Boolean get() = Geocoder.isPresent()

    /** 저장된 결과만 본다. 변환을 못 한 동네는 null. */
    suspend fun cached(area: String): LatLng? = mutex.withLock {
        load()[area]?.takeIf { it.lat != null && it.lng != null }?.let { LatLng(it.lat!!, it.lng!!) }
    }

    /** 아직 모르는 동네를 최대 budget개까지 새로 변환한다. 실패한 동네는 7일 뒤에 다시 시도한다. */
    suspend fun resolve(areas: List<String>, budget: Int) = mutex.withLock {
        if (!Geocoder.isPresent()) return@withLock
        val map = load()
        val now = clock.millis()
        val todo = areas.distinct().filter { area ->
            val e = map[area]
            e == null || (e.lat == null && now - e.at > RETRY_AFTER_MS)
        }.take(budget)
        if (todo.isEmpty()) return@withLock
        val geocoder = Geocoder(context, Locale.KOREA)
        todo.forEach { area ->
            val hit = lookup(geocoder, area)
            map[area] = Entry(hit?.latitude, hit?.longitude, now)
        }
        save(map)
    }

    private suspend fun lookup(geocoder: Geocoder, area: String): Address? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocationName(
                        area, 1,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                if (cont.isActive) cont.resume(addresses.firstOrNull())
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        },
                    )
                }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching { geocoder.getFromLocationName(area, 1)?.firstOrNull() }.getOrNull()
        }
    }?.takeIf { it.hasLatitude() && it.hasLongitude() && it.latitude in 33.0..39.0 && it.longitude in 124.0..132.0 }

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

    private companion object {
        const val RETRY_AFTER_MS = 7 * 24 * 60 * 60 * 1000L
        const val TIMEOUT_MS = 10_000L
    }
}
