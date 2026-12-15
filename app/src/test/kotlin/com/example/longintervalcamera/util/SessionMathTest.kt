package com.example.longintervalcamera.util

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionMathTest {
    @Test
    fun shortIntervalsIncludeBothEndsWhenAligned() {
        assertEquals(121L, SessionMath.estimateCaptureCount(0, 3_600_000L, 30_000L))
        assertEquals(361L, SessionMath.estimateCaptureCount(0, 3_600_000L, 10_000L))
        assertEquals(2L, SessionMath.estimateCaptureCount(0, 60_000L, 59_000L))
    }

    @Test
    fun shortCaptureSkipsMissedSlotsAndKeepsTheOriginalCadence() {
        val first = SessionMath.Slot(wallTime = 120_000, elapsedTime = 20_000)
        val next = SessionMath.nextShortSlot(first, 5_000, 26_000, 126_001)
        assertEquals(SessionMath.Slot(130_000, 30_000), next)
        assertEquals(SessionMath.Slot(140_000, 40_000), SessionMath.nextShortSlot(next, 5_000, 35_000, 135_000))
    }

    @Test
    fun wallClockChangesShiftDisplayedTimeWithoutChangingElapsedDeadline() {
        val first = SessionMath.Slot(wallTime = 120_000, elapsedTime = 20_000)
        assertEquals(SessionMath.Slot(440_000, 30_000), SessionMath.nextShortSlot(first, 10_000, 21_000, 431_000))
        assertEquals(SessionMath.Slot(40_000, 30_000), SessionMath.nextShortSlot(first, 10_000, 21_000, 31_000))
    }

    @Test
    fun estimateCaptureCountIncludesStartAndEndWhenAligned() {
        val oneHour = 60L * 60L * 1000L
        assertEquals(25L, SessionMath.estimateCaptureCount(0L, 24L * oneHour, oneHour))
    }

    @Test
    fun nextScheduledAfterDoesNotAccumulateDelay() {
        val oneHour = 60L * 60L * 1000L
        val previousScheduled = 13L * oneHour
        val now = 13L * oneHour + 7L * 60L * 1000L

        assertEquals(14L * oneHour, SessionMath.nextScheduledAfter(previousScheduled, oneHour, now))
    }

    @Test
    fun firstSlotAfterSkipsMissedIntervals() {
        val oneHour = 60L * 60L * 1000L
        val base = 13L * oneHour
        val now = 16L * oneHour + 30L * 60L * 1000L

        assertEquals(17L * oneHour, SessionMath.firstSlotAfter(base, oneHour, now))
    }

    @Test
    fun remainingCapturesSkipSlotsBeforeNow() {
        assertEquals(11L, SessionMath.estimateRemainingCaptures(1_000L, 11_000L, 1_000L, 0L))
        assertEquals(11L, SessionMath.estimateRemainingCaptures(1_000L, 11_000L, 1_000L, 1_500L))
        assertEquals(8L, SessionMath.estimateRemainingCaptures(1_000L, 11_000L, 1_000L, 4_500L))
        assertEquals(0L, SessionMath.estimateRemainingCaptures(1_000L, 11_000L, 0L, 4_500L))
    }
}
