package app.missingwidget.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.missingwidget.core.data.repo.CaseRepository
import app.missingwidget.core.data.repo.SyncStateRepository
import app.missingwidget.core.data.settings.SettingsRepository
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.CasePriority
import app.missingwidget.core.model.LocationPolicy
import app.missingwidget.core.model.PhotoSize
import app.missingwidget.core.model.Proximity
import app.missingwidget.core.model.WidgetDisplay
import app.missingwidget.core.model.WidgetDisplayPolicy
import java.io.File
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** 위젯 한 번 그리기에 필요한 것. 기기 DB와 파일만 읽고 네트워크는 쓰지 않는다. */
data class WidgetModel(
    val display: WidgetDisplay,
    val now: Long,
    /**
     * 카드 ID → 사진 칸(세로 3:4, 사진은 자르지 않음). 사진이 없거나 아직 받지 못한 사람은
     * 성 한 글자나 실루엣을 그린 칸이 들어 있다. 위젯 비트맵 메모리 한도 때문에 표시 크기로 줄여 둔다.
     */
    val photos: Map<String, WidgetPhoto>,
)

class WidgetModelLoader @Inject constructor(
    private val cases: CaseRepository,
    private val settings: SettingsRepository,
    private val syncState: SyncStateRepository,
    private val clock: Clock,
) {
    suspend fun load(): WidgetModel {
        val now = clock.millis()
        val s = settings.current()
        val resolved = LocationPolicy.resolve(s, now)
        val origins = resolved.primary
        val state = syncState.get()
        // 동네·반경을 바꾸거나 멀리 이동한 직후에도 예전 지역 카드가 보이지 않게, 지금 기준점 반경 안의 카드만 쓴다.
        val cards = if (origins.isEmpty()) {
            emptyList()
        } else {
            val near = Proximity.nearAny(cases.forOrigins(origins.map { it.key }), origins, s.radiusKm * 1000)
            CasePriority.sort(near, origins, now, LocalDate.now(clock))
        }
        val areaLabel = cards.firstOrNull()?.geo?.areaLabel ?: state.currentAreaLabel ?: origins.firstOrNull()?.label
        val display = WidgetDisplayPolicy.decide(
            hasOrigin = origins.isNotEmpty(),
            sortedCards = cards.take(MAX_CARDS),
            lastSuccessAt = state.lastSuccessAt,
            now = now,
            areaLabel = areaLabel,
            lastFailureAt = state.lastFailureAt,
            coversSettings = state.coverageKey == LocationPolicy.coverageKey(resolved.all, s.radiusKm),
            partial = state.partial,
        )
        val shown = (display as? WidgetDisplay.Cards)?.cards.orEmpty()
        return WidgetModel(
            display = display,
            now = now,
            photos = shown.mapIndexed { rank, card -> card.id to framedPhoto(card, rank) }.toMap(),
        )
    }

    /** 중간 크기 사진을 먼저 쓰고, 없으면(앞의 3명만) 작은 사진. 둘 다 없으면 글자나 실루엣. */
    private fun framedPhoto(card: CaseCard, rank: Int): WidgetPhoto {
        val source = load(card, PhotoSize.MEDIUM, targetPx = 480)
            ?: if (rank < 3) load(card, PhotoSize.SMALL, targetPx = 240) else null
        return when {
            source != null -> WidgetPhotos.photo(source).also { source.recycle() }
            card.photoToken == null -> WidgetPhotos.initial(card)
            else -> WidgetPhotos.silhouette()
        }
    }

    private fun load(card: CaseCard, size: PhotoSize, targetPx: Int): Bitmap? =
        cases.photoFile(card.id, size)?.let { decodeScaled(it, targetPx) }

    private fun decodeScaled(file: File, targetPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= targetPx) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        /** 4x2의 "다음"으로 넘겨 볼 최대 건수. 서버도 최대 10건을 준다. */
        const val MAX_CARDS = 10
    }
}
