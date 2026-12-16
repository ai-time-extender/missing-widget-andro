package app.missingwidget.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class LocationMode { CURRENT, SAVED }

@Serializable
enum class PlaceSlot(val label: String) { HOME("집"), WORK("직장") }

@Serializable
data class SavedPlace(
    val slot: PlaceSlot,
    /** 동 이름. 예: "성산동" */
    val label: String,
    val point: LatLng,
    val sigunguCode: String? = null,
)

@Serializable
data class StoredLocation(val point: LatLng, val at: Long)

@Serializable
enum class RestoreMode { MATCH_HOME, PICKED_IMAGE }

/**
 * 기기 안에만 두는 설정. 암호화된 DataStore에 저장하고 백업에서 뺀다.
 * 위치는 마지막 대략 위치 하나만 덮어쓰고 이동 기록은 남기지 않는다.
 */
@Serializable
data class UserSettings(
    val installId: String = "",
    val ageConfirmed: Boolean = false,
    val consentedAt: Long? = null,
    val termsVersion: String? = null,
    val onboarded: Boolean = false,
    val locationMode: LocationMode = LocationMode.CURRENT,
    val lastLocation: StoredLocation? = null,
    /** 마지막으로 근접 API에 보낸 현재 위치. 1km 이동 판단에 쓴다. */
    val lastNearbyPoint: LatLng? = null,
    val savedPlaces: List<SavedPlace> = emptyList(),
    val radiusKm: Int = DEFAULT_RADIUS_KM,
    val lockscreenEnabled: Boolean = false,
    val restoreMode: RestoreMode = RestoreMode.MATCH_HOME,
) {
    companion object {
        const val DEFAULT_RADIUS_KM = 5
        val RADIUS_OPTIONS_KM = listOf(2, 5, 10)
        const val MAX_SAVED_PLACES = 2
        const val TERMS_VERSION = "2026-12"
    }
}
