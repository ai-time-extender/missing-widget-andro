package app.missingwidget.core.model

/**
 * 위젯이 지금 무엇을 보여줄지. 설계서 "위젯 상태" 표에 외부 검토(0.2.0)의 네 가지 구분을 더했다.
 * "근처에 없어요"(Empty)는 정상으로 끝까지 확인했을 때만 쓴다.
 */
sealed interface WidgetDisplay {
    /** 위치 권한도 저장한 동네도 없다. */
    data object NoLocation : WidgetDisplay

    /** 동기화가 24시간 넘게 실패(유효기간 경과). 해제된 사람의 사진이 남지 않도록 사진을 가린다. */
    data object PhotosHidden : WidgetDisplay

    /** 처음 확인하거나, 동네·반경을 바꾼 뒤 새 기준으로 아직 확인하지 못했다. */
    data class Checking(val areaLabel: String?) : WidgetDisplay

    /** 받기에 실패해 근처에 신고가 있는지 말할 수 없다. checkedAt은 마지막으로 성공한 시각. */
    data class Unavailable(val checkedAt: Long?) : WidgetDisplay

    /** 확인한 자료에서 근처 건이 없다. partial이면 자료 일부만 확인했다(경보 실패, 위치 못 찾은 신고 등). */
    data class Empty(val areaLabel: String?, val checkedAt: Long?, val partial: Boolean = false) : WidgetDisplay

    /** 근처 건 있음. stale이면 "확인 지연"을 함께 보인다(6시간 넘게 성공 없음, 또는 마지막 시도 실패). */
    data class Cards(
        val cards: List<CaseCard>,
        val stale: Boolean,
        val checkedAt: Long?,
        val partial: Boolean = false,
    ) : WidgetDisplay
}

object WidgetDisplayPolicy {
    const val STALE_AFTER_MS = 6 * 60 * 60 * 1000L
    const val HIDE_AFTER_MS = 24 * 60 * 60 * 1000L

    /** 마지막 성공이 24시간을 넘었는지. 위젯·잠금화면·앱 화면이 같은 기준으로 사진을 가린다. */
    fun photosExpired(lastSuccessAt: Long?, now: Long): Boolean =
        lastSuccessAt != null && now - lastSuccessAt > HIDE_AFTER_MS

    /** 마지막 시도가 실패했는지(성공보다 실패가 나중). */
    fun lastAttemptFailed(lastSuccessAt: Long?, lastFailureAt: Long?): Boolean =
        lastFailureAt != null && (lastSuccessAt == null || lastFailureAt > lastSuccessAt)

    /**
     * @param sortedCards 지금 기준점의 반경 안에 드는 카드만(Proximity.nearAny로 거른 것).
     * @param coversSettings 마지막으로 근처를 받은 기준(동네·반경)이 지금 설정과 같은지.
     * @param partial 마지막으로 받은 자료가 일부만 확인된 것인지.
     */
    fun decide(
        hasOrigin: Boolean,
        sortedCards: List<CaseCard>,
        lastSuccessAt: Long?,
        now: Long,
        areaLabel: String?,
        lastFailureAt: Long? = null,
        coversSettings: Boolean = true,
        partial: Boolean = false,
    ): WidgetDisplay {
        if (!hasOrigin) return WidgetDisplay.NoLocation
        if (photosExpired(lastSuccessAt, now)) return WidgetDisplay.PhotosHidden
        val failed = lastAttemptFailed(lastSuccessAt, lastFailureAt)
        val stale = lastSuccessAt == null || now - lastSuccessAt > STALE_AFTER_MS || failed
        if (sortedCards.isEmpty()) {
            return when {
                failed -> WidgetDisplay.Unavailable(lastSuccessAt)
                lastSuccessAt == null || !coversSettings -> WidgetDisplay.Checking(areaLabel)
                stale -> WidgetDisplay.Unavailable(lastSuccessAt)
                else -> WidgetDisplay.Empty(areaLabel, lastSuccessAt, partial)
            }
        }
        return WidgetDisplay.Cards(sortedCards, stale, lastSuccessAt, partial)
    }
}
