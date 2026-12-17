package app.missingwidget

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.util.Consumer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navDeepLink
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import app.missingwidget.core.data.settings.SettingsRepository
import app.missingwidget.core.ui.MissingTheme
import app.missingwidget.feature.cases.DetailScreen
import app.missingwidget.feature.cases.NearbyScreen
import app.missingwidget.feature.cases.SeenScreen
import app.missingwidget.feature.onboarding.LocationNoticeScreen
import app.missingwidget.feature.onboarding.WelcomeScreen
import app.missingwidget.feature.settings.SettingsScreen
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MissingTheme {
                AppRoot()
            }
        }
    }
}

/** 시작 화면을 고르기 위해 온보딩 여부만 본다. null이면 아직 읽는 중. */
@HiltViewModel
class RootViewModel @Inject constructor(settings: SettingsRepository) : ViewModel() {
    val onboarded: StateFlow<Boolean?> = settings.settings
        .map { it.onboarded }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

@Composable
private fun AppRoot(root: RootViewModel = hiltViewModel()) {
    val onboarded by root.onboarded.collectAsStateWithLifecycle()
    val done = onboarded ?: return
    // 시작 화면은 처음 한 번만 정한다. 이후 온보딩 완료·데이터 삭제는 화면 이동으로 처리한다
    // (시작 화면이 바뀌면 NavHost가 그래프를 새로 만들어 뒤로 가기 기록이 사라진다).
    val start = remember { if (done) NearbyRoute else WelcomeRoute }
    val nav = rememberNavController()
    NewIntentEffect(nav)
    AppNavHost(nav, start = start)
}

@Composable
private fun AppNavHost(nav: NavHostController, start: Any) {
    NavHost(navController = nav, startDestination = start) {
        composable<WelcomeRoute> {
            WelcomeScreen(onStart = { nav.navigate(LocationNoticeRoute) })
        }
        composable<LocationNoticeRoute> {
            LocationNoticeScreen(
                onBack = if (nav.previousBackStackEntry != null) ({ nav.popBackStack() }) else null,
                onDone = { nav.resetTo(NearbyRoute) },
                onChooseSavedPlaces = {
                    nav.resetTo(NearbyRoute)
                    nav.navigate(SettingsRoute)
                },
            )
        }
        composable<NearbyRoute>(deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.HOME })) {
            NearbyScreen(
                onOpenCase = { nav.navigate(CaseRoute(it)) },
                onOpenSettings = { nav.navigate(SettingsRoute) },
                onSeen = { nav.navigate(SeenRoute(it)) },
            )
        }
        composable<CaseRoute>(deepLinks = listOf(navDeepLink<CaseRoute>(basePath = DeepLinks.CASE))) {
            DetailScreen(
                onBack = { nav.popOrHome() },
                onSeen = { nav.navigate(SeenRoute(it)) },
            )
        }
        composable<SeenRoute>(deepLinks = listOf(navDeepLink<SeenRoute>(basePath = DeepLinks.SEEN))) {
            SeenScreen(onBack = { nav.popOrHome() })
        }
        composable<SettingsRoute>(deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.SETTINGS })) {
            SettingsScreen(
                onBack = { nav.popOrHome() },
                onNeedLocationConsent = { nav.navigate(LocationNoticeRoute) },
                onReset = { nav.resetTo(WelcomeRoute) },
            )
        }
    }
}

private fun NavHostController.resetTo(route: Any) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

/** 위젯에서 바로 들어와 뒤로 갈 곳이 없으면 목록으로 보낸다. */
private fun NavHostController.popOrHome() {
    if (!popBackStack()) resetTo(NearbyRoute)
}

/** 앱이 떠 있을 때 위젯에서 다시 연 주소도 따라간다. */
@Composable
private fun NewIntentEffect(nav: NavHostController) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    DisposableEffect(activity, nav) {
        val listener = Consumer<Intent> { nav.handleDeepLink(it) }
        activity.addOnNewIntentListener(listener)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }
}
