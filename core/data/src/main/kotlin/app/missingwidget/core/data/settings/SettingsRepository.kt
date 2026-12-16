package app.missingwidget.core.data.settings

import androidx.datastore.core.DataStore
import app.missingwidget.core.model.LatLng
import app.missingwidget.core.model.StoredLocation
import app.missingwidget.core.model.UserSettings
import app.missingwidget.core.model.coarse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    private val store: DataStore<UserSettings>,
) {
    val settings: Flow<UserSettings> = store.data

    suspend fun current(): UserSettings = store.data.first()

    suspend fun update(transform: (UserSettings) -> UserSettings): UserSettings = store.updateData(transform)

    /** 설치 ID는 앱이 만든 무작위 값이다. 계정이나 광고 ID와 연결하지 않는다. */
    suspend fun installId(): String {
        val existing = current().installId
        if (existing.isNotEmpty()) return existing
        return update { if (it.installId.isEmpty()) it.copy(installId = UUID.randomUUID().toString()) else it }.installId
    }

    /** 마지막 대략 위치 하나만 덮어쓴다. 이동 기록은 남기지 않는다. */
    suspend fun saveLocation(point: LatLng, at: Long) {
        update { it.copy(lastLocation = StoredLocation(point.coarse(), at)) }
    }

    suspend fun markNearbySent(point: LatLng) {
        update { it.copy(lastNearbyPoint = point.coarse()) }
    }

    /** 동의 철회·모든 데이터 삭제. 새 설치처럼 돌아간다. */
    suspend fun reset() {
        update { UserSettings(installId = UUID.randomUUID().toString()) }
    }
}
