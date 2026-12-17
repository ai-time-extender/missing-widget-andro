package app.missingwidget.feature.settings

import android.content.Context
import app.missingwidget.core.data.address.AddressHit
import app.missingwidget.core.model.GeoMath
import app.missingwidget.core.model.LatLng
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class Dong(
    val name: String,
    val sigungu: String,
    val sigunguCode: String = "",
    /** 행정기관코드 10자리(전국 목록에만 있다). */
    val code: String = "",
    val lat: Double,
    val lng: Double,
) {
    val point get() = LatLng(lat, lng)
    val fullName get() = "$sigungu $name"
}

@Serializable
private data class DongFile(val note: String = "", val source: String = "", val version: String = "", val dongs: List<Dong>)

data class DongSearch(val query: String, val results: List<Dong>, val isSample: Boolean, val source: String, val total: Int)

/**
 * 동네 검색. 앱에 넣은 전국 행정동 목록(assets/dongs.json)에서만 찾고, 검색어를 밖으로 보내지 않는다.
 * 목록은 빌드 때 tools/dongs/build_dongs.py로 만든다. 없으면 개발용 예시 목록을 쓴다.
 */
@Singleton
class DongDirectory @Inject constructor(@ApplicationContext private val context: Context) {
    private class Entry(val dong: Dong, val nameKey: String, val nameLoose: String, val hay: String, val hayLoose: String)
    private class Loaded(val entries: List<Entry>, val isSample: Boolean, val source: String)

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var loaded: Loaded? = null

    /**
     * 띄어 쓴 낱말이 모두 들어 있는 동을 찾는다. "성산동"은 "성산1동", "성산2동"도 찾고,
     * "마포 성산", "서울특별시 마포구"처럼 시·구 이름을 섞어도 된다.
     */
    suspend fun search(query: String, limit: Int = 50): DongSearch = withContext(Dispatchers.Default) {
        val data = load()
        val tokens = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map(::key)
        if (tokens.isEmpty()) return@withContext DongSearch(query, emptyList(), data.isSample, data.source, data.entries.size)
        val last = tokens.last()
        val hits = data.entries.filter { e -> tokens.all { t -> e.hay.contains(t) || e.hayLoose.contains(loose(t)) } }
            .sortedWith(
                compareBy<Entry>(
                    { e ->
                        when {
                            e.nameKey == last || e.nameLoose == loose(last) -> 0
                            e.nameKey.startsWith(last) || e.nameLoose.startsWith(loose(last)) -> 1
                            e.nameKey.contains(last) || e.nameLoose.contains(loose(last)) -> 2
                            else -> 3
                        }
                    },
                    { it.dong.sigungu },
                    { it.dong.name },
                ),
            )
            .take(limit)
            .map { it.dong }
        DongSearch(query, hits, data.isSample, data.source, data.entries.size)
    }

    /**
     * 주소 검색 결과가 속한 행정동을 목록에서 찾는다. 행정동 코드 → 같은 시군구의 동 이름 →
     * 같은 시군구(없으면 전국)에서 가장 가까운 동 순서로 본다.
     */
    suspend fun forAddress(hit: AddressHit): Dong? = withContext(Dispatchers.Default) {
        val entries = load().entries
        hit.hCode?.let { code -> entries.firstOrNull { it.dong.code == code }?.let { return@withContext it.dong } }
        val sameSigungu = hit.sigunguCode?.let { sgg -> entries.filter { it.dong.sigunguCode == sgg } }.orEmpty()
        hit.hName?.let { name ->
            val k = key(name)
            (sameSigungu.firstOrNull { it.nameKey == k } ?: sameSigungu.firstOrNull { it.nameLoose == loose(k) })
                ?.let { return@withContext it.dong }
        }
        val point = LatLng(hit.lat, hit.lng)
        (sameSigungu.ifEmpty { entries })
            .minByOrNull { GeoMath.distanceMeters(point, it.dong.point) }
            ?.takeIf { GeoMath.distanceMeters(point, it.dong.point) < 10_000 }
            ?.dong
    }

    private suspend fun load(): Loaded = mutex.withLock {
        loaded ?: withContext(Dispatchers.IO) {
            val full = runCatching { read(FULL) }.getOrNull()
            val file = full ?: read(SAMPLE)
            Loaded(
                entries = file.dongs.map { d ->
                    val hay = key("${expand(d.sigungu)} ${d.sigungu} ${d.name}")
                    Entry(d, key(d.name), loose(key(d.name)), hay, loose(hay))
                },
                isSample = full == null,
                source = file.source,
            )
        }.also { loaded = it }
    }

    private fun read(name: String): DongFile =
        context.assets.open(name).bufferedReader().use { json.decodeFromString(DongFile.serializer(), it.readText()) }

    private companion object {
        const val FULL = "dongs.json"
        const val SAMPLE = "dongs_sample.json"

        val SIDO_LONG = mapOf(
            "서울" to "서울특별시", "부산" to "부산광역시", "대구" to "대구광역시", "인천" to "인천광역시",
            "광주" to "광주광역시", "대전" to "대전광역시", "울산" to "울산광역시", "세종" to "세종특별자치시",
            "경기" to "경기도", "강원" to "강원특별자치도 강원도", "충북" to "충청북도", "충남" to "충청남도",
            "전북" to "전북특별자치도 전라북도", "전남" to "전라남도", "경북" to "경상북도", "경남" to "경상남도",
            "제주" to "제주특별자치도",
        )

        /** 시·도 긴 이름으로 찾아도 맞도록 붙여 둔다. */
        fun expand(sigungu: String): String = SIDO_LONG[sigungu.substringBefore(' ')].orEmpty()

        /** 띄어쓰기와 가운뎃점 차이를 없앤다. */
        fun key(s: String): String = s.replace(Regex("[\\s·.]"), "")

        /** "성산1동", "성산제1동"을 "성산동"으로 찾을 수 있게 숫자와 "제"를 뺀다. */
        fun loose(s: String): String = s.replace(Regex("제?\\d+"), "")
    }
}
