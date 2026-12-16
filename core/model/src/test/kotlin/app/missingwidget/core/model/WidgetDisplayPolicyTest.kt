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
}
