package app.missingwidget.core.model

import app.missingwidget.core.model.Fixtures.GANGNAM
import app.missingwidget.core.model.Fixtures.MANGWON
import app.missingwidget.core.model.Fixtures.SEOGYO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeoTest {
    @Test
    fun distanceIsSymmetricAndPlausible() {
        val d = GeoMath.distanceMeters(MANGWON, SEOGYO)
        assertEquals(d, GeoMath.distanceMeters(SEOGYO, MANGWON), 1e-6)
        // 경도 0.017도, 위도 0.001도 차이: 서울 위도에서 약 1.5km
        assertTrue(d in 1_400.0..1_600.0, "distance was $d")
        assertEquals(0.0, GeoMath.distanceMeters(MANGWON, MANGWON), 1e-9)
    }

    @Test
    fun truncateCutsTowardZeroWithoutFloatingPointDrift() {
        assertEquals(37.56, GeoMath.truncate2(37.5699))
        assertEquals(37.57, GeoMath.truncate2(37.57))
        assertEquals(126.90, GeoMath.truncate2(126.9099999))
        assertEquals(-33.86, GeoMath.truncate2(-33.8688))
        assertEquals(LatLng(37.55, 126.90), LatLng(37.5560, 126.9020).coarse())
    }

    @Test
    fun uncertaintyIsSubtractedFromDistance() {
        val origin = Fixtures.origin(point = MANGWON)
        val far = Fixtures.card("c", at = LatLng(37.5560, 126.9020 + 0.065)) // 약 5.7km 동쪽
        assertFalse(Proximity.isNear(origin, far.geo, radiusMeters = 5_000))
        val fuzzy = far.copy(geo = far.geo.copy(grade = GeoGrade.C, uncertaintyMeters = 1_500))
        assertTrue(Proximity.isNear(origin, fuzzy.geo, radiusMeters = 5_000))
    }

    @Test
    fun gradeDComparesDistrictAndGradeFIsNeverShown() {
        val sameDistrict = Fixtures.card("d", at = GANGNAM, grade = GeoGrade.D, sigungu = "11440")
        val otherDistrict = sameDistrict.copy(geo = sameDistrict.geo.copy(sigunguCode = "11680"))
        val origin = Fixtures.origin(sigungu = "11440")
        assertTrue(Proximity.isNear(origin, sameDistrict.geo, 2_000))
        assertFalse(Proximity.isNear(origin, otherDistrict.geo, 2_000))
        assertFalse(Proximity.isNear(origin.copy(sigunguCode = null), sameDistrict.geo, 2_000))

        val failed = Fixtures.card("f", at = MANGWON, grade = GeoGrade.F)
        assertFalse(Proximity.isNear(origin, failed.geo, 10_000))
    }

    @Test
    fun nearAnyDropsCardsFromThePreviousArea() {
        // 외부 검토 3: 동네를 바꾼 직후 새 목록을 받기 전에도 예전 지역 카드는 보이지 않는다.
        val near = Fixtures.card("near", at = MANGWON)
        val far = Fixtures.card("far", at = GANGNAM, sigungu = "11680")
        val kept = Proximity.nearAny(listOf(near, far), listOf(Fixtures.origin(SEOGYO)), 5_000)
        assertEquals(listOf("near"), kept.map { it.id })
        assertTrue(Proximity.nearAny(listOf(near), emptyList(), 5_000).isEmpty())
    }
}
