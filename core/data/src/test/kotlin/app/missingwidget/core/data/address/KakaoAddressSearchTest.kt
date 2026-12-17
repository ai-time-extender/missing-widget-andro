package app.missingwidget.core.data.address

import okhttp3.OkHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** 카카오 문서의 응답 항목 이름으로 만든 예시. */
class KakaoAddressSearchTest {
    private val api = KakaoAddressSearch(OkHttpClient())

    @Test
    fun parsesRoadAddress() {
        val body = """
            {"meta":{"total_count":1,"pageable_count":1,"is_end":true},"documents":[{
              "address_name":"서울 마포구 월드컵로 212","address_type":"ROAD_ADDR","x":"126.9019","y":"37.5663",
              "address":{"address_name":"서울 마포구 성산동 515","region_1depth_name":"서울","region_2depth_name":"마포구",
                "region_3depth_name":"성산동","region_3depth_h_name":"성산2동","h_code":"1144070000","b_code":"1144012700"},
              "road_address":{"address_name":"서울 마포구 월드컵로 212","building_name":"예시빌딩","road_name":"월드컵로"}
            }]}
        """.trimIndent()
        val hit = api.parse(body).single()
        assertEquals("서울 마포구 월드컵로 212 (예시빌딩)", hit.label)
        assertEquals("서울 마포구 성산동 515", hit.jibun)
        assertEquals("1144070000", hit.hCode)
        assertEquals("성산2동", hit.hName)
        assertEquals("11440", hit.sigunguCode)
        assertEquals(37.5663, hit.lat)
    }

    @Test
    fun parsesRegionOnly() {
        val body = """{"documents":[{"address_name":"서울 마포구 망원동","address_type":"REGION","x":"126.90","y":"37.55",
            "address":{"address_name":"서울 마포구 망원동","region_3depth_h_name":"","h_code":"","b_code":"1144012300"},"road_address":null}]}"""
        val hit = api.parse(body).single()
        assertEquals("서울 마포구 망원동", hit.label)
        assertNull(hit.jibun)
        assertNull(hit.hCode)
        assertEquals("11440", hit.sigunguCode)
    }

    @Test
    fun emptyAndBroken() {
        assertEquals(0, api.parse("""{"meta":{},"documents":[]}""").size)
        assertFailsWith<AddressSearchException> { api.parse("<html>") }
    }
}
