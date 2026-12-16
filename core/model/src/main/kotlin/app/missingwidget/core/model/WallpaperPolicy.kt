package app.missingwidget.core.model

/** 잠금화면 카드 교체 상태. 기기 DB에 한 줄로 둔다. */
data class WallpaperState(
    val currentCaseId: String? = null,
    /** 오늘(dayKey) 교체 횟수. */
    val changesToday: Int = 0,
    /** yyyy-MM-dd */
    val dayKey: String = "",
    val lastChangedAt: Long? = null,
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
    ): WallpaperAction {
        val current = state.currentCaseId
        val restoreIfShowing = if (current != null) WallpaperAction.Restore else WallpaperAction.Keep

        if (!enabled) return restoreIfShowing
        if (lastSuccessAt == null || now - lastSuccessAt > RESTORE_AFTER_MS) return restoreIfShowing

        if (current != null && current !in activeCaseIds) {
            return if (topCaseId != null) WallpaperAction.Show(topCaseId) else WallpaperAction.Restore
        }
        if (topCaseId == null) return restoreIfShowing
        if (topCaseId == current) return WallpaperAction.Keep

        val changesToday = if (state.dayKey == today) state.changesToday else 0
        if (changesToday >= MAX_CHANGES_PER_DAY) return WallpaperAction.Keep
        val last = state.lastChangedAt
        if (last != null && now - last < MIN_INTERVAL_MS) return WallpaperAction.Keep
        return WallpaperAction.Show(topCaseId)
    }

    fun afterShow(state: WallpaperState, caseId: String, now: Long, today: String): WallpaperState {
        val changesToday = if (state.dayKey == today) state.changesToday else 0
        return state.copy(currentCaseId = caseId, changesToday = changesToday + 1, dayKey = today, lastChangedAt = now)
    }

    fun afterRestore(state: WallpaperState): WallpaperState = state.copy(currentCaseId = null)
}
