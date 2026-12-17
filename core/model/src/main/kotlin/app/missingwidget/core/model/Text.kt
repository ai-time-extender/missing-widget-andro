package app.missingwidget.core.model

/**
 * 경찰청 착의사항(alldressingDscd)은 비었거나 "불상"·"기타"인 경우가 많다.
 * 그런 값은 정보가 아니므로 화면에서 옷차림 줄을 통째로 숨긴다.
 */
object DressText {
    private val unknown = setOf("", "옷차림 정보 없음", "불상", "미상", "기타", "-", "null")

    fun known(text: String?): String? = text?.trim()?.takeUnless { it in unknown }
}

object ReportSummary {
    /** 182 신고 때 말할 요약. 예: "홍길동(8세) · 노란 우비 · 망원동 부근" */
    fun of(card: CaseCard): String {
        val firstDress = card.knownDress?.split(',', '·', '/')?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }
        return listOfNotNull("${card.name}(${card.ageAtMissing}세)", firstDress, card.geo.areaLabel)
            .joinToString(" · ")
    }
}
