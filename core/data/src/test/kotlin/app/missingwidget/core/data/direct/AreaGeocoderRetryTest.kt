package app.missingwidget.core.data.direct

import kotlin.test.Test
import kotlin.test.assertEquals

/** 외부 검토: 주소 변환 실패 뒤 7일을 기다리던 문제. 일시 오류는 30분부터 늘려 최대 12시간. */
class AreaGeocoderRetryTest {
    private val minute = 60_000L
    private val hour = 60 * minute

    @Test
    fun errorsBackOffFromThirtyMinutesToTwelveHours() {
        assertEquals(0L, AreaGeocoder.retryDelayMs(0, error = true))
        assertEquals(30 * minute, AreaGeocoder.retryDelayMs(1, error = true))
        assertEquals(60 * minute, AreaGeocoder.retryDelayMs(2, error = true))
        assertEquals(4 * hour, AreaGeocoder.retryDelayMs(4, error = true))
        assertEquals(12 * hour, AreaGeocoder.retryDelayMs(8, error = true))
        assertEquals(12 * hour, AreaGeocoder.retryDelayMs(100, error = true))
    }

    @Test
    fun notFoundRetriesNextDay() {
        assertEquals(24 * hour, AreaGeocoder.retryDelayMs(1, error = false))
        assertEquals(24 * hour, AreaGeocoder.retryDelayMs(5, error = false))
    }
}
