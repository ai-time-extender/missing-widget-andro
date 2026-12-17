package app.missingwidget.lockscreen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.missingwidget.core.model.CaseCard
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 잠금화면 카드 그림. 시안 "잠금화면 카드"(390×844 기준)를 화면 크기에 맞춰 늘린다.
 * 위 35%는 시계 자리로 비우고, 45%에 카드, 5%에 안내 한 줄, 아래 15%는 바로가기 자리로 비운다.
 */
class LockCardRenderer {

    fun render(
        card: CaseCard,
        photo: File?,
        widthPx: Int,
        heightPx: Int,
        checkedAt: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val u = widthPx / DESIGN_WIDTH
        canvas.drawColor(BACKGROUND)

        val cardTop = heightPx * 0.35f
        val cardHeight = heightPx * 0.45f
        val guideTop = cardTop + cardHeight
        val guideHeight = heightPx * 0.05f

        // 사진: 184×232 비율, 모서리 18
        val photoW = 184f * u
        val photoH = 232f * u
        val photoLeft = (widthPx - photoW) / 2f
        val photoRect = RectF(photoLeft, cardTop, photoLeft + photoW, cardTop + photoH)
        drawPhoto(canvas, photoRect, 18f * u, photo)

        var y = photoRect.bottom + 16f * u
        val textWidth = (widthPx - 64f * u).toInt().coerceAtLeast(1)
        y = drawCentered(canvas, card.headline, y, textWidth, widthPx, paint(20f * u, Color.WHITE, bold = true), maxLines = 1)
        // 옷차림이 없거나 "불상"이면 줄째 숨긴다.
        card.knownDress?.let { dress ->
            y += 6f * u
            y = drawCentered(canvas, dress, y, textWidth, widthPx, paint(15f * u, BODY), maxLines = 2)
        }
        y += 6f * u
        drawCentered(
            canvas,
            "${card.geo.areaLabel} · ${dateLabel(card.occurredOn)} 실종",
            y, textWidth, widthPx, paint(13f * u, MUTED), maxLines = 1,
        )

        val guide = "보셨다면 182 · 자료 출처: 경찰청 · ${GUIDE_TIME.format(Instant.ofEpochMilli(checkedAt).atZone(zone))} 기준"
        val guidePaint = paint(12f * u, MUTED)
        val guideLayout = layout(guide, guidePaint, textWidth, maxLines = 1)
        canvas.save()
        canvas.translate((widthPx - textWidth) / 2f, guideTop + (guideHeight - guideLayout.height) / 2f)
        guideLayout.draw(canvas)
        canvas.restore()
        return bitmap
    }

    private fun drawPhoto(canvas: Canvas, rect: RectF, radius: Float, file: File?) {
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        val source = file?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }
        if (source != null) {
            canvas.drawBitmap(source, centerCrop(source, rect), rect, Paint(Paint.FILTER_BITMAP_FLAG))
            source.recycle()
        } else {
            drawSilhouette(canvas, rect)
        }
        canvas.restore()
    }

    /** 시안의 회색 사람 윤곽(사진이 없을 때). */
    private fun drawSilhouette(canvas: Canvas, rect: RectF) {
        canvas.drawRect(rect, Paint().apply { color = PHOTO_BG })
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SILHOUETTE }
        val sx = rect.width() / 184f
        val sy = rect.height() / 232f
        canvas.drawCircle(rect.left + 92f * sx, rect.top + 90f * sy, 36f * sx, fill)
        val body = Path().apply {
            moveTo(rect.left + 20f * sx, rect.bottom)
            cubicTo(
                rect.left + 20f * sx, rect.top + 184f * sy,
                rect.left + 52f * sx, rect.top + 158f * sy,
                rect.left + 92f * sx, rect.top + 158f * sy,
            )
            cubicTo(
                rect.left + 132f * sx, rect.top + 158f * sy,
                rect.left + 164f * sx, rect.top + 184f * sy,
                rect.left + 164f * sx, rect.bottom,
            )
            close()
        }
        canvas.drawPath(body, fill)
    }

    private fun centerCrop(source: Bitmap, target: RectF): Rect {
        val targetRatio = target.width() / target.height()
        val sourceRatio = source.width.toFloat() / source.height
        return if (sourceRatio > targetRatio) {
            val w = (source.height * targetRatio).toInt()
            val left = (source.width - w) / 2
            Rect(left, 0, left + w, source.height)
        } else {
            val h = (source.width / targetRatio).toInt()
            // 얼굴이 위쪽에 있는 경우가 많아 위에서 1/4 지점을 기준으로 자른다.
            val top = ((source.height - h) / 4).coerceAtLeast(0)
            Rect(0, top, source.width, top + h)
        }
    }

    private fun drawCentered(
        canvas: Canvas,
        text: String,
        top: Float,
        textWidth: Int,
        widthPx: Int,
        paint: TextPaint,
        maxLines: Int,
    ): Float {
        val layout = layout(text, paint, textWidth, maxLines)
        canvas.save()
        canvas.translate((widthPx - textWidth) / 2f, top)
        layout.draw(canvas)
        canvas.restore()
        return top + layout.height
    }

    private fun layout(text: String, paint: TextPaint, width: Int, maxLines: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.25f)
            .setMaxLines(maxLines)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()

    private fun paint(sizePx: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sizePx
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun dateLabel(iso: String): String =
        runCatching { LocalDate.parse(iso).format(DATE) }.getOrDefault(iso)

    private companion object {
        const val DESIGN_WIDTH = 390f
        val BACKGROUND = Color.rgb(0x17, 0x19, 0x1C)
        val PHOTO_BG = Color.rgb(0x2E, 0x32, 0x38)
        val SILHOUETTE = Color.rgb(0x4D, 0x53, 0x5C)
        val BODY = Color.rgb(0xD5, 0xD8, 0xDD)
        val MUTED = Color.rgb(0xAE, 0xB3, 0xBB)
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일")
        val GUIDE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d HH:mm")
    }
}
