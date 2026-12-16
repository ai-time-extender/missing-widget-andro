package app.missingwidget

import kotlinx.serialization.Serializable

@Serializable data object WelcomeRoute
@Serializable data object LocationNoticeRoute
@Serializable data object NearbyRoute
@Serializable data class CaseRoute(val id: String)
@Serializable data class SeenRoute(val id: String)
@Serializable data object SettingsRoute

/** 위젯이 여는 주소. 예: missingwidget://case/abc123 */
object DeepLinks {
    const val SCHEME = "missingwidget://"
    const val HOME = "${SCHEME}home"
    const val SETTINGS = "${SCHEME}settings"
    const val CASE = "${SCHEME}case"
    const val SEEN = "${SCHEME}seen"
}
