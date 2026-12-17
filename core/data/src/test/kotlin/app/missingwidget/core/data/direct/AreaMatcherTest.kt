package app.missingwidget.core.data.direct

import app.missingwidget.core.model.GeoMath
import app.missingwidget.core.model.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 기기 안 행정동 표로 동네 좌표 찾기. 좌표는 대략값이다. */
class AreaMatcherTest {
    private val matcher = AreaMatcher(
        listOf(
            AreaMatcher.Dong("망원1동", "서울 마포구", 37.5560, 126.9050),
            AreaMatcher.Dong("망원2동", "서울 마포구", 37.5590, 126.8990),
            AreaMatcher.Dong("서교동", "서울 마포구", 37.5550, 126.9190),
            AreaMatcher.Dong("명동", "서울 중구", 37.5630, 126.9860),
            AreaMatcher.Dong("을지로동", "서울 중구", 37.5660, 126.9920),
            AreaMatcher.Dong("중앙동", "부산 중구", 35.1040, 129.0350),
            AreaMatcher.Dong("진보면", "경북 청송군", 36.5260, 129.0470),
            AreaMatcher.Dong("조치원읍", "세종", 36.6010, 127.2970),
            AreaMatcher.Dong("정자1동", "경기 수원시 장안구", 37.2990, 127.0000),
        ),
    )

    @Test
    fun numberedDongsMatchPlainName() {
        val hit = assertNotNull(matcher.match("서울 마포구 망원동"))
        assertTrue(hit.dongLevel)
        assertTrue(GeoMath.distanceMeters(hit.point, LatLng(37.5575, 126.9020)) < 300)
        assertTrue(hit.uncertaintyMeters >= AreaMatcher.DONG_UNCERTAINTY_M)
    }

    @Test
    fun legalGaMatchesAdministrativeDong() {
        assertTrue(assertNotNull(matcher.match("서울 중구 을지로3가")).dongLevel)
    }

    @Test
    fun unknownDongFallsBackToDistrictCentre() {
        val hit = assertNotNull(matcher.match("서울 마포구 가상동"))
        assertEquals(false, hit.dongLevel)
        assertEquals(AreaMatcher.SIGUNGU_UNCERTAINTY_M, hit.uncertaintyMeters)
    }

    @Test
    fun villageFallsBackToTownshipWide() {
        val hit = assertNotNull(matcher.match("경북 청송군 진보면 진안리"))
        assertEquals(false, hit.dongLevel)
        assertEquals(AreaMatcher.WIDE_UNCERTAINTY_M, hit.uncertaintyMeters)
    }

    @Test
    fun sejongAndCityDistrict() {
        assertTrue(assertNotNull(matcher.match("세종 조치원읍")).dongLevel)
        assertTrue(assertNotNull(matcher.match("경기 수원시 장안구 정자동")).dongLevel)
    }

    @Test
    fun ambiguousDistrictWithoutProvinceIsDropped() {
        // 시도 없이 "중구"만 있으면 서울과 부산이 함께 걸려 너무 멀다.
        assertNull(matcher.match("중구"))
        // 동 이름이 한 곳에만 있으면 쓴다.
        assertTrue(assertNotNull(matcher.match("중구 명동")).dongLevel)
    }

    @Test
    fun hasDongSeparatesDistrictOnly() {
        assertTrue(AreaMatcher.hasDong("서울 마포구 망원동"))
        assertEquals(false, AreaMatcher.hasDong("서울 마포구"))
    }
}
