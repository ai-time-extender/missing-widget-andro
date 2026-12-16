package app.missingwidget.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class TextTest {
    @Test
    fun masksEverythingButFamilyName() {
        assertEquals("홍○○", NameMasking.mask("홍길동"))
        assertEquals("남○○", NameMasking.mask(" 남궁민수 "))
        assertEquals("○○", NameMasking.mask(""))
    }

    @Test
    fun reportSummaryUsesFirstClothingItemAndArea() {
        assertEquals("김○○(8세) · 노란 우비 · 망원동 부근", ReportSummary.of(Fixtures.card("a")))
    }

    @Test
    fun headlineShowsCurrentAgeForLongTermCases() {
        val card = Fixtures.card("a").copy(ageAtMissing = 8, ageNow = 18)
        assertEquals("김○○ · 8세(현재 18세) · 남", card.headline)
    }
}
