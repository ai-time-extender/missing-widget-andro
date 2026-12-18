package app.missingwidget.lockscreen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.PhotoFrame
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 잠금화면 카드 그림.
 *
 * 잠금화면 시계는 기기마다 자리가 다르다. 픽셀은 알림이 없으면 화면 가운데(위에서 약 30~66%)에 큰 시계를,
 * 삼성 등은 위쪽에 시계를 둔다. 어느 쪽이든 사진을 가리지 않도록 카드를 시계 아래 띠(67.5~85%)에
 * 가로로 놓는다: 왼쪽에 사진(세로 3:4), 오른쪽에 이름·옷차림·장소·182 안내. 그 아래는 잠금 아이콘·바로가기 자리로 비운다.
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

        val bandTop = heightPx * BAND_TOP
        val bandHeight = heightPx * (BAND_BOTTOM - BAND_TOP)
        val side = 24f * u

        // 사진: 앱·위젯과 같은 세로 3:4 칸. 사진은 자르지 않는다.
        val photoH = minOf(bandHeight, MAX_PHOTO_HEIGHT * u)
        val photoW = photoH * PhotoFrame.ASPECT
        val photoRect = RectF(side, bandTop, side + photoW, bandTop + photoH)
        drawPhoto(canvas, photoRect, 14f * u, photo)

        // 글: 사진 오른쪽에 왼쪽 맞춤으로 쌓고, 사진 높이 안에서 세로 가운데에 둔다.
        val textLeft = photoRect.right + 16f * u
        val textWidth = (widthPx - side - textLeft).toInt().coerceAtLeast(1)
        val gap = 6f * u
        val blocks = buildList {
            add(layout(card.headline, paint(19f * u, Color.WHITE, bold = true), textWidth, maxLines = 2))
            // 옷차림이 없거나 "불상"이면 줄째 숨긴다.
            card.knownDress?.let { add(layout(it, paint(14f * u, BODY), textWidth, maxLines = 2)) }
            add(layout("${card.geo.areaLabel} · ${dateLabel(card.occurredOn)} 실종", paint(12.5f * u, MUTED), textWidth, maxLines = 2))
            add(layout("보셨다면 182", paint(14f * u, Color.WHITE, bold = true), textWidth, maxLines = 1))
            add(
                layout(
                    "자료 출처: 경찰청 · ${GUIDE_TIME.format(Instant.ofEpochMilli(checkedAt).atZone(zone))} 기준",
                    paint(11f * u, MUTED), textWidth, maxLines = 2,
                ),
            )
        }
        val textHeight = blocks.sumOf { it.height.toDouble() }.toFloat() + gap * (blocks.size - 1)
        var y = bandTop + maxOf(0f, (photoH - textHeight) / 2f)
        blocks.forEach { block ->
            canvas.save()
            canvas.translate(textLeft, y)
            block.draw(canvas)
            canvas.restore()
            y += block.height + gap
        }
        return bitmap
    }

    private fun drawPhoto(canvas: Canvas, rect: RectF, radius: Float, file: File?) {
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        val source = file?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }
        if (source != null) {
            // 사진은 자르지 않는다. 칸과 비율이 다르면 통째로 넣고 남는 곳은 바탕색으로 둔다.
            canvas.drawRect(rect, Paint().apply { color = PHOTO_BG })
            val placed = PhotoFrame.fit(source.width, source.height, rect.width(), rect.height())
            val target = RectF(rect.left + placed.left, rect.top + placed.top, rect.left + placed.right, rect.top + placed.bottom)
            canvas.drawBitmap(source, null, target, Paint(Paint.FILTER_BITMAP_FLAG))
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

    private fun layout(text: String, paint: TextPaint, width: Int, maxLines: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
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

        /** 카드 띠: 픽셀의 큰 시계(아래 끝 약 66%) 밑에서 시작해, 잠금 아이콘(약 88%) 위에서 끝난다. */
        const val BAND_TOP = 0.675f
        const val BAND_BOTTOM = 0.85f

        /** 키가 큰 화면에서도 사진이 너무 커져 글 자리를 잡아먹지 않게. */
        const val MAX_PHOTO_HEIGHT = 176f
        val BACKGROUND = Color.rgb(0x17, 0x19, 0x1C)
        val PHOTO_BG = Color.rgb(0x2E, 0x32, 0x38)
        val SILHOUETTE = Color.rgb(0x4D, 0x53, 0x5C)
        val BODY = Color.rgb(0xD5, 0xD8, 0xDD)
        val MUTED = Color.rgb(0xAE, 0xB3, 0xBB)
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일")
        val GUIDE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d HH:mm")
    }
}
