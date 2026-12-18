package app.missingwidget.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class LatLng(val lat: Double, val lng: Double)

/**
 * 발생장소 좌표의 정확도 등급. 설계서 "지오코딩" 표를 따른다.
 * D는 시·군·구 이름만 알 때라 거리 대신 시·군·구 코드로 비교하고, F는 노출하지 않는다.
 */
@Serializable
enum class GeoGrade(val defaultUncertaintyMeters: Int) {
    A(100),
    B(500),
    C(1_500),
    D(0),
    F(0),
}

/** 근처 판정에 필요한 좌표 정보. 카드와 변경 신호가 같은 규칙을 쓰도록 공통으로 둔다. */
interface GeoArea {
    val lat: Double
    val lng: Double
    val grade: GeoGrade
    val uncertaintyMeters: Int
    val sigunguCode: String?
}

/** 거리 계산 기준점. 현재 대략 위치이거나 사용자가 저장한 동네다. */
data class Origin(
    val key: String,
    val label: String,
    val point: LatLng,
    val sigunguCode: String? = null,
)

object GeoMath {
    private const val EARTH_RADIUS_M = 6_371_008.8

    fun distanceMeters(a: LatLng, b: LatLng): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = lat2 - lat1
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2).let { it * it } + cos(lat1) * cos(lat2) * sin(dLng / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** 소수점 둘째 자리(약 1km)로 자른다. 반올림하지 않고 0 쪽으로 버린다. */
    fun truncate2(value: Double): Double =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.DOWN).toDouble()

    fun coarse(point: LatLng): LatLng = LatLng(truncate2(point.lat), truncate2(point.lng))
}

fun LatLng.coarse(): LatLng = GeoMath.coarse(this)

object Proximity {
    /** "거리 − 불확실 반경". 0보다 작으면 0. */
    fun effectiveDistanceMeters(origin: LatLng, area: GeoArea): Double =
        max(0.0, GeoMath.distanceMeters(origin, LatLng(area.lat, area.lng)) - area.uncertaintyMeters)

    fun isNear(origin: Origin, area: GeoArea, radiusMeters: Int): Boolean = when (area.grade) {
        GeoGrade.F -> false
        GeoGrade.D -> origin.sigunguCode != null && origin.sigunguCode == area.sigunguCode
        else -> effectiveDistanceMeters(origin.point, area) <= radiusMeters
    }

    /**
     * 기기에 남은 카드 중 지금 기준점(들)의 반경 안에 드는 것만 남긴다.
     * 동네·반경을 바꾸거나 멀리 이동한 직후, 새 목록을 받기 전에도 예전 지역 카드가 보이지 않게 한다.
     */
    fun nearAny(cards: List<CaseCard>, origins: List<Origin>, radiusMeters: Int): List<CaseCard> =
        if (origins.isEmpty()) emptyList() else cards.filter { card -> origins.any { isNear(it, card.geo, radiusMeters) } }
}
