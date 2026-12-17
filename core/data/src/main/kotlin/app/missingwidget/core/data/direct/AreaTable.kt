package app.missingwidget.core.data.direct

import android.content.Context
import app.missingwidget.core.model.GeoGrade
import app.missingwidget.core.model.GeoMath
import app.missingwidget.core.model.LatLng
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** 동네 이름에서 찾은 좌표와 그 불확실 반경. dongLevel이 아니면 시군구(또는 읍·면) 중심이다. */
data class AreaPoint(val point: LatLng, val uncertaintyMeters: Int, val dongLevel: Boolean)

/**
 * 앱에 넣은 전국 행정동 목록(동 이름, 시군구, 중심 좌표)으로 경찰청 발생장소의 동네를 좌표로 바꾼다.
 * 네트워크를 쓰지 않으므로 폰의 주소 변환 기능이 없거나 실패해도 신고가 빠지지 않는다.
 *
 * 찾는 순서: 같은 시군구의 같은 이름 동 → 숫자·"제"를 뺀 이름("망원동" → 망원1·2동) →
 * "을지로3가" → "을지로동" → 리 앞의 읍·면 → 시군구 전체의 중심. 여러 곳이 너무 멀리 흩어져 있으면
 * (시도 없이 "중구"만 있는 경우 등) 버린다.
 */
class AreaMatcher(dongs: List<Dong>) {
    data class Dong(val name: String, val sigungu: String, val lat: Double, val lng: Double)

    private class Group(val sido: String, val sg: String, val dongs: List<Dong>)

    private val groups: List<Group> = dongs.groupBy { it.sigungu }.map { (sigungu, list) ->
        val parts = sigungu.split(' ').filter { it.isNotBlank() }
        val hasSido = parts.firstOrNull() in SIDO
        Group(
            sido = if (hasSido) parts.first() else "",
            sg = key(if (hasSido) parts.drop(1).joinToString("") else parts.joinToString("")),
            dongs = list,
        )
    }

    val isEmpty: Boolean get() = groups.isEmpty()

    fun match(area: String): AreaPoint? {
        val tokens = area.split(' ').filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null
        val sido = tokens.first().takeIf { it in SIDO }
        val rest = if (sido != null) tokens.drop(1) else tokens
        val sgTokens = rest.takeWhile { SIGUNGU.matches(it) }
        val dongTokens = rest.drop(sgTokens.size)
        val sg = key(sgTokens.joinToString(""))
        if (sido == null && sg.isEmpty()) return null

        val candidates = groups.filter { g ->
            (sido == null || g.sido == sido) && (sg.isEmpty() || g.sg.startsWith(sg))
        }
        if (candidates.isEmpty()) return null
        val pool = candidates.flatMap { it.dongs }

        // 동(또는 리) → 읍·면 순서로 찾는다.
        dongTokens.asReversed().forEachIndexed { i, token ->
            val hits = pool.filter { sameDong(it.name, token) }
            if (hits.isNotEmpty()) {
                val center = mean(hits)
                val spread = hits.maxOf { GeoMath.distanceMeters(center, LatLng(it.lat, it.lng)) }
                if (spread <= MAX_DONG_SPREAD_M) {
                    // 리를 못 찾아 읍·면으로 물러선 경우는 넓게 본다.
                    val base = if (i == 0) DONG_UNCERTAINTY_M else WIDE_UNCERTAINTY_M
                    return AreaPoint(center, maxOf(base, spread.toInt() + 500), dongLevel = i == 0)
                }
            }
        }
        // 시군구 중심. 시도를 몰라 여러 도시가 걸리면 버린다.
        val center = mean(pool)
        val spread = pool.maxOf { GeoMath.distanceMeters(center, LatLng(it.lat, it.lng)) }
        if (spread > MAX_SIGUNGU_SPREAD_M) return null
        return AreaPoint(center, SIGUNGU_UNCERTAINTY_M, dongLevel = false)
    }

    private fun sameDong(name: String, token: String): Boolean {
        if (key(name) == key(token)) return true
        return norm(name) == norm(token)
    }

    private fun mean(list: List<Dong>) = LatLng(list.sumOf { it.lat } / list.size, list.sumOf { it.lng } / list.size)

    companion object {
        /** 기존 SIGUNGU 불확실 반경과 같게 둔다. */
        const val SIGUNGU_UNCERTAINTY_M = 4_000
        val DONG_UNCERTAINTY_M = GeoGrade.C.defaultUncertaintyMeters
        const val WIDE_UNCERTAINTY_M = 3_000
        const val MAX_DONG_SPREAD_M = 8_000.0
        const val MAX_SIGUNGU_SPREAD_M = 40_000.0

        private val SIDO = setOf("서울", "부산", "대구", "인천", "광주", "대전", "울산", "세종", "경기", "강원", "충북", "충남", "전북", "전남", "경북", "경남", "제주")
        private val SIGUNGU = Regex("^[가-힣]+(시|군|구)$")

        private fun key(s: String) = s.replace(Regex("[\\s·.]"), "")

        /** "망원1동"·"성산제1동" → "망원동"·"성산동", "을지로3가" → "을지로동", "종로1·2·3·4가동" → "종로동". */
        internal fun norm(s: String): String =
            key(s).replace(Regex("제?\\d+"), "").replace(Regex("가동$"), "동").replace(Regex("가$"), "동")

        /** 동네 이름에 동·읍·면·리까지 있는지(시군구만 있는 주소와 구분). */
        fun hasDong(area: String): Boolean {
            val tokens = area.split(' ').filter { it.isNotBlank() }
            return tokens.isNotEmpty() && Regex("(동|읍|면|리|가)$").containsMatchIn(tokens.last()) && !SIGUNGU.matches(tokens.last())
        }
    }
}

/** 앱 자산의 행정동 목록(feature:settings의 assets/dongs.json, 없으면 개발용 예시)을 읽어 AreaMatcher를 만든다. */
@Singleton
class AreaTable @Inject constructor(@ApplicationContext private val context: Context) {
    @Serializable
    private data class FileDong(val name: String, val sigungu: String, val lat: Double, val lng: Double)

    @Serializable
    private data class DongFile(val dongs: List<FileDong> = emptyList())

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    @Volatile private var matcher: AreaMatcher? = null
    private val memo = ConcurrentHashMap<String, Result>()

    private sealed interface Result {
        data class Hit(val point: AreaPoint) : Result
        data object Miss : Result
    }

    suspend fun match(area: String): AreaPoint? {
        memo[area]?.let { return (it as? Result.Hit)?.point }
        val hit = load().match(area)
        memo[area] = if (hit != null) Result.Hit(hit) else Result.Miss
        return hit
    }

    private suspend fun load(): AreaMatcher = matcher ?: mutex.withLock {
        matcher ?: withContext(Dispatchers.IO) {
            val file = sequenceOf(FULL, SAMPLE).firstNotNullOfOrNull { name ->
                runCatching {
                    context.assets.open(name).bufferedReader().use { json.decodeFromString(DongFile.serializer(), it.readText()) }
                }.getOrNull()
            }
            AreaMatcher(file?.dongs.orEmpty().map { AreaMatcher.Dong(it.name, it.sigungu, it.lat, it.lng) })
        }.also { matcher = it }
    }

    private companion object {
        const val FULL = "dongs.json"
        const val SAMPLE = "dongs_sample.json"
    }
}
