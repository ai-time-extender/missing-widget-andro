package app.missingwidget.core.model

object ReportSummary {
    /** 182 신고 때 말할 요약. 예: "홍길동(8세) · 노란 우비 · 망원동 부근" */
    fun of(card: CaseCard): String {
        val firstDress = card.dressSummary.split(',', '·', '/').map { it.trim() }.firstOrNull { it.isNotEmpty() }
        return listOfNotNull("${card.name}(${card.ageAtMissing}세)", firstDress, card.geo.areaLabel)
            .joinToString(" · ")
    }
}
