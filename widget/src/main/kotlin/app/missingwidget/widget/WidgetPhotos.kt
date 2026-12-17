package app.missingwidget.widget

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.PhotoFrame
import kotlin.math.roundToInt

/** 위젯에 넣을 사진 칸 한 장. [isPhoto]가 false면 성 한 글자나 실루엣을 그린 칸이다. */
class WidgetPhoto(val bitmap: Bitmap, val isPhoto: Boolean)

/**
 * 위젯의 사진 칸을 비트맵으로 미리 만든다.
 *
 * 앱 화면과 같은 세로 3:4 칸에 사진을 자르지 않고 통째로 넣고, 남는 곳은 바탕색으로 채운다.
 * 둥근 모서리도 비트맵에 그려 두어 위젯 칸 크기가 어떻든(Android 11 이하 포함) 사진이 잘리거나
 * 모서리가 어긋나지 않는다. 레이아웃은 이 비트맵을 비율 그대로(ContentScale.Fit) 놓기만 한다.
 */
internal object WidgetPhotos {
    private const val HEIGHT = 480
    private val WIDTH = (HEIGHT * PhotoFrame.ASPECT).roundToInt()
    private const val RADIUS = 28f

    private const val PHOTO_BG = 0xFF3A3936.toInt()
    private const val FIGURE = 0xFF5E5C57.toInt()
    private const val INITIAL = 0xFF8C8A84.toInt()

    /** 사진 전체를 칸 안에 넣는다. */
    fun photo(source: Bitmap): WidgetPhoto = WidgetPhoto(
        frame { canvas ->
            val placed = PhotoFrame.fit(source.width, source.height, WIDTH.toFloat(), HEIGHT.toFloat())
            canvas.drawBitmap(
                source,
                null,
                RectF(placed.left, placed.top, placed.right, placed.bottom),
                Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
            )
        },
        isPhoto = true,
    )

    /** 경찰청 자료에 사진이 없는 사람: 성 한 글자. */
    fun initial(card: CaseCard): WidgetPhoto = WidgetPhoto(
        frame { canvas ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INITIAL
                textSize = WIDTH * 0.42f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val baseline = HEIGHT / 2f - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(card.initial, WIDTH / 2f, baseline, paint)
        },
        isPhoto = false,
    )

    /** 사진은 있지만 아직 받지 못한 사람: 단순한 사람 윤곽. */
    fun silhouette(): WidgetPhoto = WidgetPhoto(
        frame { canvas ->
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FIGURE }
            val w = WIDTH.toFloat()
            val h = HEIGHT.toFloat()
            canvas.drawCircle(w * 0.5f, h * 0.38f, w * 0.2f, fill)
            val body = Path().apply {
                moveTo(w * 0.11f, h)
                cubicTo(w * 0.11f, h * 0.79f, w * 0.28f, h * 0.68f, w * 0.5f, h * 0.68f)
                cubicTo(w * 0.72f, h * 0.68f, w * 0.89f, h * 0.79f, w * 0.89f, h)
                close()
            }
            canvas.drawPath(body, fill)
        },
        isPhoto = false,
    )

    /** 바탕색을 깐 3:4 칸에 [draw]로 그린 뒤 모서리를 둥글게(부드럽게) 깎는다. */
    private inline fun frame(draw: (Canvas) -> Unit): Bitmap {
        val content = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        Canvas(content).apply {
            drawColor(PHOTO_BG)
            draw(this)
        }
        val rounded = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        Canvas(rounded).drawRoundRect(RectF(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat()), RADIUS, RADIUS, paint)
        content.recycle()
        return rounded
    }
}

/** 사진이 없을 때 크게 쓰는 성 한 글자. "홍길동" → "홍" */
internal val CaseCard.initial: String
    get() = name.trim().let { if (it.isEmpty() || it == "이름 미상") "?" else it.substring(0, it.offsetByCodePoints(0, 1)) }
