package app.missingwidget.core.model

import app.missingwidget.core.model.Fixtures.HOUR
import app.missingwidget.core.model.Fixtures.MANGWON
import app.missingwidget.core.model.Fixtures.NOW
import app.missingwidget.core.model.Fixtures.SEOGYO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocationPolicyTest {
    private val home = SavedPlace(PlaceSlot.HOME, "성산동", LatLng(37.566, 126.908), "11440")
    private val work = SavedPlace(PlaceSlot.WORK, "역삼동", LatLng(37.500, 127.036), "11680")

    @Test
    fun freshCurrentLocationIsPrimaryAndSavedPlacesAreExtraTabs() {
        val s = UserSettings(lastLocation = StoredLocation(MANGWON, NOW - HOUR), savedPlaces = listOf(work, home))
        val origins = LocationPolicy.resolve(s, NOW)
        assertEquals(listOf(LocationPolicy.CURRENT_KEY), origins.primary.map { it.key })
        assertEquals(listOf(LocationPolicy.CURRENT_KEY, "HOME", "WORK"), origins.all.map { it.key })
        assertEquals(LatLng(37.55, 126.90), origins.primary.single().point)
    }

    @Test
    fun staleLocationFallsBackToSavedPlaces() {
        val s = UserSettings(lastLocation = StoredLocation(MANGWON, NOW - 7 * HOUR), savedPlaces = listOf(home))
        assertEquals(listOf("HOME"), LocationPolicy.resolve(s, NOW).primary.map { it.key })
    }

    @Test
    fun savedModeIgnoresCurrentLocation() {
        val s = UserSettings(
            locationMode = LocationMode.SAVED,
            lastLocation = StoredLocation(MANGWON, NOW),
            savedPlaces = listOf(home),
        )
        assertEquals(listOf("HOME"), LocationPolicy.resolve(s, NOW).all.map { it.key })
    }

    @Test
    fun nothingKnownMeansNoOrigin() {
        assertTrue(LocationPolicy.resolve(UserSettings(), NOW).primary.isEmpty())
    }

    @Test
    fun movedEnoughUsesOneKilometre() {
        assertTrue(LocationPolicy.movedEnough(null, MANGWON))
        assertFalse(LocationPolicy.movedEnough(MANGWON, LatLng(37.5600, 126.9020))) // 약 450m
        assertTrue(LocationPolicy.movedEnough(MANGWON, SEOGYO)) // 약 1.5km
    }

    @Test
    fun coverageKeyChangesWithPlaceOrRadiusButNotWithCurrentJitter() {
        val a = LocationPolicy.resolve(UserSettings(lastLocation = StoredLocation(MANGWON, NOW), savedPlaces = listOf(home)), NOW).all
        val jitter = LocationPolicy.resolve(UserSettings(lastLocation = StoredLocation(SEOGYO, NOW), savedPlaces = listOf(home)), NOW).all
        assertEquals(LocationPolicy.coverageKey(a, 5), LocationPolicy.coverageKey(jitter, 5))
        assertTrue(LocationPolicy.coverageKey(a, 5) != LocationPolicy.coverageKey(a, 3))

        val moved = home.copy(point = LatLng(37.500, 127.036))
        val b = LocationPolicy.resolve(UserSettings(lastLocation = StoredLocation(MANGWON, NOW), savedPlaces = listOf(moved)), NOW).all
        assertTrue(LocationPolicy.coverageKey(a, 5) != LocationPolicy.coverageKey(b, 5))
    }
}
