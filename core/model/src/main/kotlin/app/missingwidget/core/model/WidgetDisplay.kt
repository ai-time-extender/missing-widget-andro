package app.missingwidget.core.model

/** 위젯이 지금 무엇을 보여줄지. 설계서 "위젯 상태" 표를 따른다. */
sealed interface WidgetDisplay {
    /** 위치 권한도 저장한 동네도 없다. */
    data object NoLocation : WidgetDisplay

    /** 동기화가 24시간 넘게 실패. 해제된 사람의 사진이 남지 않도록 사진을 가린다. */
    data object PhotosHidden : WidgetDisplay

    /** 근처 건 없음. checkedAt이 null이면 아직 한 번도 확인하지 못했다. */
    data class Empty(val areaLabel: String?, val checkedAt: Long?) : WidgetDisplay

    /** 근처 건 있음. stale이면 "확인 지연"을 함께 보인다(6시간 넘게 실패). */
    data class Cards(val cards: List<CaseCard>, val stale: Boolean, val checkedAt: Long?) : WidgetDisplay
}

object WidgetDisplayPolicy {
    const val STALE_AFTER_MS = 6 * 60 * 60 * 1000L
    const val HIDE_AFTER_MS = 24 * 60 * 60 * 1000L

    fun decide(
        hasOrigin: Boolean,
        sortedCards: List<CaseCard>,
        lastSuccessAt: Long?,
        now: Long,
        areaLabel: String?,
    ): WidgetDisplay {
        if (!hasOrigin) return WidgetDisplay.NoLocation
        if (lastSuccessAt != null && now - lastSuccessAt > HIDE_AFTER_MS) return WidgetDisplay.PhotosHidden
        if (sortedCards.isEmpty()) return WidgetDisplay.Empty(areaLabel, lastSuccessAt)
        val stale = lastSuccessAt == null || now - lastSuccessAt > STALE_AFTER_MS
        return WidgetDisplay.Cards(sortedCards, stale, lastSuccessAt)
    }
}
