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
import app.missingwidget.core.model.WidgetDisplayPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * 4. 버전과 성공 시각(실패면 실패 시각)을 저장한 뒤 위젯과 잠금화면을 다시 그린다.
 * 5. 마지막 성공 24시간 뒤에 네트워크 없이 다시 그리도록 예약한다(오프라인이어도 사진을 가리게).
 * 같은 프로세스 안에서는 Mutex로, 프로세스 밖에서는 WorkManager 고유 작업으로 직렬화한다.
 *
 * 동의 철회·전체 삭제(clearEverything)는 진행 중인 동기화를 기다리지 않고 바로 지운다. 대신 세대 번호를
 * 올려, 그 전에 시작한 동기화가 늦게 끝나도 카드·위치·상태를 다시 쓰지 못하게 한다.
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

    /** 기기 데이터를 쓰는 순간과 지우는 순간이 겹치지 않게 하는 짧은 잠금. 네트워크를 기다리는 동안은 잡지 않는다. */
    private val writeLock = Mutex()

    @Volatile private var generation = 0L

    /** 동기화 도중 모두 지워졌다. 이 동기화의 결과는 버린다. */
    private class ClearedDuringSync : Exception()

    suspend fun sync(reason: SyncReason, signal: ChangeSignal? = null): SyncResult = mutex.withLock {
        val startGen = generation
        val now = clock.millis()
        val s = settings.current()
        val origins = LocationPolicy.resolve(s, now)
        val state = syncState.get()
        val radiusMeters = s.radiusKm * 1000
        val current = origins.all.firstOrNull { it.key == LocationPolicy.CURRENT_KEY }
        val coverage = LocationPolicy.coverageKey(origins.all, s.radiusKm)

        var plan = SyncPlanner.plan(
            reason = reason,
            signal = signal,
            origins = origins.all,
            radiusMeters = radiusMeters,
            movedSinceLastNearby = current != null && LocationPolicy.movedEnough(s.lastNearbyPoint, current.point),
            hasEverFetched = state.lastNearbyAt != null,
            originsChanged = state.lastNearbyAt != null && state.coverageKey != coverage,
        )

        if (plan.clearEverything) {
            clearEverything()
            return@withLock SyncResult.Success
        }

        val result = try {
            guarded(startGen) { cases.remove(plan.removeIds) }
            var version = state.version
            var contacted = false
            var partial = state.partial

            if (plan.fetchChanges) {
                val changes = api.changes(since = state.version)
                contacted = true
                version = maxOf(version, changes.version)
                val after = SyncPlanner.afterChanges(changes, origins.all, radiusMeters)
                guarded(startGen) { cases.remove(after.removeIds) }
                plan = plan.copy(fetchNearby = plan.fetchNearby || after.fetchNearby)
            }

            if (plan.fetchNearby) {
                val fetched = fetchNearby(origins.all, s.radiusKm, s.lockscreenEnabled, startGen)
                version = maxOf(version, fetched.version)
                partial = fetched.partial
                contacted = true
                // 동의를 철회했으면 SettingsRepository가 쓰지 않는다.
                current?.let { guarded(startGen) { settings.markNearbySent(it.point) } }
            }
            guarded(startGen) {
                cases.keepOnlyOrigins(origins.all.map { it.key })
                syncState.update {
                    it.copy(
                        version = maxOf(version, signal?.version ?: 0),
                        lastSuccessAt = if (contacted) now else it.lastSuccessAt,
                        lastNearbyAt = if (plan.fetchNearby) now else it.lastNearbyAt,
                        partial = partial,
                        coverageKey = if (plan.fetchNearby) coverage else it.coverageKey,
                    )
                }
            }
            SyncResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: ClearedDuringSync) {
            // 철회·삭제와 겹쳤다. 그사이 받은 사진 등이 남지 않게 한 번 더 지운다.
            writeLock.withLock { cases.clearAll() }
            SyncResult.Success
        } catch (e: Exception) {
            Log.w(TAG, "동기화 실패: ${e.javaClass.simpleName}")
            runCatching { guarded(startGen) { syncState.update { it.copy(lastFailureAt = now) } } }
            SyncResult.Retry
        }

        var surfaceFailed = false
        refreshers.forEach { refresher ->
            runCatching { refresher.refresh(reason) }.onFailure {
                if (it is CancellationException) throw it
                surfaceFailed = true
                Log.w(TAG, "화면 갱신 실패: ${it.javaClass.simpleName}")
            }
        }
        scheduleFollowUps(now)
        // 오프라인 점검에서 잠금화면 복원 등이 실패하면 다시 시도한다.
        if (reason == SyncReason.EXPIRY_CHECK && surfaceFailed) SyncResult.Retry else result
    }

    /** 지우기와 겹치지 않게 쓴다. 이 동기화가 시작된 뒤 모두 지워졌으면 쓰지 않고 멈춘다. */
    private suspend fun <T> guarded(startGen: Long, block: suspend () -> T): T = writeLock.withLock {
        if (generation != startGen) throw ClearedDuringSync()
        block()
    }

    private class Fetched(val version: Long, val partial: Boolean)

    /** 기준점마다 근접 목록을 받아 DB를 맞춘다. 받은 버전 중 가장 큰 값과 일부 확인 여부를 돌려준다. */
    private suspend fun fetchNearby(origins: List<Origin>, radiusKm: Int, lockscreen: Boolean, startGen: Long): Fetched {
        val installId = settings.installId()
        var version = 0L
        var partial = false
        origins.forEachIndexed { index, origin ->
            val point = origin.point
            val response = api.nearby(NearbyRequest(lat = point.lat, lng = point.lng, radiusKm = radiusKm, installId = installId))
            version = maxOf(version, response.version)
            partial = partial || response.partial
            val now = clock.millis()
            val sorted = CasePriority.sort(response.cases, listOf(origin), now, LocalDate.now(clock))
            guarded(startGen) { cases.replaceOrigin(origin.key, sorted) }
            sorted.forEachIndexed { rank, card ->
                if (generation != startGen) throw ClearedDuringSync()
                // 사진 실패는 동기화 전체를 실패로 만들지 않는다. 다음 동기화에서 다시 받는다.
                runCatching {
                    cases.ensurePhoto(card, PhotoSize.SMALL, now)
                    // 넘기기 화면과 위젯이 한 사람씩 크게 보여 주므로, 서버가 주는 10명 모두 480px 사진을 받는다.
                    if (rank < MEDIUM_PHOTO_RANKS) cases.ensurePhoto(card, PhotoSize.MEDIUM, now)
                    // 1080px 사진은 잠금화면 카드를 켠 경우, 위젯 기준점의 1순위에만 받는다.
                    if (lockscreen && index == 0 && rank == 0) cases.ensurePhoto(card, PhotoSize.LARGE, now)
                }.onFailure { if (it is CancellationException) throw it }
            }
        }
        if (generation != startGen) throw ClearedDuringSync()
        return Fetched(version, partial)
    }

    /** 다시 그릴 시각들을 예약한다. 둘 다 네트워크를 쓰지 않는다. */
    private suspend fun scheduleFollowUps(now: Long) {
        // "지금 찾는 중" 띠가 끝나는 시각
        val next = cases.all().mapNotNull { it.searchingNowUntil }.filter { it > now }.minOrNull()
        if (next != null) scheduler.scheduleSearchingExpiry(next - now)
        // 마지막 성공 24시간 뒤: 인터넷이 없어도 사진을 가리고 잠금화면을 되돌린다.
        val last = syncState.get().lastSuccessAt
        if (last != null) {
            val deadline = last + WidgetDisplayPolicy.HIDE_AFTER_MS + EXPIRY_MARGIN_MS
            if (deadline > now) scheduler.scheduleExpiryCheck(deadline - now)
        }
    }

    /**
     * 전체 숨김 스위치, 동의 철회, 전체 삭제: 카드·사진·상태를 지우고 위젯을 비우고 잠금화면을 복원한다.
     * 진행 중인 동기화를 기다리지 않는다. 세대 번호를 올려 그 동기화가 나중에 다시 쓰지 못하게 한다.
     */
    suspend fun clearEverything() {
        writeLock.withLock {
            generation++
            cases.clearAll()
            syncState.clear()
        }
        refreshers.forEach { runCatching { it.clear() } }
    }

    private companion object {
        const val TAG = "SyncEngine"

        /** 480px 사진을 받을 순위 수. 서버도 기준점마다 최대 10명을 준다. */
        const val MEDIUM_PHOTO_RANKS = 10

        /** 24시간 기준을 확실히 넘긴 뒤에 돌도록 조금 늦게 예약한다. */
        const val EXPIRY_MARGIN_MS = 60_000L
    }
}
