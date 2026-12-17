package app.missingwidget.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class PhotoFrameTest {
    private fun assertPlacement(expected: PhotoFrame.Placement, actual: PhotoFrame.Placement) {
        assertEquals(expected.left, actual.left, 0.01f)
        assertEquals(expected.top, actual.top, 0.01f)
        assertEquals(expected.right, actual.right, 0.01f)
        assertEquals(expected.bottom, actual.bottom, 0.01f)
    }

    @Test
    fun idPhotoFillsTheFrame() {
        assertPlacement(PhotoFrame.Placement(0f, 0f, 300f, 400f), PhotoFrame.fit(120, 160, 300f, 400f))
    }

    @Test
    fun landscapePhotoIsShownWholeWithSpaceAboveAndBelow() {
        // 4:3 사진은 칸 너비에 맞추고, 위아래에 같은 만큼 바탕이 남는다.
        val placed = PhotoFrame.fit(640, 480, 300f, 400f)
        assertPlacement(PhotoFrame.Placement(0f, 87.5f, 300f, 312.5f), placed)
        assertEquals(640f / 480f, placed.width / placed.height, 0.001f)
    }

    @Test
    fun tallPhotoIsShownWholeWithSpaceOnBothSides() {
        // 9:16 휴대폰 사진은 칸 높이에 맞추고, 양옆에 바탕이 남는다.
        val placed = PhotoFrame.fit(900, 1600, 300f, 400f)
        assertPlacement(PhotoFrame.Placement(37.5f, 0f, 262.5f, 400f), placed)
    }

    @Test
    fun smallPhotoIsEnlargedWithoutCropping() {
        val placed = PhotoFrame.fit(30, 40, 360f, 480f)
        assertPlacement(PhotoFrame.Placement(0f, 0f, 360f, 480f), placed)
    }

    @Test
    fun frameIsPortraitThreeByFour() {
        assertEquals(0.75f, PhotoFrame.ASPECT)
    }
}
