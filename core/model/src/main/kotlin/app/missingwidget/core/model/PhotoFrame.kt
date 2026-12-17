package app.missingwidget.core.model

/**
 * 사람 사진 칸의 규칙. 앱 화면, 위젯, 잠금화면이 모두 따른다.
 *
 * 경찰청 사진은 대부분 세로 3:4 증명사진이라 칸도 세로 3:4로 둔다.
 * 사진은 절대 자르지 않는다. 칸과 비율이 다른 사진은 통째로 칸 안에 넣고, 남는 곳은 바탕색으로 둔다.
 */
object PhotoFrame {
    /** 사진 칸의 가로 ÷ 세로. */
    const val ASPECT = 3f / 4f

    /** 칸 안에서 사진이 차지하는 자리. 칸의 왼쪽 위가 (0, 0)이다. */
    data class Placement(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    /** 사진 전체가 보이도록 비율을 지킨 채 줄이거나 키워 칸 가운데에 놓는다. */
    fun fit(photoWidth: Int, photoHeight: Int, boxWidth: Float, boxHeight: Float): Placement {
        require(photoWidth > 0 && photoHeight > 0) { "사진 크기가 0이에요" }
        val scale = minOf(boxWidth / photoWidth, boxHeight / photoHeight)
        val width = photoWidth * scale
        val height = photoHeight * scale
        val left = (boxWidth - width) / 2f
        val top = (boxHeight - height) / 2f
        return Placement(left, top, left + width, top + height)
    }
}
