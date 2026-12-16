package app.missingwidget.core.model

import app.missingwidget.core.model.Fixtures.HOUR
import app.missingwidget.core.model.Fixtures.NOW
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class CasePriorityTest {
    private val today = LocalDate.parse("2026-12-15")
    private val origin = Fixtures.origin()

    @Test
    fun searchingNowFirstThenRecentThenRestEachByDistance() {
        val oldNear = Fixtures.card("old-near", occurredOn = "2026-10-01")
        val recentFar = Fixtures.card("recent-far", at = LatLng(37.5560, 126.9400), occurredOn = "2026-12-12")
        val recentNear = Fixtures.card("recent-near", occurredOn = "2026-12-10")
        val searchingFar = Fixtures.card(
            "searching-far",
            at = LatLng(37.5560, 126.9500),
            occurredOn = "2026-12-15",
            searchingNowUntil = NOW + HOUR,
        )
        val expiredSearching = Fixtures.card("expired", occurredOn = "2026-11-01", searchingNowUntil = NOW - 1)

        val sorted = CasePriority.sort(
            listOf(oldNear, recentFar, expiredSearching, recentNear, searchingFar),
            listOf(origin),
            NOW,
            today,
        ).map { it.id }

        assertEquals(listOf("searching-far", "recent-near", "recent-far", "expired", "old-near"), sorted)
    }

    @Test
    fun sevenDayWindowIsInclusive() {
        val edge = Fixtures.card("edge", occurredOn = "2026-12-08")
        val outside = Fixtures.card("outside", occurredOn = "2026-12-07")
        assertEquals(1, CasePriority.tier(edge, NOW, today))
        assertEquals(2, CasePriority.tier(outside, NOW, today))
    }

    @Test
    fun unparsableDateFallsToLastTier() {
        assertEquals(2, CasePriority.tier(Fixtures.card("x", occurredOn = "unknown"), NOW, today))
    }
}
