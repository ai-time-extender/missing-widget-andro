package app.missingwidget.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.CaseGeo
import app.missingwidget.core.model.GeoGrade
import app.missingwidget.core.model.Sex
import app.missingwidget.core.model.WallpaperState

/** 근접 응답의 카드 데이터. 서버 삭제 신호나 목록 이탈 시 지운다. */
@Entity(tableName = "cases")
data class CaseEntity(
    @PrimaryKey val id: String,
    /** 예전에 가린 이름을 담던 열 이름을 그대로 써서 DB를 다시 만들지 않는다. */
    @ColumnInfo(name = "maskedName") val name: String,
    val ageAtMissing: Int,
    val ageNow: Int?,
    val sex: String,
    val occurredOn: String,
    val firstSeenAt: Long,
    val searchingNowUntil: Long?,
    val dressSummary: String,
    val heightCm: Int?,
    val lat: Double,
    val lng: Double,
    val grade: String,
    val uncertaintyMeters: Int,
    val sigunguCode: String?,
    val areaLabel: String,
    val photoToken: String?,
)

/** 어느 기준점(현재 위치, 집, 직장)의 근접 목록에 들어 있는지. */
@Entity(
    tableName = "case_origins",
    primaryKeys = ["caseId", "origin"],
    foreignKeys = [
        ForeignKey(entity = CaseEntity::class, parentColumns = ["id"], childColumns = ["caseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("origin")],
)
data class CaseOriginRef(val caseId: String, val origin: String, val rank: Int)

/** 마지막 버전과 마지막 성공·실패 시각. 오래된 데이터 판단에 쓴다. 한 줄만 둔다. */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val id: Int = 0,
    val version: Long = 0,
    val lastSuccessAt: Long? = null,
    val lastNearbyAt: Long? = null,
    val currentAreaLabel: String? = null,
    /** 마지막으로 실패한 시각. lastSuccessAt보다 나중이면 "확인할 수 없음"으로 보인다. */
    val lastFailureAt: Long? = null,
    /** 마지막으로 받은 근처 목록이 원천 자료 일부만 확인한 것인지. */
    @ColumnInfo(defaultValue = "0") val partial: Boolean = false,
    /** 마지막으로 근처를 받은 기준(LocationPolicy.coverageKey). 지금 설정과 다르면 다시 받는다. */
    val coverageKey: String? = null,
)

/** 현재 잠금화면 카드의 건, 오늘 교체 횟수. 한 줄만 둔다. */
@Entity(tableName = "wallpaper_state")
data class WallpaperStateEntity(
    @PrimaryKey val id: Int = 0,
    val currentCaseId: String? = null,
    val changesToday: Int = 0,
    val dayKey: String = "",
    val lastChangedAt: Long? = null,
    /** 그린 카드 내용의 지문. 정정되면 다시 그린다. */
    val renderedSignature: String? = null,
)

fun CaseEntity.toCard() = CaseCard(
    id = id,
    name = name,
    ageAtMissing = ageAtMissing,
    ageNow = ageNow,
    sex = runCatching { Sex.valueOf(sex) }.getOrDefault(Sex.UNKNOWN),
    occurredOn = occurredOn,
    firstSeenAt = firstSeenAt,
    searchingNowUntil = searchingNowUntil,
    dressSummary = dressSummary,
    heightCm = heightCm,
    geo = CaseGeo(
        lat = lat,
        lng = lng,
        grade = runCatching { GeoGrade.valueOf(grade) }.getOrDefault(GeoGrade.F),
        uncertaintyMeters = uncertaintyMeters,
        sigunguCode = sigunguCode,
        areaLabel = areaLabel,
    ),
    photoToken = photoToken,
)

fun CaseCard.toEntity() = CaseEntity(
    id = id,
    name = name,
    ageAtMissing = ageAtMissing,
    ageNow = ageNow,
    sex = sex.name,
    occurredOn = occurredOn,
    firstSeenAt = firstSeenAt,
    searchingNowUntil = searchingNowUntil,
    dressSummary = dressSummary,
    heightCm = heightCm,
    lat = geo.lat,
    lng = geo.lng,
    grade = geo.grade.name,
    uncertaintyMeters = geo.uncertaintyMeters,
    sigunguCode = geo.sigunguCode,
    areaLabel = geo.areaLabel,
    photoToken = photoToken,
)

fun WallpaperStateEntity.toModel() = WallpaperState(currentCaseId, changesToday, dayKey, lastChangedAt, renderedSignature)

fun WallpaperState.toEntity() = WallpaperStateEntity(0, currentCaseId, changesToday, dayKey, lastChangedAt, renderedSignature)
