package app.missingwidget.core.data.surface

import app.missingwidget.core.model.SyncReason

/**
 * 동기화가 끝난 뒤 다시 그려야 하는 화면(홈 위젯, 잠금화면).
 * 각 모듈이 Hilt @IntoSet으로 등록하고, 동기화 엔진은 구현을 몰라도 된다.
 */
interface SurfaceRefresher {
    suspend fun refresh(reason: SyncReason)

    /** 동의 철회·전체 숨김 때 즉시 내린다(잠금화면은 복원). */
    suspend fun clear()
}

/** 앱 화면에서 홈 화면에 위젯을 바로 붙이는 기능. 위젯 모듈이 구현한다. */
interface WidgetPinRequester {
    fun isSupported(): Boolean
    fun requestPin(): Boolean

    /** 이미 홈 화면에 붙어 있는지. 목록 화면의 "위젯 추가" 카드를 숨길 때 쓴다. */
    fun hasAnyWidget(): Boolean
}
