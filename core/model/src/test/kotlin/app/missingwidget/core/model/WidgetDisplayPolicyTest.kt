package app.missingwidget.core.model

import app.missingwidget.core.model.Fixtures.HOUR
import app.missingwidget.core.model.Fixtures.NOW
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class WidgetDisplayPolicyTest {
    private val cards = listOf(Fixtures.card("a"))

    @Test
    fun noOriginWins() {
        assertEquals(WidgetDisplay.NoLocation, WidgetDisplayPolicy.decide(false, cards, NOW, NOW, null))
    }

    @Test
    fun staleAfterSixHoursHiddenAfterTwentyFour() {
        val fresh = WidgetDisplayPolicy.decide(true, cards, NOW - HOUR, NOW, "망원동")
        assertIs<WidgetDisplay.Cards>(fresh)
        assertEquals(false, fresh.stale)

        val stale = WidgetDisplayPolicy.decide(true, cards, NOW - 7 * HOUR, NOW, "망원동")
        assertIs<WidgetDisplay.Cards>(stale)
        assertEquals(true, stale.stale)

        assertEquals(WidgetDisplay.PhotosHidden, WidgetDisplayPolicy.decide(true, cards, NOW - 25 * HOUR, NOW, "망원동"))
    }

    @Test
    fun emptyKeepsLastCheckTime() {
        assertEquals(
            WidgetDisplay.Empty("망원동 부근", NOW - HOUR),
            WidgetDisplayPolicy.decide(true, emptyList(), NOW - HOUR, NOW, "망원동 부근"),
        )
    }

    @Test
    fun failedFetchIsNeverShownAsNoneNearby() {
        // 외부 검토 1: 받기 실패를 "근처에 없어요"로 보이지 않는다.
        assertEquals(
            WidgetDisplay.Unavailable(NOW - HOUR),
            WidgetDisplayPolicy.decide(true, emptyList(), NOW - HOUR, NOW, "망원동", lastFailureAt = NOW - 10 * 60_000),
        )
        // 처음부터 한 번도 성공하지 못한 실패도 같다.
        assertEquals(
            WidgetDisplay.Unavailable(null),
            WidgetDisplayPolicy.decide(true, emptyList(), null, NOW, "망원동", lastFailureAt = NOW),
        )
    }

    @Test
    fun oldFailureBeforeLastSuccessIsIgnored() {
        assertEquals(
            WidgetDisplay.Empty("망원동", NOW - HOUR),
            WidgetDisplayPolicy.decide(true, emptyList(), NOW - HOUR, NOW, "망원동", lastFailureAt = NOW - 2 * HOUR),
        )
    }

    @Test
    fun neverCheckedOrChangedAreaIsChecking() {
        assertEquals(WidgetDisplay.Checking("망원동"), WidgetDisplayPolicy.decide(true, emptyList(), null, NOW, "망원동"))
        assertEquals(
            WidgetDisplay.Checking("망원동"),
            WidgetDisplayPolicy.decide(true, emptyList(), NOW - HOUR, NOW, "망원동", coversSettings = false),
        )
    }

    @Test
    fun staleEmptyIsUnavailableNotNone() {
        assertEquals(
            WidgetDisplay.Unavailable(NOW - 7 * HOUR),
            WidgetDisplayPolicy.decide(true, emptyList(), NOW - 7 * HOUR, NOW, "망원동"),
        )
    }

    @Test
    fun partialIsCarried() {
        assertEquals(
            WidgetDisplay.Empty("망원동", NOW - HOUR, partial = true),
            WidgetDisplayPolicy.decide(true, emptyList(), NOW - HOUR, NOW, "망원동", partial = true),
        )
        val withCards = WidgetDisplayPolicy.decide(true, cards, NOW - HOUR, NOW, "망원동", partial = true)
        assertIs<WidgetDisplay.Cards>(withCards)
        assertEquals(true, withCards.partial)
    }

    @Test
    fun cardsAfterFailureAreMarkedStale() {
        val d = WidgetDisplayPolicy.decide(true, cards, NOW - HOUR, NOW, "망원동", lastFailureAt = NOW - 60_000)
        assertIs<WidgetDisplay.Cards>(d)
        assertEquals(true, d.stale)
    }

    @Test
    fun photosExpireAfterTwentyFourHoursOnly() {
        assertEquals(false, WidgetDisplayPolicy.photosExpired(null, NOW))
        assertEquals(false, WidgetDisplayPolicy.photosExpired(NOW - 23 * HOUR, NOW))
        assertEquals(true, WidgetDisplayPolicy.photosExpired(NOW - 25 * HOUR, NOW))
    }
}
