package app.missingwidget.core.sync

import android.util.Log
import app.missingwidget.core.data.api.MissingApi
import app.missingwidget.core.data.repo.CaseRepository
import app.missingwidget.core.data.repo.SyncStateRepository
import app.missingwidget.core.data.settings.SettingsRepository
import app.missingwidget.core.data.surface.SurfaceRefresher
import app.missingwidget.core.model.CasePriority
import app.missingwidget.core.model.ChangeSignal
import app.missingwidget.core.model.LocationPolicy
import app.missingwidget.core.model.NearbyRequest
import app.missingwidget.core.model.Origin
import app.missingwidget.core.model.PhotoSize
import app.missingwidget.core.model.SyncPlanner
import app.missingwidget.core.model.SyncReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SyncResult {
    data object Success : SyncResult
    /** 네트워크 오류. WorkManager가 다시 시도한다. */
    data object Retry : SyncResult
}

/**
 * 모든 갱신은 sync(이유) 하나로 들어온다(설계서 "동기화 엔진").
 * 1. 삭제 ID가 있으면 DB 행과 사진 폴더를 먼저 지운다.
 * 2. 추가 건이 내 기준점과 겹칠 때만 근접 API를 부른다.
 * 3. 근접 응답으로 DB를 맞추고, 빠진 사진을 받는다.
 * 4. 버전과 성공 시각을 저장한 뒤 위젯과 잠금화면을 다시 그린다.
 * 같은 프로세스 안에서는 Mutex로, 프로세스 밖에서는 WorkManager 고유 작업으로 직렬화한다.
 */
@Singleton
class SyncEngine @Inject constructor(
    private val api: MissingApi,
    private val cases: CaseRepository,
    private val syncState: SyncStateRepository,
    private val settings: SettingsRepository,
    private val refreshers: Set<@JvmSuppressWildcards SurfaceRefresher>,
    private val scheduler: SyncScheduler,
    private val clock: Clock,
) {
    private val mutex = Mutex()

    suspend fun sync(reason: SyncReason, signal: ChangeSignal? = null): SyncResult = mutex.withLock {
        val now = clock.millis()
        val s = settings.current()
        val origins = LocationPolicy.resolve(s, now)
        val state = syncState.get()
        val radiusMeters = s.radiusKm * 1000
        val current = origins.all.firstOrNull { it.key == LocationPolicy.CURRENT_KEY }

        var plan = SyncPlanner.plan(
            reason = reason,
            signal = signal,
            origins = origins.all,
            radiusMeters = radiusMeters,
            movedSinceLastNearby = current != null && LocationPolicy.movedEnough(s.lastNearbyPoint, current.point),
            hasEverFetched = state.lastNearbyAt != null,
        )

        if (plan.clearEverything) {
            clearEverything()
            return@withLock SyncResult.Success
        }

        val result = try {
            cases.remove(plan.removeIds)
            var version = state.version
            var contacted = false

            if (plan.fetchChanges) {
                val changes = api.changes(since = state.version)
                contacted = true
                version = maxOf(version, changes.version)
                val after = SyncPlanner.afterChanges(changes, origins.all, radiusMeters)
                cases.remove(after.removeIds)
                plan = plan.copy(fetchNearby = plan.fetchNearby || after.fetchNearby)
            }

            if (plan.fetchNearby) {
                version = maxOf(version, fetchNearby(origins.all, s.radiusKm, s.lockscreenEnabled))
                contacted = true
                current?.let { settings.markNearbySent(it.point) }
            }
            cases.keepOnlyOrigins(origins.all.map { it.key })

            syncState.update {
                it.copy(
                    version = maxOf(version, signal?.version ?: 0),
                    lastSuccessAt = if (contacted) now else it.lastSuccessAt,
                    lastNearbyAt = if (plan.fetchNearby) now else it.lastNearbyAt,
                )
            }
            SyncResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "동기화 실패(네트워크): ${e.javaClass.simpleName}")
            SyncResult.Retry
        } catch (e: Exception) {
            Log.w(TAG, "동기화 실패: ${e.javaClass.simpleName}")
            SyncResult.Retry
        }

        scheduleSearchingExpiry(now)
        refreshers.forEach { runCatching { it.refresh(reason) } }
        result
    }

    /** 기준점마다 근접 목록을 받아 DB를 맞춘다. 받은 버전 중 가장 큰 값을 돌려준다. */
    private suspend fun fetchNearby(origins: List<Origin>, radiusKm: Int, lockscreen: Boolean): Long {
        val installId = settings.installId()
        var version = 0L
        origins.forEachIndexed { index, origin ->
            val point = origin.point
            val response = api.nearby(NearbyRequest(lat = point.lat, lng = point.lng, radiusKm = radiusKm, installId = installId))
            version = maxOf(version, response.version)
            val sorted = CasePriority.sort(response.cases, listOf(origin), clock.millis(), LocalDate.now(clock))
            cases.replaceOrigin(origin.key, sorted)
            sorted.forEachIndexed { rank, card ->
                // 사진 실패는 동기화 전체를 실패로 만들지 않는다. 다음 동기화에서 다시 받는다.
                runCatching {
                    cases.ensurePhoto(card, PhotoSize.SMALL)
                    // 넘기기 화면과 위젯이 한 사람씩 크게 보여 주므로, 서버가 주는 10명 모두 480px 사진을 받는다.
                    if (rank < MEDIUM_PHOTO_RANKS) cases.ensurePhoto(card, PhotoSize.MEDIUM)
                    // 1080px 사진은 잠금화면 카드를 켠 경우, 위젯 기준점의 1순위에만 받는다.
                    if (lockscreen && index == 0 && rank == 0) cases.ensurePhoto(card, PhotoSize.LARGE)
                }.onFailure { if (it is CancellationException) throw it }
            }
        }
        return version
    }

    /** "지금 찾는 중" 띠가 끝나는 시각에 다시 그리도록 예약한다. 네트워크는 쓰지 않는다. */
    private suspend fun scheduleSearchingExpiry(now: Long) {
        val next = cases.all().mapNotNull { it.searchingNowUntil }.filter { it > now }.minOrNull()
        if (next != null) scheduler.scheduleSearchingExpiry(next - now)
    }

    /** 전체 숨김 스위치 또는 동의 철회: 카드·사진을 지우고 위젯을 비우고 잠금화면을 복원한다. */
    suspend fun clearEverything() {
        cases.clearAll()
        syncState.clear()
        refreshers.forEach { runCatching { it.clear() } }
    }

    private companion object {
        const val TAG = "SyncEngine"

        /** 480px 사진을 받을 순위 수. 서버도 기준점마다 최대 10명을 준다. */
        const val MEDIUM_PHOTO_RANKS = 10
    }
}
