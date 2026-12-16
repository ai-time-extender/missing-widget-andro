package app.missingwidget.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.missingwidget.core.sync.AccountActions
import app.missingwidget.core.sync.location.LocationTracker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val actions: AccountActions,
    private val tracker: LocationTracker,
) : ViewModel() {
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
