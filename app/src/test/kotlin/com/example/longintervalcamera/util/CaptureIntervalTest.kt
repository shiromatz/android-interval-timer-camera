package com.example.longintervalcamera.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureIntervalTest {
    @Test
    fun restoresSecondsAndExistingUnits() {
        for ((millis, unit) in listOf(
            30_000L to CaptureInterval.SECONDS,
            60_000L to CaptureInterval.MINUTES,
            3_600_000L to CaptureInterval.HOURS
        )) {
            assertEquals(unit, CaptureInterval.fromMillis(millis))
            assertEquals(millis, unit.toMillis(millis / unit.unitMillis))
        }
    }

    @Test
    fun oneMinuteStillUsesAlarms() {
        assertTrue(CaptureInterval.isShort(59_000L))
        assertFalse(CaptureInterval.isShort(60_000L))
        assertFalse(CaptureInterval.isShort(3_600_000L))
    }

    @Test
    fun secondsEnforceTheSupportedRangeAndAllowDebugMeasurements() {
        val seconds = CaptureInterval.SECONDS
        assertNull(seconds.toMillis(0, debug = true))
        assertEquals(1_000L, seconds.toMillis(1, debug = true))
        assertNull(seconds.toMillis(4))
        assertEquals(5_000L, seconds.toMillis(5))
        assertEquals(10_000L, seconds.toMillis(10))
        assertEquals(59_000L, seconds.toMillis(59))
        assertNull(seconds.toMillis(60))
        assertNull(CaptureInterval.HOURS.toMillis(Long.MAX_VALUE))
    }
}
