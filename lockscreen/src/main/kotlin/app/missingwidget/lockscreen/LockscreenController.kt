package app.missingwidget.lockscreen

import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import android.view.WindowManager
import app.missingwidget.core.data.repo.CaseRepository
import app.missingwidget.core.data.repo.SyncStateRepository
import app.missingwidget.core.data.repo.WallpaperStateRepository
import app.missingwidget.core.data.settings.SettingsRepository
import app.missingwidget.core.data.surface.SurfaceRefresher
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.CasePriority
import app.missingwidget.core.model.LocationPolicy
import app.missingwidget.core.model.PhotoSize
import app.missingwidget.core.model.Proximity
import app.missingwidget.core.model.RestoreMode
import app.missingwidget.core.model.SyncReason
import app.missingwidget.core.model.WallpaperAction
import app.missingwidget.core.model.WallpaperPolicy
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 잠금화면 카드 교체와 복원. 설계서 "잠금화면 카드".
 * 잠금화면 배경만 바꾸고(FLAG_LOCK), 백업은 허용하지 않는다.
 */
@Singleton
class LockscreenController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val cases: CaseRepository,
    private val syncState: SyncStateRepository,
    private val wallpaperState: WallpaperStateRepository,
    private val restoreImage: RestoreImageStore,
    private val clock: Clock,
) : SurfaceRefresher {
    private val mutex = Mutex()
    private val renderer = LockCardRenderer()
    private val wallpaper get() = WallpaperManager.getInstance(context)

    override suspend fun refresh(reason: SyncReason): Unit = mutex.withLock {
        val now = clock.millis()
        val today = LocalDate.now(clock)
        val s = settings.current()
        val state = wallpaperState.get()
        val sync = syncState.get()
        // 잠금화면은 기준점 하나(현재 위치 또는 첫 동네)만 본다. 동네·반경을 바꾼 직후에도 예전 지역 카드를 쓰지 않게
        // 지금 기준점 반경 안의 카드만 남긴다.
        val origin = LocationPolicy.resolve(s, now).primary.take(1)
        val sorted = if (origin.isEmpty()) {
            emptyList()
        } else {
            CasePriority.sort(Proximity.nearAny(cases.forOrigins(origin.map { it.key }), origin, s.radiusKm * 1000), origin, now, today)
        }
        val top = sorted.firstOrNull()
        val action = WallpaperPolicy.decide(
            state = state,
            enabled = s.lockscreenEnabled,
            topCaseId = top?.id,
            activeCaseIds = sorted.mapTo(HashSet()) { it.id },
            lastSuccessAt = sync.lastSuccessAt,
            now = now,
            today = today.toString(),
            topSignature = top?.let { signature(it) },
        )
        when (action) {
            WallpaperAction.Keep -> Unit
            WallpaperAction.Restore -> {
                restore(s.restoreMode)
                wallpaperState.put(WallpaperPolicy.afterRestore(state))
            }
            is WallpaperAction.Show -> {
                val card = sorted.first { it.id == action.caseId }
                val (w, h) = screenSize()
                val bitmap = renderer.render(
                    card = card,
                    photo = cases.photoFile(card.id, PhotoSize.LARGE),
                    widthPx = w,
                    heightPx = h,
                    checkedAt = sync.lastSuccessAt ?: now,
                )
                withContext(Dispatchers.IO) {
                    wallpaper.setBitmap(bitmap, null, false, WallpaperManager.FLAG_LOCK)
                }
                bitmap.recycle()
                wallpaperState.put(WallpaperPolicy.afterShow(state, card.id, now, today.toString(), signature(card)))
            }
        }
    }

    /**
     * 잠금화면에 그린 내용의 지문: 카드 글(이름·나이·성별·옷차림·동네)과 사진 파일.
     * 같은 건이라도 경찰청이 내용이나 사진을 정정하면 달라져 다시 그린다.
     */
    private fun signature(card: CaseCard): String {
        val photo = cases.photoFile(card.id, PhotoSize.LARGE)
        return listOf(
            card.headline, card.knownDress, card.geo.areaLabel, card.occurredOn, card.photoToken,
            photo?.path, photo?.length(),
        ).joinToString("|").hashCode().toString(16)
    }

    /** 동의 철회, 전체 숨김, 데이터 삭제 때. 보이던 카드가 있으면 바로 되돌린다. */
    override suspend fun clear(): Unit = mutex.withLock {
        val state = wallpaperState.get()
        if (state.currentCaseId != null) {
            restore(settings.current().restoreMode)
            wallpaperState.put(WallpaperPolicy.afterRestore(state))
        }
    }

    /** 설정에서 기능을 끌 때. 정책을 거치지 않고 바로 되돌린다. */
    suspend fun disableNow() = clear()

    private suspend fun restore(mode: RestoreMode): Unit = withContext(Dispatchers.IO) {
        val (w, h) = screenSize()
        val picked = if (mode == RestoreMode.PICKED_IMAGE) restoreImage.load(maxOf(w, h)) else null
        if (picked != null) {
            wallpaper.setBitmap(picked, null, false, WallpaperManager.FLAG_LOCK)
            picked.recycle()
        } else {
            // 잠금화면 배경을 지우면 홈 화면 배경을 함께 쓴다.
            wallpaper.clear(WallpaperManager.FLAG_LOCK)
        }
    }

    private fun screenSize(): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = context.resources.displayMetrics
            metrics.widthPixels to metrics.heightPixels
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class LockscreenModule {
    @Binds
    @IntoSet
    abstract fun refresher(impl: LockscreenController): SurfaceRefresher
}
