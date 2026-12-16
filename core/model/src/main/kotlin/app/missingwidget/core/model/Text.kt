package app.missingwidget.core.model

object NameMasking {
    private const val MASK = "○○"

    /** "홍길동" → "홍○○". 서버가 쓰지만 같은 규칙을 기기에서도 확인할 수 있게 둔다. */
    fun mask(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return MASK
        return trimmed.substring(0, trimmed.offsetByCodePoints(0, 1)) + MASK
    }
}

object ReportSummary {
    /** 182 신고 때 말할 요약. 예: "김○○(8세) · 노란 우비 · 망원동 부근" */
    fun of(card: CaseCard): String {
        val firstDress = card.dressSummary.split(',', '·', '/').map { it.trim() }.firstOrNull { it.isNotEmpty() }
        return listOfNotNull("${card.maskedName}(${card.ageAtMissing}세)", firstDress, card.geo.areaLabel)
            .joinToString(" · ")
    }
}
