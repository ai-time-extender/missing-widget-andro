package app.missingwidget.core.data.api

import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.CaseDetail
import app.missingwidget.core.model.CaseGeo
import app.missingwidget.core.model.ChangesResponse
import app.missingwidget.core.model.ConsentRecord
import app.missingwidget.core.model.GeoGrade
import app.missingwidget.core.model.LatLng
import app.missingwidget.core.model.NearbyRequest
import app.missingwidget.core.model.NearbyResponse
import app.missingwidget.core.model.Origin
import app.missingwidget.core.model.PhotoSize
import app.missingwidget.core.model.Proximity
import app.missingwidget.core.model.RemoteConfig
import app.missingwidget.core.model.Sex
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

/**
 * 서버가 아직 없을 때 화면과 위젯을 확인하기 위한 예시 API.
 * 모든 인물은 가상이며, 화면에는 "예시 데이터" 띠가 함께 보인다. 사진은 주지 않는다.
 */
class DemoMissingApi(private val clock: Clock) : MissingApi {
    override val isDemo: Boolean = true

    private val zone = ZoneId.of("Asia/Seoul")

    private fun cases(): List<CaseDetail> {
        val now = clock.millis()
        val today = LocalDate.now(clock.withZone(zone))
        fun daysAgo(d: Long) = today.minusDays(d).toString()
        val hour = 60 * 60 * 1000L
        return listOf(
            CaseDetail(
                card = CaseCard(
                    id = "demo-1", name = "김하늘", ageAtMissing = 8, sex = Sex.MALE,
                    occurredOn = daysAgo(1), firstSeenAt = now - 80 * 60 * 1000L, searchingNowUntil = now + 100 * 60 * 1000L,
                    dressSummary = "노란 우비, 남색 바지, 분홍 운동화", heightCm = 125,
                    geo = CaseGeo(37.5560, 126.9020, GeoGrade.B, sigunguCode = "11440", areaLabel = "망원동 부근"),
                ),
                dressFull = "노란색 우비, 남색 트레이닝 바지, 분홍색 운동화, 파란 공룡 그림 책가방",
                bodyFeatures = "마른 체격, 둥근 얼굴, 짧은 커트 머리",
                areaFull = "서울 마포구 망원동 부근",
                addressFull = "서울 마포구 망원동 망원시장 앞",
                weightKg = 24,
                targetLabel = "아동(18세 미만)",
            ),
            CaseDetail(
                card = CaseCard(
                    id = "demo-2", name = "이순자", ageAtMissing = 79, sex = Sex.FEMALE,
                    occurredOn = daysAgo(3), firstSeenAt = now - 50 * hour,
                    dressSummary = "회색 패딩, 검은 바지, 갈색 지팡이", heightCm = 152,
                    geo = CaseGeo(37.5550, 126.9190, GeoGrade.C, sigunguCode = "11440", areaLabel = "서교동 부근"),
                ),
                dressFull = "회색 롱패딩, 검은색 바지, 갈색 지팡이, 회색 털모자",
                bodyFeatures = "보통 체격, 흰 단발머리",
                areaFull = "서울 마포구 서교동 부근",
                addressFull = "서울 마포구 서교동 주민센터 부근",
                weightKg = 45,
                targetLabel = "치매 환자",
            ),
            CaseDetail(
                card = CaseCard(
                    id = "demo-3", name = "박민수", ageAtMissing = 34, sex = Sex.MALE,
                    occurredOn = daysAgo(6), firstSeenAt = now - 140 * hour,
                    dressSummary = "남색 후드티, 청바지, 흰 운동화", heightCm = 176,
                    geo = CaseGeo(37.5490, 126.9120, GeoGrade.B, sigunguCode = "11440", areaLabel = "합정동 부근"),
                ),
                dressFull = "남색 후드티, 연청 청바지, 흰색 운동화, 검은 백팩",
                bodyFeatures = "마른 체격, 안경 착용",
                areaFull = "서울 마포구 합정동 부근",
                addressFull = "서울 마포구 합정동 합정역 7번 출구",
                weightKg = 64,
                targetLabel = "가출인",
            ),
        )
    }

    override suspend fun nearby(request: NearbyRequest): NearbyResponse {
        val origin = Origin("demo", "demo", LatLng(request.lat, request.lng))
        val near = cases().map { it.card }.filter { Proximity.isNear(origin, it.geo, request.radiusKm * 1000) }
        return NearbyResponse(version = 1, generatedAt = clock.millis(), cases = near)
    }

    override suspend fun changes(since: Long): ChangesResponse = ChangesResponse(version = maxOf(since, 1))

    override suspend fun caseDetail(id: String): CaseDetail =
        cases().firstOrNull { it.card.id == id } ?: throw ApiException(404, "없는 건")

    override suspend fun photo(token: String, size: PhotoSize): ByteArray = throw ApiException(404, "예시 데이터에는 사진이 없습니다")

    override suspend fun config(): RemoteConfig = RemoteConfig()

    override suspend fun recordConsent(record: ConsentRecord) = Unit
}
