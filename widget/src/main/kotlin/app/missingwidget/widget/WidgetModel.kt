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
    /** 카드 ID → 사진. 위젯 비트맵 메모리 한도 때문에 표시 크기로 줄여 둔다. */
    val smallPhotos: Map<String, Bitmap>,
    val mediumPhotos: Map<String, Bitmap>,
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
        val origins = LocationPolicy.resolve(s, now).primary
        val state = syncState.get()
        val cards = if (origins.isEmpty()) {
            emptyList()
        } else {
            CasePriority.sort(cases.forOrigins(origins.map { it.key }), origins, now, LocalDate.now(clock))
        }
        val areaLabel = cards.firstOrNull()?.geo?.areaLabel ?: state.currentAreaLabel ?: origins.firstOrNull()?.label
        val display = WidgetDisplayPolicy.decide(
            hasOrigin = origins.isNotEmpty(),
            sortedCards = cards.take(MAX_CARDS),
            lastSuccessAt = state.lastSuccessAt,
            now = now,
            areaLabel = areaLabel,
        )
        val shown = (display as? WidgetDisplay.Cards)?.cards.orEmpty()
        return WidgetModel(
            display = display,
            now = now,
            smallPhotos = shown.take(3).loadPhotos(PhotoSize.SMALL, targetPx = 240),
            mediumPhotos = shown.loadPhotos(PhotoSize.MEDIUM, targetPx = 480),
        )
    }

    private fun List<CaseCard>.loadPhotos(size: PhotoSize, targetPx: Int): Map<String, Bitmap> =
        mapNotNull { card -> cases.photoFile(card.id, size)?.let { file -> decodeScaled(file, targetPx)?.let { card.id to it } } }
            .toMap()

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
