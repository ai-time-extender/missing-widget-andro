package app.missingwidget.core.sync

import android.content.Context
import app.missingwidget.core.data.direct.DataSourceInfo
import app.missingwidget.core.data.settings.SettingsRepository
import app.missingwidget.core.model.ConsentKind
import app.missingwidget.core.model.LocationMode
import app.missingwidget.core.model.SyncReason
import app.missingwidget.core.model.UserSettings
import app.missingwidget.core.sync.fcm.Topics
import app.missingwidget.core.sync.location.LocationTracker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** 온보딩과 설정 화면이 함께 쓰는 동작: 시작, 동의 기록, 철회, 전체 삭제. */
@Singleton
class AccountActions @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val tracker: LocationTracker,
    private val scheduler: SyncScheduler,
    private val engine: SyncEngine,
    private val dataSource: DataSourceInfo,
    private val clock: Clock,
) {
    /** 위치 동의 후 시작. 두 가지 필수 동의를 함께 기록한다. */
    suspend fun finishOnboardingWithLocation() {
        val now = clock.millis()
        val installId = settings.installId()
        settings.update {
            it.copy(
                ageConfirmed = true,
                consentedAt = now,
                termsVersion = UserSettings.TERMS_VERSION,
                onboarded = true,
                locationMode = LocationMode.CURRENT,
            )
        }
        ConsentWorker.enqueue(context, installId, UserSettings.TERMS_VERSION, granted = true, at = now, kinds = ConsentKind.entries)
        start()
        tracker.currentCoarse()?.let { settings.saveLocation(it) }
        scheduler.requestSync(SyncReason.SETTINGS_CHANGED)
    }

    /** 위치 대신 동네를 직접 정하는 길. 위치 동의는 받지 않는다. */
    suspend fun finishOnboardingWithSavedPlaces() {
        settings.installId()
        settings.update { it.copy(ageConfirmed = true, onboarded = true, locationMode = LocationMode.SAVED) }
        start()
    }

    /** 앱 시작, 부팅, 설정 변경 뒤에 부른다. 같은 요청을 여러 번 걸어도 하나로 합쳐진다. */
    suspend fun start() {
        val s = settings.current()
        if (!s.onboarded) return
        // 앱을 열 때마다 인터넷 없이도 기한(24시간)이 지난 사진·잠금화면을 바로 정리한다.
        scheduler.requestLocalRefresh()
        scheduler.schedulePeriodic()
        Topics.subscribe(context)
        if (s.locationMode == LocationMode.CURRENT && s.consentedAt != null && tracker.hasCoarse()) tracker.start() else tracker.stop()
    }

    suspend fun setLocationMode(mode: LocationMode) {
        settings.update { it.copy(locationMode = mode, lastNearbyPoint = if (mode == LocationMode.SAVED) null else it.lastNearbyPoint) }
        if (mode == LocationMode.CURRENT) tracker.currentCoarse()?.let { settings.saveLocation(it) }
        start()
        scheduler.requestSync(SyncReason.SETTINGS_CHANGED)
    }

    /**
     * 위치 동의 철회: 위치 요청을 끊고 기기의 위치 값을 지운 뒤 저장한 동네로만 돈다.
     * 진행 중이던 동기화는 clearEverything이 올린 세대 번호 때문에 결과를 쓰지 못하고, 위치 저장은
     * SettingsRepository가 동의 여부를 확인하고 쓰므로 철회 뒤에 위치가 다시 저장되지 않는다.
     */
    suspend fun withdrawLocationConsent() {
        val now = clock.millis()
        val installId = settings.installId()
        tracker.stop()
        settings.update {
            it.copy(
                consentedAt = null,
                locationMode = LocationMode.SAVED,
                lastLocation = null,
                lastNearbyPoint = null,
            )
        }
        ConsentWorker.enqueue(context, installId, UserSettings.TERMS_VERSION, granted = false, at = now, kinds = ConsentKind.entries)
        engine.clearEverything()
        scheduler.requestSync(SyncReason.SETTINGS_CHANGED)
    }

    /** 이 기기의 모든 데이터 삭제: 카드, 사진, 설정, 잠금화면 복원용 사진까지. 새로 설치한 것처럼 된다. */
    suspend fun deleteAllData() {
        val s = settings.current()
        if (s.consentedAt != null) {
            ConsentWorker.enqueue(context, s.installId, UserSettings.TERMS_VERSION, granted = false, at = clock.millis(), kinds = ConsentKind.entries)
        }
        tracker.stop()
        scheduler.cancelAll()
        Topics.unsubscribe(context)
        engine.clearEverything()
        File(context.noBackupFilesDir, "lockscreen").deleteRecursively()
        // 안전Dream·중계 캐시(목록, 동네 좌표, 상태)를 파일과 메모리에서 모두 지운다.
        dataSource.clearCache()
        settings.reset()
    }
}
