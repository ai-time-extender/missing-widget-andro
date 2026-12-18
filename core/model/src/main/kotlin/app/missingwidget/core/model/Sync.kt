package app.missingwidget.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class SyncReason {
    APP_OPEN,
    FCM,
    LOCATION_MOVED,
    PERIODIC,
    SEARCHING_EXPIRED,
    SETTINGS_CHANGED,
    WIDGET_UPDATE,
    BOOT,
    MANUAL,

    /** 네트워크 없이 기기 안 정보로만 다시 그린다(24시간 사진 가림, 부팅·앱 시작 직후 점검). */
    EXPIRY_CHECK,
}

/**
 * FCM 데이터 메시지. 위치와 무관하게 모든 기기에 같은 내용이 간다.
 * 키: v(버전), add(추가 건 JSON 배열), del(쉼표로 구분한 삭제 ID), resync("1"), hide("1").
 * 4KB를 넘을 만큼 바뀌면 서버는 버전만 보내고 기기가 변경 API로 받아 간다.
 */
@Serializable
data class ChangeSignal(
    val version: Long? = null,
    val added: List<ChangeEntry> = emptyList(),
    val removed: List<String> = emptyList(),
    val resync: Boolean = false,
    val hideAll: Boolean = false,
) {
    /** 버전만 있고 내용이 없으면 변경 API로 받아 와야 한다. */
    val versionOnly: Boolean
        get() = version != null && added.isEmpty() && removed.isEmpty() && !resync && !hideAll

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun fromData(data: Map<String, String>): ChangeSignal = ChangeSignal(
            version = data["v"]?.toLongOrNull(),
            added = data["add"]?.let { raw ->
                runCatching { json.decodeFromString<List<ChangeEntry>>(raw) }.getOrDefault(emptyList())
            }.orEmpty(),
            removed = data["del"].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
            resync = data["resync"] == "1",
            hideAll = data["hide"] == "1",
        )
    }
}

data class SyncPlan(
    /** 모든 카드·사진을 지우고 잠금화면을 복원한다(전체 숨김 스위치). */
    val clearEverything: Boolean = false,
    /** 서버를 다시 부르지 않고 바로 지울 건. */
    val removeIds: List<String> = emptyList(),
    val fetchChanges: Boolean = false,
    val fetchNearby: Boolean = false,
)

/**
 * 동기화 엔진이 네트워크를 언제 쓸지 정한다(설계서 "동기화 엔진", "갱신 트리거").
 * 변경 신호 대부분은 내 위치와 겹치지 않으므로 기기 안 거리 계산만 하고 끝난다.
 */
object SyncPlanner {
    fun plan(
        reason: SyncReason,
        signal: ChangeSignal?,
        origins: List<Origin>,
        radiusMeters: Int,
        movedSinceLastNearby: Boolean,
        hasEverFetched: Boolean,
        /** 마지막으로 근처를 받은 기준(저장한 동네 위치·반경)이 지금 설정과 다르다. */
        originsChanged: Boolean = false,
    ): SyncPlan {
        if (signal?.hideAll == true) return SyncPlan(clearEverything = true)
        val removeIds = signal?.removed.orEmpty()
        if (origins.isEmpty()) return SyncPlan(removeIds = removeIds)

        val relevantAdd = signal != null && ChangeRelevance.anyNear(signal.added, origins, radiusMeters)
        return when (reason) {
            SyncReason.APP_OPEN,
            SyncReason.LOCATION_MOVED,
            SyncReason.SETTINGS_CHANGED,
            SyncReason.MANUAL,
            SyncReason.BOOT,
            -> SyncPlan(removeIds = removeIds, fetchNearby = true)

            SyncReason.FCM -> SyncPlan(
                removeIds = removeIds,
                fetchChanges = signal?.versionOnly == true,
                fetchNearby = !hasEverFetched || originsChanged || signal?.resync == true || relevantAdd,
            )

            SyncReason.PERIODIC,
            SyncReason.WIDGET_UPDATE,
            -> if (!hasEverFetched || movedSinceLastNearby || originsChanged) {
                SyncPlan(removeIds = removeIds, fetchNearby = true)
            } else {
                SyncPlan(removeIds = removeIds, fetchChanges = true)
            }

            SyncReason.SEARCHING_EXPIRED,
            SyncReason.EXPIRY_CHECK,
            -> SyncPlan(removeIds = removeIds)
        }
    }

    /** 변경 API 응답을 받은 뒤 근접 API를 부를지. */
    fun afterChanges(response: ChangesResponse, origins: List<Origin>, radiusMeters: Int): SyncPlan = SyncPlan(
        removeIds = response.removed,
        fetchNearby = response.fullResync || ChangeRelevance.anyNear(response.added, origins, radiusMeters),
    )
}

object ChangeRelevance {
    fun anyNear(added: List<GeoArea>, origins: List<Origin>, radiusMeters: Int): Boolean =
        added.any { area -> origins.any { Proximity.isNear(it, area, radiusMeters) } }
}
