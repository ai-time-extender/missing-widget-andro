package app.missingwidget.core.model

internal object Fixtures {
    /** 망원동 부근 (가상의 예시 좌표) */
    val MANGWON = LatLng(37.5560, 126.9020)
    val SEOGYO = LatLng(37.5550, 126.9190)
    val GANGNAM = LatLng(37.5000, 127.0360)

    const val HOUR = 60 * 60 * 1000L
    const val NOW = 1_797_300_000_000L

    fun card(
        id: String,
        at: LatLng = MANGWON,
        grade: GeoGrade = GeoGrade.A,
        occurredOn: String = "2026-12-01",
        firstSeenAt: Long = NOW - 10 * HOUR,
        searchingNowUntil: Long? = null,
        sigungu: String? = "11440",
    ) = CaseCard(
        id = id,
        maskedName = "김○○",
        ageAtMissing = 8,
        sex = Sex.MALE,
        occurredOn = occurredOn,
        firstSeenAt = firstSeenAt,
        searchingNowUntil = searchingNowUntil,
        dressSummary = "노란 우비, 남색 바지, 분홍 운동화",
        heightCm = 125,
        geo = CaseGeo(at.lat, at.lng, grade, sigunguCode = sigungu, areaLabel = "망원동 부근"),
    )

    fun origin(point: LatLng = MANGWON, sigungu: String? = "11440") =
        Origin(key = LocationPolicy.CURRENT_KEY, label = "현재 위치", point = point, sigunguCode = sigungu)
}
