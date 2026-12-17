package app.missingwidget.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class TextTest {
    @Test
    fun unknownClothingIsHidden() {
        assertEquals(null, DressText.known("불상"))
        assertEquals(null, DressText.known(" "))
        assertEquals(null, DressText.known("기타"))
        assertEquals("캐주얼차림", DressText.known("캐주얼차림"))
        assertEquals("홍길동(8세) · 망원동 부근", ReportSummary.of(Fixtures.card("a").copy(dressSummary = "불상")))
    }

    @Test
    fun reportSummaryUsesFirstClothingItemAndArea() {
        assertEquals("홍길동(8세) · 노란 우비 · 망원동 부근", ReportSummary.of(Fixtures.card("a")))
    }

    @Test
    fun headlineShowsCurrentAgeForLongTermCases() {
        val card = Fixtures.card("a").copy(ageAtMissing = 8, ageNow = 18)
        assertEquals("홍길동 · 8세(현재 18세) · 남", card.headline)
    }
}
