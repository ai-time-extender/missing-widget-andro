package app.missingwidget.core.model

/** 잠금화면 카드 교체 상태. 기기 DB에 한 줄로 둔다. */
data class WallpaperState(
    val currentCaseId: String? = null,
    /** 오늘(dayKey) 교체 횟수. */
    val changesToday: Int = 0,
    /** yyyy-MM-dd */
    val dayKey: String = "",
    val lastChangedAt: Long? = null,
    /** 지금 잠금화면에 그린 카드 내용(이름·나이·옷차림·사진 등)의 지문. 정정되면 달라진다. */
    val renderedSignature: String? = null,
)

sealed interface WallpaperAction {
    data class Show(val caseId: String) : WallpaperAction
    data object Restore : WallpaperAction
    data object Keep : WallpaperAction
}

/**
 * 설계서 "교체 규칙":
 * - 1순위 카드가 바뀔 때만 교체한다. 하루 최대 6회, 교체 간격은 최소 30분.
 * - 현재 카드의 건이 해제되면 상한과 관계없이 즉시 다음 건으로 바꾸거나 복원한다.
 * - 같은 건이라도 내용(사진·이름·옷차림 등)이 정정되면 상한과 관계없이 바로 다시 그린다.
 * - 근처 건이 없어지거나, 기능을 끄거나, 동기화가 24시간 넘게 실패하면 복원한다.
 */
object WallpaperPolicy {
    const val MAX_CHANGES_PER_DAY = 6
    const val MIN_INTERVAL_MS = 30 * 60 * 1000L
    const val RESTORE_AFTER_MS = WidgetDisplayPolicy.HIDE_AFTER_MS

    fun decide(
        state: WallpaperState,
        enabled: Boolean,
        topCaseId: String?,
        activeCaseIds: Set<String>,
        lastSuccessAt: Long?,
        now: Long,
        today: String,
        /** 1순위 카드의 지금 내용 지문. null이면 비교하지 않는다. */
        topSignature: String? = null,
    ): WallpaperAction {
        val current = state.currentCaseId
        val restoreIfShowing = if (current != null) WallpaperAction.Restore else WallpaperAction.Keep

        if (!enabled) return restoreIfShowing
        if (lastSuccessAt == null || now - lastSuccessAt > RESTORE_AFTER_MS) return restoreIfShowing

        if (current != null && current !in activeCaseIds) {
            return if (topCaseId != null) WallpaperAction.Show(topCaseId) else WallpaperAction.Restore
        }
        if (topCaseId == null) return restoreIfShowing
        if (topCaseId == current) {
            // 정정은 교체 상한과 따로 본다. 예전 사진이나 내용이 남으면 안 된다.
            val corrected = topSignature != null && topSignature != state.renderedSignature
            return if (corrected) WallpaperAction.Show(topCaseId) else WallpaperAction.Keep
        }

        val changesToday = if (state.dayKey == today) state.changesToday else 0
        if (changesToday >= MAX_CHANGES_PER_DAY) return WallpaperAction.Keep
        val last = state.lastChangedAt
        if (last != null && now - last < MIN_INTERVAL_MS) return WallpaperAction.Keep
        return WallpaperAction.Show(topCaseId)
    }

    fun afterShow(state: WallpaperState, caseId: String, now: Long, today: String, signature: String? = null): WallpaperState {
        if (caseId == state.currentCaseId) {
            // 같은 건을 정정해 다시 그린 것은 교체 횟수에 넣지 않는다.
            return state.copy(renderedSignature = signature)
        }
        val changesToday = if (state.dayKey == today) state.changesToday else 0
        return state.copy(
            currentCaseId = caseId,
            changesToday = changesToday + 1,
            dayKey = today,
            lastChangedAt = now,
            renderedSignature = signature,
        )
    }

    fun afterRestore(state: WallpaperState): WallpaperState = state.copy(currentCaseId = null, renderedSignature = null)
}
