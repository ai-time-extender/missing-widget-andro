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
 * 잠금화면 카드 그림. 사진을 되도록 크게 보여 준다.
 *
 * 보이는 화면 기준으로 위 24%는 시계·날짜 자리로 비우고, 아래 15%는 잠금 아이콘·바로가기 자리로 비운다.
 * 잠금화면이 배경을 1.1배쯤 확대해 보여 주므로 그 비율만큼 줄여 그린다.
 * 그 사이에 글(이름·옷차림·장소·182 안내) 높이를 먼저 재서 남는 높이를 모두 사진(세로 3:4)에 쓴다.
 * 잠금화면 시계는 시스템이 그려 앱이 옮길 수 없다. 픽셀처럼 가운데에 큰 시계를 두는 폰은 시계를 '작게'로
 * 바꾸면 사진이 가리지 않는다(설정 화면에서 안내한다).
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
        // 잠금화면은 배경을 가운데 기준으로 조금 확대해 보여 준다(AOSP config_wallpaperMaxScale 1.10).
        // 아래 자리는 모두 '보이는 화면' 기준이라, 그만큼 줄여 그려야 시계·잠금 아이콘과 겹치지 않는다.
        canvas.scale(1f / WALLPAPER_ZOOM, 1f / WALLPAPER_ZOOM, widthPx / 2f, heightPx / 2f)

        val top = heightPx * TOP
        val bottom = heightPx * BOTTOM
        val side = 24f * u
        val textWidth = (widthPx - 2 * side).toInt().coerceAtLeast(1)
        val gap = 6f * u

        // 글을 먼저 잰다. 옷차림이 없거나 "불상"이면 줄째 숨긴다.
        val blocks = buildList {
            add(layout(card.headline, paint(22f * u, Color.WHITE, bold = true), textWidth, maxLines = 1))
            card.knownDress?.let { add(layout(it, paint(15f * u, BODY), textWidth, maxLines = 2)) }
            add(layout("${card.geo.areaLabel} · ${dateLabel(card.occurredOn)} 실종", paint(13f * u, MUTED), textWidth, maxLines = 1))
            add(
                layout(
                    "보셨다면 182 · 자료 출처: 경찰청 · ${GUIDE_TIME.format(Instant.ofEpochMilli(checkedAt).atZone(zone))} 기준",
                    paint(12f * u, MUTED), textWidth, maxLines = 1,
                ),
            )
        }
        val textHeight = blocks.sumOf { it.height.toDouble() }.toFloat() + gap * (blocks.size - 1)

        // 사진: 앱·위젯과 같은 세로 3:4 칸. 남는 높이와 화면 너비 안에서 가장 크게. 사진은 자르지 않는다.
        val photoGap = 16f * u
        val photoH = minOf(bottom - top - textHeight - photoGap, (widthPx - 2 * side) / PhotoFrame.ASPECT).coerceAtLeast(0f)
        val photoW = photoH * PhotoFrame.ASPECT
        val photoLeft = (widthPx - photoW) / 2f
        val photoRect = RectF(photoLeft, top, photoLeft + photoW, top + photoH)
        drawPhoto(canvas, photoRect, 18f * u, photo)

        var y = photoRect.bottom + photoGap
        blocks.forEach { block ->
            canvas.save()
            canvas.translate(side, y)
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

        /** 위는 시계·날짜, 아래는 잠금 아이콘·바로가기 자리. */
        const val TOP = 0.24f
        const val BOTTOM = 0.85f

        /** 시스템이 배경을 쉬는 화면에서 확대해 보여 주는 비율. */
        const val WALLPAPER_ZOOM = 1.10f
        val BACKGROUND = Color.rgb(0x17, 0x19, 0x1C)
        val PHOTO_BG = Color.rgb(0x2E, 0x32, 0x38)
        val SILHOUETTE = Color.rgb(0x4D, 0x53, 0x5C)
        val BODY = Color.rgb(0xD5, 0xD8, 0xDD)
        val MUTED = Color.rgb(0xAE, 0xB3, 0xBB)
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일")
        val GUIDE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d HH:mm")
    }
}
