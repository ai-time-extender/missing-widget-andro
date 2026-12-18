package app.missingwidget.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.missingwidget.core.data.direct.DataMode
import app.missingwidget.core.data.direct.DataSourceInfo
import app.missingwidget.core.sync.AccountActions
import app.missingwidget.core.sync.location.LocationTracker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val actions: AccountActions,
    private val tracker: LocationTracker,
    source: DataSourceInfo,
) : ViewModel() {
    /**
     * 서버 모드만 위치를 기기 밖(근접 API 요청 본문)으로 보낸다. 배포판(중계)·직접 받기·예시 데이터는
     * 전국 목록을 받아 폰 안에서 근처를 고르므로 위치가 기기를 떠나지 않는다. 안내 문구를 이에 맞춘다.
     */
    val locationStaysOnDevice: Boolean = source.mode != DataMode.SERVER

    fun hasCoarse() = tracker.hasCoarse()
    fun hasBackground() = tracker.hasBackground()

    fun finishWithLocation(onDone: () -> Unit) {
        viewModelScope.launch {
            actions.finishOnboardingWithLocation()
            onDone()
        }
    }

    fun finishWithSavedPlaces(onDone: () -> Unit) {
        viewModelScope.launch {
            actions.finishOnboardingWithSavedPlaces()
            onDone()
        }
    }
}
