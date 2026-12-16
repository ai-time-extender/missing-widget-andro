package app.missingwidget.core.model

/**
 * 어느 기준점으로 근처를 볼지 정한다.
 * - 현재 위치 모드: 마지막 대략 위치가 6시간 안이면 그 위치. 오래됐거나 없으면 저장한 동네로 대신한다.
 * - 저장한 동네 모드: 저장한 동네(최대 2곳).
 * 위젯과 잠금화면은 primary 기준점만, 앱 목록은 모든 기준점을 탭으로 보여준다.
 */
object LocationPolicy {
    const val MOVE_THRESHOLD_METERS = 1_000.0
    const val LOCATION_MAX_AGE_MS = 6 * 60 * 60 * 1000L
    const val CURRENT_KEY = "current"

    data class Origins(
        /** 위젯·잠금화면 기준. 비어 있으면 "위치를 확인할 수 없음". */
        val primary: List<Origin>,
        /** 앱 목록 탭 순서대로 모든 기준점. */
        val all: List<Origin>,
    )

    fun movedEnough(previous: LatLng?, current: LatLng): Boolean =
        previous == null || GeoMath.distanceMeters(previous, current) >= MOVE_THRESHOLD_METERS

    fun isFresh(location: StoredLocation?, now: Long): Boolean =
        location != null && now - location.at <= LOCATION_MAX_AGE_MS

    fun resolve(settings: UserSettings, now: Long, currentAreaLabel: String = "현재 위치"): Origins {
        val saved = settings.savedPlaces
            .sortedBy { it.slot.ordinal }
            .map { Origin(key = it.slot.name, label = it.slot.label, point = it.point, sigunguCode = it.sigunguCode) }
        val current = settings.lastLocation
            ?.takeIf { settings.locationMode == LocationMode.CURRENT && isFresh(it, now) }
            ?.let { Origin(key = CURRENT_KEY, label = currentAreaLabel, point = it.point.coarse()) }

        return if (current != null) {
            Origins(primary = listOf(current), all = listOf(current) + saved)
        } else {
            Origins(primary = saved, all = saved)
        }
    }
}
