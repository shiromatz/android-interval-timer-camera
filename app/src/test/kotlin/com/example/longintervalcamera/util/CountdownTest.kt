package com.example.longintervalcamera.util

import org.junit.Assert.assertEquals
import org.junit.Test

class CountdownTest {
    private val minute = 60_000L
    private val hour = 60L * minute

    @Test
    fun usesTheLargestUsefulUnits() {
        assertEquals(Countdown.Due, Countdown.of(0L))
        assertEquals(Countdown.Due, Countdown.of(-5_000L))
        assertEquals(Countdown.Seconds(1), Countdown.of(1L))
        assertEquals(Countdown.Seconds(59), Countdown.of(59_000L))
        assertEquals(Countdown.Minutes(1), Countdown.of(minute))
        assertEquals(Countdown.Minutes(42), Countdown.of(41L * minute + 1L))
        assertEquals(Countdown.Hours(1, 0), Countdown.of(hour))
        assertEquals(Countdown.Hours(3, 5), Countdown.of(3L * hour + 5L * minute))
        assertEquals(Countdown.Days(1, 0), Countdown.of(24L * hour))
        assertEquals(Countdown.Days(2, 3), Countdown.of(51L * hour))
    }

    @Test
    fun durationsUseWholeUnitsAndPreserveSeconds() {
        assertEquals(CapturePeriod.MINUTES, CapturePeriod.fromDuration(90L * minute))
        assertEquals(CapturePeriod.DAYS, CapturePeriod.fromDuration(7 * 24 * hour))
        assertEquals(64_000L, CapturePeriod.SECONDS.endAt(1_000L, 63L))
        assertEquals(null, CapturePeriod.HOURS.endAt(0L, Long.MAX_VALUE))
        assertEquals(null, CapturePeriod.MINUTES.endAt(0L, 0L))
    }
}
