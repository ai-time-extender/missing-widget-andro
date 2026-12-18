package app.missingwidget.core.model

import app.missingwidget.core.model.Fixtures.HOUR
import app.missingwidget.core.model.Fixtures.NOW
import kotlin.test.Test
import kotlin.test.assertEquals

class WallpaperPolicyTest {
    private val today = "2026-12-15"
    private val synced = NOW - HOUR

    private fun decide(state: WallpaperState, top: String?, active: Set<String>, enabled: Boolean = true, lastSuccess: Long? = synced) =
        WallpaperPolicy.decide(state, enabled, top, active, lastSuccess, NOW, today)

    @Test
    fun firstCardIsShown() {
        assertEquals(WallpaperAction.Show("a"), decide(WallpaperState(), "a", setOf("a")))
    }

    @Test
    fun sameTopKeeps() {
        assertEquals(WallpaperAction.Keep, decide(WallpaperState(currentCaseId = "a"), "a", setOf("a")))
    }

    @Test
    fun respectsMinimumIntervalAndDailyCap() {
        val recent = WallpaperState(currentCaseId = "a", changesToday = 1, dayKey = today, lastChangedAt = NOW - 10 * 60_000)
        assertEquals(WallpaperAction.Keep, decide(recent, "b", setOf("a", "b")))

        val capped = WallpaperState(currentCaseId = "a", changesToday = 6, dayKey = today, lastChangedAt = NOW - 2 * HOUR)
        assertEquals(WallpaperAction.Keep, decide(capped, "b", setOf("a", "b")))

        val yesterday = capped.copy(dayKey = "2026-12-14")
        assertEquals(WallpaperAction.Show("b"), decide(yesterday, "b", setOf("a", "b")))
    }

    @Test
    fun removedCaseIsReplacedImmediatelyEvenWhenCapped() {
        val capped = WallpaperState(currentCaseId = "gone", changesToday = 6, dayKey = today, lastChangedAt = NOW - 60_000)
        assertEquals(WallpaperAction.Show("b"), decide(capped, "b", setOf("b")))
        assertEquals(WallpaperAction.Restore, decide(capped, null, emptySet()))
    }

    @Test
    fun restoresWhenDisabledStaleOrEmpty() {
        val showing = WallpaperState(currentCaseId = "a")
        assertEquals(WallpaperAction.Restore, decide(showing, "a", setOf("a"), enabled = false))
        assertEquals(WallpaperAction.Restore, decide(showing, "a", setOf("a"), lastSuccess = NOW - 25 * HOUR))
        assertEquals(WallpaperAction.Restore, decide(showing.copy(currentCaseId = "a"), null, setOf("a")))
        assertEquals(WallpaperAction.Keep, decide(WallpaperState(), null, emptySet(), enabled = false))
    }

    @Test
    fun afterShowCountsPerDay() {
        val s1 = WallpaperPolicy.afterShow(WallpaperState(changesToday = 5, dayKey = "2026-12-14"), "a", NOW, today)
        assertEquals(WallpaperState("a", 1, today, NOW), s1)
        val s2 = WallpaperPolicy.afterShow(s1, "b", NOW + HOUR, today)
        assertEquals(2, s2.changesToday)
        assertEquals(null, WallpaperPolicy.afterRestore(s2).currentCaseId)
    }

    @Test
    fun correctedContentRedrawsEvenWhenCapped() {
        // 외부 검토 2: 같은 사람이라도 사진·내용이 바뀌면 예전 사진이 남지 않게 바로 다시 그린다.
        val capped = WallpaperState(currentCaseId = "a", changesToday = 6, dayKey = today, lastChangedAt = NOW - 60_000, renderedSignature = "old")
        assertEquals(
            WallpaperAction.Show("a"),
            WallpaperPolicy.decide(capped, true, "a", setOf("a"), synced, NOW, today, topSignature = "new"),
        )
        assertEquals(
            WallpaperAction.Keep,
            WallpaperPolicy.decide(capped, true, "a", setOf("a"), synced, NOW, today, topSignature = "old"),
        )
    }

    @Test
    fun redrawingSameCaseDoesNotCountAsChange() {
        val state = WallpaperState(currentCaseId = "a", changesToday = 3, dayKey = today, lastChangedAt = NOW - HOUR, renderedSignature = "old")
        val after = WallpaperPolicy.afterShow(state, "a", NOW, today, signature = "new")
        assertEquals(3, after.changesToday)
        assertEquals(NOW - HOUR, after.lastChangedAt)
        assertEquals("new", after.renderedSignature)
        assertEquals(null, WallpaperPolicy.afterRestore(after).renderedSignature)
    }
}
