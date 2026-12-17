package app.missingwidget.feature.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.missingwidget.core.data.address.AddressHit
import app.missingwidget.core.data.address.AddressSearchException
import app.missingwidget.core.data.address.KakaoAddressSearch
import app.missingwidget.core.data.direct.DataMode
import app.missingwidget.core.data.direct.DataSourceInfo
import app.missingwidget.core.data.direct.DirectStatus
import app.missingwidget.core.data.settings.SettingsRepository
import app.missingwidget.core.data.surface.SurfaceRefresher
import app.missingwidget.core.model.LocationMode
import app.missingwidget.core.model.PlaceSlot
import app.missingwidget.core.model.RestoreMode
import app.missingwidget.core.model.SavedPlace
import app.missingwidget.core.model.SyncReason
import app.missingwidget.core.model.UserSettings
import app.missingwidget.core.sync.AccountActions
import app.missingwidget.core.sync.SyncScheduler
import app.missingwidget.core.sync.location.LocationTracker
import app.missingwidget.lockscreen.RestoreImageStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AddressMatch(val hit: AddressHit, val dong: Dong?)

data class AddressSearchState(
    val loading: Boolean = false,
    val query: String = "",
    val matches: List<AddressMatch> = emptyList(),
    val error: String? = null,
)

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val dataMode: DataMode = DataMode.DEMO,
    val direct: DirectStatus = DirectStatus(),
    val loaded: Boolean = false,
    val hasBackground: Boolean = false,
    val hasRestoreImage: Boolean = false,
    val dongSearch: DongSearch? = null,
    val addressAvailable: Boolean = false,
    val addressSearch: AddressSearchState = AddressSearchState(),
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val actions: AccountActions,
    private val scheduler: SyncScheduler,
    private val tracker: LocationTracker,
    private val restoreImage: RestoreImageStore,
    private val dongs: DongDirectory,
    private val refreshers: Set<@JvmSuppressWildcards SurfaceRefresher>,
    private val source: DataSourceInfo,
    private val addresses: KakaoAddressSearch,
) : ViewModel() {
    private val addressState = MutableStateFlow(AddressSearchState())
    private var addressJob: Job? = null
    private val permissions = MutableStateFlow(tracker.hasBackground() to restoreImage.exists())
    private val results = MutableStateFlow<DongSearch?>(null)
    private var searchJob: Job? = null

    private val base = combine(settings.settings, permissions, results, source.status) { s, (bg, img), found, direct ->
        SettingsUiState(
            settings = s,
            dataMode = source.mode,
            direct = direct,
            loaded = true,
            hasBackground = bg,
            hasRestoreImage = img,
            dongSearch = found,
            addressAvailable = addresses.isConfigured,
        )
    }

    val state: StateFlow<SettingsUiState> = combine(base, addressState) { b, a -> b.copy(addressSearch = a) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun onResume() {
        permissions.value = tracker.hasBackground() to restoreImage.exists()
    }

    /** 현재 위치 모드는 위치 동의가 있어야 고를 수 있다. 없으면 false를 돌려 안내 화면으로 보낸다. */
    fun setMode(mode: LocationMode): Boolean {
        if (mode == LocationMode.CURRENT && (state.value.settings.consentedAt == null || !tracker.hasCoarse())) return false
        viewModelScope.launch { actions.setLocationMode(mode) }
        return true
    }

    fun setRadius(km: Int) = changeAndSync { it.copy(radiusKm = km) }

    /** 글자를 칠 때마다 부르므로 잠깐 기다렸다가 마지막 검색만 한다. */
    fun search(query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(150)
            results.value = dongs.search(query)
        }
    }

    /** 도로명·지번 주소 검색. 검색 버튼을 누를 때만 카카오로 보낸다. */
    fun searchAddress(query: String) {
        if (query.isBlank()) return
        addressJob?.cancel()
        addressState.value = AddressSearchState(loading = true, query = query)
        addressJob = viewModelScope.launch {
            addressState.value = try {
                val hits = addresses.search(query)
                AddressSearchState(query = query, matches = hits.map { AddressMatch(it, dongs.forAddress(it)) })
            } catch (e: AddressSearchException) {
                AddressSearchState(query = query, error = e.message)
            }
        }
    }

    fun clearAddressSearch() {
        addressJob?.cancel()
        addressState.value = AddressSearchState()
    }

    fun savePlace(slot: PlaceSlot, dong: Dong) = changeAndSync { s ->
        val place = SavedPlace(slot = slot, label = dong.name, point = dong.point, sigunguCode = dong.sigunguCode)
        s.copy(savedPlaces = (s.savedPlaces.filter { it.slot != slot } + place).take(UserSettings.MAX_SAVED_PLACES))
    }

    fun removePlace(slot: PlaceSlot) = changeAndSync { s -> s.copy(savedPlaces = s.savedPlaces.filter { it.slot != slot }) }

    fun setLockscreen(enabled: Boolean) {
        changeAndRedraw { it.copy(lockscreenEnabled = enabled) }
        // 켤 때는 큰 사진이 필요하므로 한 번 받아 온다.
        if (enabled) scheduler.requestSync(SyncReason.SETTINGS_CHANGED)
    }

    fun setRestoreMode(mode: RestoreMode) = changeAndRedraw { it.copy(restoreMode = mode) }

    fun pickedRestoreImage(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            if (restoreImage.save(uri)) {
                permissions.value = permissions.value.first to true
                settings.update { it.copy(restoreMode = RestoreMode.PICKED_IMAGE) }
            }
        }
    }

    /** 문제 확인용: 30분 캐시를 건너뛰고 지금 새로 받는다. */
    fun refetchNow() {
        source.invalidate()
        scheduler.requestSync(SyncReason.MANUAL)
    }

    fun withdrawConsent() {
        viewModelScope.launch { actions.withdrawLocationConsent() }
    }

    fun deleteAll(onDone: () -> Unit) {
        viewModelScope.launch {
            actions.deleteAllData()
            onDone()
        }
    }

    private fun changeAndSync(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch {
            settings.update(transform)
            scheduler.requestSync(SyncReason.SETTINGS_CHANGED)
        }
    }

    /** 잠금화면 설정은 네트워크 없이 바로 반영한다(끄면 즉시 복원). */
    private fun changeAndRedraw(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch {
            settings.update(transform)
            refreshers.forEach { runCatching { it.refresh(SyncReason.SETTINGS_CHANGED) } }
        }
    }
}
