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
            1_000L to CaptureInterval.SECONDS,
            30_000L to CaptureInterval.SECONDS,
            60_000L to CaptureInterval.MINUTES,
            3_600_000L to CaptureInterval.HOURS,
            86_400_000L to CaptureInterval.DAYS,
            90_000_000L to CaptureInterval.HOURS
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
    fun secondsAcceptOneThroughFiftyNine() {
        val seconds = CaptureInterval.SECONDS
        assertNull(seconds.toMillis(0))
        for (value in 1L..59L) {
            assertEquals(value * 1_000L, seconds.toMillis(value))
        }
        assertNull(seconds.toMillis(60))
        assertNull(CaptureInterval.HOURS.toMillis(Long.MAX_VALUE))
    }
}
