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
import app.missingwidget.core.model.SyncReason
import app.missingwidget.core.sync.SyncScheduler
import app.missingwidget.core.sync.location.LocationTracker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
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

    private data class Base(val tabs: List<NearbyTab>, val selected: NearbyTab?, val origins: List<Origin>, val radiusKm: Int, val checkedAt: Long?, val background: Boolean)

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
            background = s.locationMode == LocationMode.CURRENT && s.consentedAt != null && !tracker.hasBackground(),
        )
    }

    val state: StateFlow<NearbyUiState> = base
        .flatMapLatest { b ->
            val source = if (b.selected == null) flowOf(emptyList()) else cases.observeForOrigins(listOf(b.selected.key))
            combine(source, widgetPinned) { list, pinned ->
                val now = clock.millis()
                val sorted = CasePriority.sort(list, b.origins, now, LocalDate.now(clock))
                NearbyUiState(
                    loading = false,
                    tabs = b.tabs,
                    selected = b.selected,
                    cards = sorted,
                    // 한 사람씩 크게 보여 주므로 480px 사진을 먼저 쓰고, 없으면 가까운 크기로 대신한다.
                    photos = sorted.associate { it.id to cases.photoFile(it.id, PhotoSize.MEDIUM) },
                    now = now,
                    checkedAt = b.checkedAt,
                    radiusKm = b.radiusKm,
                    isDemo = cases.isDemo,
                    showWidgetCard = pin.isSupported() && !pinned,
                    needsBackgroundLocation = b.background,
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
                tracker.currentCoarse()?.let { settings.saveLocation(it, clock.millis()) }
            }
            scheduler.requestSync(SyncReason.APP_OPEN)
        }
    }

    fun requestPin() {
        pin.requestPin()
    }
}
