package app.missingwidget.core.model

import app.missingwidget.core.model.Fixtures.GANGNAM
import app.missingwidget.core.model.Fixtures.MANGWON
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncPlannerTest {
    private val origins = listOf(Fixtures.origin())
    private val radius = 5_000
    private val nearAdd = ChangeEntry("n", MANGWON.lat, MANGWON.lng, GeoGrade.B)
    private val farAdd = ChangeEntry("f", GANGNAM.lat, GANGNAM.lng, GeoGrade.A)

    private fun plan(reason: SyncReason, signal: ChangeSignal? = null, moved: Boolean = false, fetched: Boolean = true) =
        SyncPlanner.plan(reason, signal, origins, radius, moved, fetched)

    @Test
    fun farAwayAdditionsDoNotTouchTheNetwork() {
        val p = plan(SyncReason.FCM, ChangeSignal(version = 10, added = listOf(farAdd)))
        assertFalse(p.fetchNearby)
        assertFalse(p.fetchChanges)
    }

    @Test
    fun nearbyAdditionTriggersNearbyCall() {
        assertTrue(plan(SyncReason.FCM, ChangeSignal(version = 10, added = listOf(farAdd, nearAdd))).fetchNearby)
    }

    @Test
    fun removalsAreAppliedWithoutCallingServer() {
        val p = plan(SyncReason.FCM, ChangeSignal(version = 11, removed = listOf("x", "y")))
        assertEquals(listOf("x", "y"), p.removeIds)
        assertFalse(p.fetchNearby)
        assertFalse(p.fetchChanges)
    }

    @Test
    fun versionOnlySignalFetchesChanges() {
        assertTrue(plan(SyncReason.FCM, ChangeSignal(version = 12)).fetchChanges)
    }

    @Test
    fun hideAllClearsEverything() {
        assertTrue(plan(SyncReason.FCM, ChangeSignal(hideAll = true)).clearEverything)
    }

    @Test
    fun periodicUsesChangesUnlessMoved() {
        assertTrue(plan(SyncReason.PERIODIC).fetchChanges)
        assertFalse(plan(SyncReason.PERIODIC).fetchNearby)
        assertTrue(plan(SyncReason.PERIODIC, moved = true).fetchNearby)
        assertTrue(plan(SyncReason.PERIODIC, fetched = false).fetchNearby)
    }

    @Test
    fun noOriginMeansOnlyRemovals() {
        val p = SyncPlanner.plan(SyncReason.APP_OPEN, ChangeSignal(removed = listOf("x")), emptyList(), radius, true, false)
        assertEquals(SyncPlan(removeIds = listOf("x")), p)
    }

    @Test
    fun afterChangesFollowsResyncAndRelevance() {
        assertTrue(SyncPlanner.afterChanges(ChangesResponse(5, fullResync = true), origins, radius).fetchNearby)
        assertFalse(SyncPlanner.afterChanges(ChangesResponse(5, added = listOf(farAdd)), origins, radius).fetchNearby)
        assertEquals(listOf("z"), SyncPlanner.afterChanges(ChangesResponse(5, removed = listOf("z")), origins, radius).removeIds)
    }

    @Test
    fun parsesFcmDataMessage() {
        val signal = ChangeSignal.fromData(
            mapOf(
                "v" to "42",
                "add" to """[{"id":"n","lat":37.55,"lng":126.9,"grade":"B","uncertaintyMeters":500}]""",
                "del" to "a, b,,c",
            ),
        )
        assertEquals(42L, signal.version)
        assertEquals(listOf("n"), signal.added.map { it.id })
        assertEquals(listOf("a", "b", "c"), signal.removed)
        assertFalse(signal.versionOnly)
        assertTrue(ChangeSignal.fromData(mapOf("v" to "1")).versionOnly)
        assertTrue(ChangeSignal.fromData(mapOf("add" to "not json")).added.isEmpty())
    }

    @Test
    fun changedAreaFetchesNearbyEvenOnPeriodicAndFcm() {
        // 외부 검토 3: 동네·반경을 바꾸면 변경분만 받지 않고 새 기준으로 근처를 다시 받는다.
        assertTrue(SyncPlanner.plan(SyncReason.PERIODIC, null, origins, radius, false, true, originsChanged = true).fetchNearby)
        assertTrue(SyncPlanner.plan(SyncReason.WIDGET_UPDATE, null, origins, radius, false, true, originsChanged = true).fetchNearby)
        assertTrue(SyncPlanner.plan(SyncReason.FCM, ChangeSignal(version = 10), origins, radius, false, true, originsChanged = true).fetchNearby)
        assertFalse(SyncPlanner.plan(SyncReason.PERIODIC, null, origins, radius, false, true, originsChanged = false).fetchNearby)
    }

    @Test
    fun expiryCheckNeverUsesNetwork() {
        val p = plan(SyncReason.EXPIRY_CHECK, ChangeSignal(version = 10, removed = listOf("x")))
        assertFalse(p.fetchNearby)
        assertFalse(p.fetchChanges)
        assertEquals(listOf("x"), p.removeIds)
    }
}
