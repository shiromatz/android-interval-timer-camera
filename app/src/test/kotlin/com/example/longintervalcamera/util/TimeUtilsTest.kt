package com.example.longintervalcamera.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeUtilsTest {
    @Test
    fun secondPrecisionDoesNotChangeDateInputs() {
        val input = "2026-12-14 15:30"
        val time = requireNotNull(TimeUtils.parseDisplay(input)) + 17_000
        assertEquals(input, TimeUtils.formatDisplay(time))
        assertEquals("2026-12-14 15:30:17", TimeUtils.formatDisplay(time, showSeconds = true))
        assertEquals("-", TimeUtils.formatDisplay(null, showSeconds = true))
    }

    @Test
    fun defaultStartRoundsUpToNextFiveMinuteBoundary() {
        val base = (10L * 60L * 60L + 2L * 60L + 13L) * 1000L

        assertEquals((10L * 60L + 5L) * 60L * 1000L, TimeUtils.defaultStartMillis(base))
    }

    @Test
    fun defaultStartKeepsExactFiveMinuteBoundary() {
        val base = (10L * 60L + 5L) * 60L * 1000L

        assertEquals(base, TimeUtils.defaultStartMillis(base))
    }

    @Test
    fun defaultEndIsOneHourAfterStart() {
        val start = 10L * 60L * 60L * 1000L

        assertEquals(11L * 60L * 60L * 1000L, TimeUtils.defaultEndMillis(start))
    }

    @Test
    fun readsTimesBackFromFileNamesAndTheLog() {
        val time = requireNotNull(TimeUtils.parseDisplay("2026-12-14 15:30")) + 17_042L
        assertEquals(time, TimeUtils.captureTimeOf(TimeUtils.fileNameFor(time)))
        assertEquals(time, TimeUtils.parseCsv(TimeUtils.formatCsv(time)))
        assertEquals(null, TimeUtils.captureTimeOf("capture_log.csv"))
        assertEquals(null, TimeUtils.parseCsv(""))
    }
}
