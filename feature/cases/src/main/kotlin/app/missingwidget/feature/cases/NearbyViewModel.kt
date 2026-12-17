package app.missingwidget.feature.cases

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.missingwidget.core.data.repo.CaseRepository
import app.missingwidget.core.data.repo.SyncStateRepository
import app.missingwidget.core.data.settings.SettingsRepository
import app.missingwidget.core.data.surface.WidgetPinRequester
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.CasePriority
import app.missingwidget.core.model.LocationMode
import app.missingwidget.core.model.LocationPolicy
import app.missingwidget.core.model.Origin
import app.missingwidget.core.model.PhotoSize
import app.missingwidget.core.model.Proximity
import app.missingwidget.core.model.SyncReason
import app.missingwidget.core.model.WidgetDisplay
import app.missingwidget.core.model.WidgetDisplayPolicy
import app.missingwidget.core.sync.SyncScheduler
import app.missingwidget.core.sync.location.LocationTracker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

data class NearbyTab(val key: String, val label: String, val placeLine: String)

data class NearbyUiState(
    val loading: Boolean = true,
    val tabs: List<NearbyTab> = emptyList(),
    val selected: NearbyTab? = null,
    val cards: List<CaseCard> = emptyList(),
    val photos: Map<String, File?> = emptyMap(),
    val now: Long = 0L,
    val checkedAt: Long? = null,
    val radiusKm: Int = 5,
    val isDemo: Boolean = false,
    val showWidgetCard: Boolean = false,
    val needsBackgroundLocation: Boolean = false,
    /**
     * 위젯과 같은 기준으로 정한 상태(정상 0건 / 일부만 확인 / 받기 실패 / 확인 중 / 기한 지남).
     * 카드가 있을 때도 stale·partial을 보고 안내 줄을 띄운다.
     */
    val display: WidgetDisplay? = null,
    /** 마지막 성공이 24시간을 넘었다. 이미 찾은 사람일 수 있어 사진을 모두 가린다. */
    val photosHidden: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NearbyViewModel @Inject constructor(
    private val cases: CaseRepository,
    private val settings: SettingsRepository,
    syncState: SyncStateRepository,
    private val scheduler: SyncScheduler,
    private val tracker: LocationTracker,
    private val pin: WidgetPinRequester,
    private val clock: Clock,
) : ViewModel() {
    private val selectedKey = MutableStateFlow<String?>(null)
    private val widgetPinned = MutableStateFlow(pin.hasAnyWidget())

    private data class Base(
        val tabs: List<NearbyTab>,
        val selected: NearbyTab?,
        val origins: List<Origin>,
        val radiusKm: Int,
        val checkedAt: Long?,
        val failedAt: Long?,
        val coversSettings: Boolean,
        val partial: Boolean,
        val background: Boolean,
    )

    /** 화면을 켜 둔 채로도 6시간 지연·24시간 사진 가림이 바뀌도록 1분마다 다시 계산한다. */
    private val ticker = flow {
        while (true) {
            emit(Unit)
            delay(60_000)
        }
    }

    private val base = combine(settings.settings, syncState.state, selectedKey) { s, state, key ->
        val now = clock.millis()
        val resolved = LocationPolicy.resolve(s, now, currentAreaLabel = "현재 위치")
        val tabs = resolved.all.map { origin ->
            val line = if (origin.key == LocationPolicy.CURRENT_KEY) {
                "현재 위치" + (state.currentAreaLabel?.let { " · $it" } ?: "")
            } else {
                val place = s.savedPlaces.firstOrNull { it.slot.name == origin.key }
                "${origin.label} · ${place?.label ?: ""}"
            }
            NearbyTab(origin.key, origin.label, line)
        }
        val selected = tabs.firstOrNull { it.key == key } ?: tabs.firstOrNull()
        Base(
            tabs = tabs,
            selected = selected,
            origins = resolved.all.filter { it.key == selected?.key },
            radiusKm = s.radiusKm,
            checkedAt = state.lastSuccessAt,
            failedAt = state.lastFailureAt,
            coversSettings = state.coverageKey == LocationPolicy.coverageKey(resolved.all, s.radiusKm),
            partial = state.partial,
            background = s.locationMode == LocationMode.CURRENT && s.consentedAt != null && !tracker.hasBackground(),
        )
    }

    val state: StateFlow<NearbyUiState> = base
        .flatMapLatest { b ->
            val source = if (b.selected == null) flowOf(emptyList()) else cases.observeForOrigins(listOf(b.selected.key))
            combine(source, widgetPinned, ticker) { list, pinned, _ ->
                val now = clock.millis()
                // 동네·반경을 바꾼 직후 새 목록을 받기 전에도 예전 지역 카드가 섞이지 않게, 지금 기준점 반경 안의 것만.
                val near = Proximity.nearAny(list, b.origins, b.radiusKm * 1000)
                val sorted = CasePriority.sort(near, b.origins, now, LocalDate.now(clock))
                val display = WidgetDisplayPolicy.decide(
                    hasOrigin = b.selected != null,
                    sortedCards = sorted,
                    lastSuccessAt = b.checkedAt,
                    now = now,
                    areaLabel = b.selected?.label,
                    lastFailureAt = b.failedAt,
                    coversSettings = b.coversSettings,
                    partial = b.partial,
                )
                val hidePhotos = WidgetDisplayPolicy.photosExpired(b.checkedAt, now)
                NearbyUiState(
                    loading = false,
                    tabs = b.tabs,
                    selected = b.selected,
                    cards = sorted,
                    // 한 사람씩 크게 보여 주므로 480px 사진을 먼저 쓰고, 없으면 가까운 크기로 대신한다.
                    photos = sorted.associate { it.id to if (hidePhotos) null else cases.photoFile(it.id, PhotoSize.MEDIUM) },
                    now = now,
                    checkedAt = b.checkedAt,
                    radiusKm = b.radiusKm,
                    isDemo = cases.isDemo,
                    showWidgetCard = pin.isSupported() && !pinned,
                    needsBackgroundLocation = b.background,
                    display = display,
                    photosHidden = hidePhotos,
                )
            }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NearbyUiState())

    fun select(key: String) {
        selectedKey.value = key
    }

    /** 화면이 열릴 때: 현재 위치 모드면 대략 위치를 한 번 받아 두고 동기화를 건다. */
    fun onResume() {
        widgetPinned.value = pin.hasAnyWidget()
        viewModelScope.launch {
            val s = settings.current()
            if (s.locationMode == LocationMode.CURRENT && s.consentedAt != null) {
                tracker.currentCoarse()?.let { settings.saveLocation(it) }
            }
            scheduler.requestSync(SyncReason.APP_OPEN)
        }
    }

    /** "다시 확인" 버튼. */
    fun refresh() {
        scheduler.requestSync(SyncReason.MANUAL)
    }

    fun requestPin() {
        pin.requestPin()
    }
}
