package app.missingwidget.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class Sex(val label: String) { MALE("남"), FEMALE("여"), UNKNOWN("") }

@Serializable
data class CaseGeo(
    override val lat: Double,
    override val lng: Double,
    override val grade: GeoGrade,
    override val uncertaintyMeters: Int = grade.defaultUncertaintyMeters,
    override val sigunguCode: String? = null,
    /** 카드에 보이는 동네 이름. 예: "망원동 부근". 거리 숫자는 보여주지 않는다. */
    val areaLabel: String,
) : GeoArea

/**
 * 위젯, 목록, 잠금화면에 쓰는 카드 데이터. 이름은 경찰청 자료의 성명을 그대로 쓴다.
 * 대상 구분(아동·지적장애인·치매 등)은 카드에 담지 않고 상세(CaseDetail)에만 둔다.
 */
@Serializable
data class CaseCard(
    val id: String,
    /** 경찰청 자료의 성명. 예: "홍길동". 자료에 없으면 "이름 미상". */
    val name: String,
    val ageAtMissing: Int,
    val ageNow: Int? = null,
    val sex: Sex = Sex.UNKNOWN,
    /** 발생일, ISO-8601 날짜 (예: 2026-12-14). API가 시각은 주지 않는다. */
    val occurredOn: String,
    /** 서버가 처음 수집한 시각(epoch ms). "지금 찾는 중" 판단의 기준. */
    val firstSeenAt: Long,
    /** 이 시각 전까지 "지금 찾는 중" 띠를 붙인다. 해당 없으면 null. */
    val searchingNowUntil: Long? = null,
    /** 카드용 착의 요약 (약 40자, 두 줄). */
    val dressSummary: String,
    val heightCm: Int? = null,
    val geo: CaseGeo,
    /** 추측할 수 없는 사진 토큰. 사진이 없으면 null. */
    val photoToken: String? = null,
) {
    /** 옷차림이 실제로 적혀 있을 때만 그 글. 없으면 null이고, 화면은 옷차림 줄을 숨긴다. */
    val knownDress: String?
        get() = DressText.known(dressSummary)

    fun isSearchingNow(now: Long): Boolean = searchingNowUntil != null && now < searchingNowUntil

    /** "홍길동 · 8세 · 남" */
    val headline: String
        get() = listOfNotNull(name, ageLabel, sex.label.ifBlank { null }).joinToString(" · ")

    /** 장기 실종이면 현재 나이를 함께 쓴다. 예: "8세" 또는 "8세(현재 18세)" */
    val ageLabel: String
        get() = if (ageNow != null && ageNow != ageAtMissing) "${ageAtMissing}세(현재 ${ageNow}세)" else "${ageAtMissing}세"
}

/** 상세 화면용 정보. GET /v1/cases/{id} */
@Serializable
data class CaseDetail(
    val card: CaseCard,
    val dressFull: String,
    /** 체격, 얼굴형, 머리 모양·색, 신체특징 글. 키와 몸무게는 따로 둔다. */
    val bodyFeatures: String? = null,
    /** 예: "서울 마포구 망원동 부근" */
    val areaFull: String,
    /** 경찰청 자료의 발생장소 전체(번지 포함). 예: "서울 마포구 망원동 123-4 앞" */
    val addressFull: String? = null,
    val weightKg: Int? = null,
    /** 경찰청 대상구분. 예: "아동(18세 미만)", "치매 환자". 모르면 null. */
    val targetLabel: String? = null,
)

enum class PhotoSize(val px: Int, val pathSegment: String) {
    SMALL(240, "s"),
    MEDIUM(480, "m"),
    LARGE(1080, "l"),
}
