package com.mileflow.pro

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PlatformDetectionTest {

    private val selected get() = ShiftTrackingState.state.value.platformTag

    // Starting and ending a shift clears any manual pick.
    @Before
    fun runShift() {
        ShiftTrackingState.startSession(ShiftMode.BUSINESS, PlatformTag.SHARED, startedAtMillis = 1L)
        ShiftTrackingState.finishSession(null)
    }

    @Test
    fun detectionPreselectsWhenNothingWasPicked() {
        GigDetectionState.onPlatformDetected(PlatformTag.LYFT, null)
        assertEquals(PlatformTag.LYFT, selected)
    }

    @Test
    fun manualPickSurvivesDetectionUntilAShiftRuns() {
        ShiftTrackingState.setPlatformTag(PlatformTag.DOORDASH)
        GigDetectionState.onPlatformDetected(PlatformTag.UBER_RIDES, null)
        assertEquals(PlatformTag.DOORDASH, selected)

        runShift()
        GigDetectionState.onPlatformDetected(PlatformTag.UBER_RIDES, null)
        assertEquals(PlatformTag.UBER_RIDES, selected)
    }

    @Test
    fun genericUberWindowKeepsKnownUberType() {
        val window = "com.ubercab.driver.MainActivity"
        assertEquals(PlatformTag.UBER_EATS, GigAccessibilityService.uberPlatformFor(window, PlatformTag.UBER_EATS))
        assertEquals(PlatformTag.UBER_RIDES, GigAccessibilityService.uberPlatformFor(window, PlatformTag.LYFT))
    }
}
