package app.missingwidget.core.model

import kotlinx.serialization.Serializable

/**
 * POST /v1/nearby 요청 본문. 좌표는 URL이 아니라 본문에 담아 접속 기록에 남지 않게 한다.
 * 기기는 좌표를 소수점 둘째 자리로 잘라 보낸다.
 */
@Serializable
data class NearbyRequest(
    val lat: Double,
    val lng: Double,
    val radiusKm: Int,
    val installId: String,
    val purpose: String = PURPOSE_NEARBY,
) {
    companion object {
        const val PURPOSE_NEARBY = "nearby"
    }
}

@Serializable
data class NearbyResponse(
    val version: Long,
    val generatedAt: Long,
    val cases: List<CaseCard>,
    /**
     * 원천 자료를 일부만 확인했다(실종경보 받기 실패, 목록 일부 누락, 위치를 못 찾은 신고 등).
     * 이때 "근처에 없어요"라고 단정하지 않는다. 서버 응답에 없으면 false.
     */
    val partial: Boolean = false,
)

/** 변경 피드의 추가 건. 위치는 대략 좌표만 담는다. */
@Serializable
data class ChangeEntry(
    val id: String,
    override val lat: Double,
    override val lng: Double,
    override val grade: GeoGrade,
    override val uncertaintyMeters: Int = grade.defaultUncertaintyMeters,
    override val sigunguCode: String? = null,
) : GeoArea

/** GET /v1/changes?since={버전} */
@Serializable
data class ChangesResponse(
    val version: Long,
    val added: List<ChangeEntry> = emptyList(),
    val removed: List<String> = emptyList(),
    /** 기기 버전이 보관 기간(7일)보다 오래되면 true. 근접 목록을 새로 받아야 한다. */
    val fullResync: Boolean = false,
)

/** GET /v1/config */
@Serializable
data class RemoteConfig(
    val periodicSyncMinutes: Int = 15,
    val defaultRadiusKm: Int = 5,
    /** 전체 숨김 스위치. 켜지면 모든 카드와 사진을 내리고 잠금화면을 복원한다. */
    val hideAll: Boolean = false,
)

/** POST /v1/consents */
@Serializable
data class ConsentRecord(
    val installId: String,
    val kind: ConsentKind,
    val termsVersion: String,
    val granted: Boolean,
    val at: Long,
)

@Serializable
enum class ConsentKind { LOCATION_TERMS, PERSONAL_LOCATION }
