package com.example.longintervalcamera.data

import com.example.longintervalcamera.util.SessionMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EndConditionTest {
    private fun session(end: EndCondition, interval: Long = 1_000L) = SessionConfig(
        sessionId = "example", startTimeMillis = 100_000, endCondition = end,
        intervalMillis = interval, saveDirectory = "example", jpegQuality = 90,
        minBatteryPercent = 10, minFreeSpaceBytes = 0, screenMode = ScreenMode.BATTERY,
        status = SessionStatus.RUNNING, nextCaptureTimeMillis = 100_000,
        capturedCount = 0, lastCaptureTimeMillis = null, lastResult = null
    )

    @Test
    fun legacySessionsKeepTheirDeadlineRegardlessOfStatus() {
        for (status in listOf(SessionStatus.RUNNING, SessionStatus.PAUSED, SessionStatus.COMPLETED)) {
            val previous = session(EndCondition.Timed(160_000, true)).copy(status = status, capturedCount = 5)
            val restored = EndCondition.restore(null, previous.startTimeMillis, 160_000, null)!!
            assertEquals(previous, previous.copy(endCondition = restored))
        }
        assertNull(EndCondition.restore(null, 100_000, null, null))
        assertNull(EndCondition.restore("FUTURE_MODE", 100_000, 200_000, 7))
        assertNull(EndCondition.restore("COUNT", 100_000, null, 0))
        assertNull(EndCondition.restore("COUNT", 100_000, 200_000, null))
        assertNull(EndCondition.restore("DATE_TIME", 100_000, 99_000, null))
    }

    @Test
    fun explicitModesIgnoreStaleFields() {
        assertEquals(EndCondition.Manual, EndCondition.restore("MANUAL", 100_000, 120_000, 7))
        assertEquals(EndCondition.Count(7), EndCondition.restore("COUNT", 100_000, 120_000, 7))
        assertEquals(EndCondition.Timed(120_000, false), EndCondition.restore("DATE_TIME", 100_000, 120_000, 7))
    }

    @Test
    fun bothTimeModesIncludeLastSlot() {
        for (duration in listOf(false, true)) {
            val end = EndCondition.Timed(400_000, duration)
            assertEquals(31L, end.estimate(100_000, 10_000, 100_000))
            assertFalse(end.excludes(400_000))
            assertTrue(end.excludes(400_001))
        }
    }

    @Test
    fun endEstimateIncludesFirstShotAndGuardsOverflow() {
        assertEquals(0L, SessionMath.lastSlot(0, 1_000, 1))
        assertEquals(2_990_000L, SessionMath.lastSlot(0, 10_000, 300))
        assertEquals(125_000L, SessionMath.lastSlot(105_000, 10_000, 3))
        assertNull(SessionMath.lastSlot(1L, Long.MAX_VALUE, 2))
        assertNull(SessionMath.lastSlot(0, 1_000, 0))
        assertEquals(Long.MAX_VALUE, SessionMath.estimatedBytes(Long.MAX_VALUE, 2))
    }

    @Test
    fun onlySuccessCountsEvenAfterMissesAndPauses() {
        for (interval in listOf(1_000L, 60_000L)) {
            for (target in listOf(1, 10, 300)) {
                var config = session(EndCondition.Count(target), interval)
                var now = config.startTimeMillis
                for (i in 1..target) {
                    config = config.afterAttempt(CaptureResult.FAILED_SAVE, now, now)
                    assertEquals(i - 1, config.capturedCount)
                    assertFalse(config.targetReached)
                    assertFalse(config.endCondition.excludes(now))
                    if (i == target) {
                        assertTrue(config.lastShot)
                        config = config.copy(pendingFinalShot = true)
                    }
                    now += interval
                    config = config.afterAttempt(CaptureResult.SUCCESS, now, now)
                    assertEquals(i, config.capturedCount)
                    assertEquals(i == target, config.targetReached)
                    assertFalse(config.pendingFinalShot)
                    now += interval
                }
                assertTrue(config.paused(CaptureResult.SESSION_PAUSED.name).targetReached)
                assertTrue(config.endCondition.reached(target + 1))
            }
        }
    }

    @Test
    fun nonProgressNeedsBothTenFailuresAndOneMinute() {
        for (end in listOf(EndCondition.Manual, EndCondition.Count(1))) {
            var config = session(end)
            repeat(9) { config = config.afterAttempt(CaptureResult.FAILED_CAPTURE, 1_000, 1_000) }
            assertFalse(config.needsFailurePause(100_000))
            config = config.afterAttempt(CaptureResult.FAILED_SAVE, 60_999, 60_999)
            assertFalse(config.needsFailurePause(60_999))
            assertTrue(config.needsFailurePause(61_000))
            assertFalse(config.afterAttempt(CaptureResult.SUCCESS, 62_000, 62_000).needsFailurePause(62_000))
        }
        val timed = session(EndCondition.Timed(9_000_000, true))
        assertFalse(timed.copy(consecutiveFailures = 100, failuresSince = 1).needsFailurePause(100_000))
    }

    @Test
    fun batterySkipsNeverTriggerFailureProtection() {
        var config = session(EndCondition.Count(1))
        repeat(12) { config = config.afterAttempt(CaptureResult.SKIPPED_LOW_BATTERY, 120_000, 120_000) }
        assertEquals(12, config.missedCount)
        assertEquals(0, config.capturedCount)
        assertFalse(config.needsFailurePause(999_999L))
        assertFalse(config.targetReached)
    }

    @Test
    fun uncertainFinalRequestIsNotCountedOrRetriedOnPause() {
        val last = session(EndCondition.Count(10)).copy(capturedCount = 9, pendingFinalShot = true)
        val paused = last.paused(SessionConfig.RESULT_UNCERTAIN)
        assertTrue(paused.pauseWarning)
        assertFalse(paused.pendingFinalShot)
        assertTrue(paused.lastShot)
        assertEquals(9, paused.capturedCount)
        assertEquals(SessionStatus.PAUSED, paused.status)
    }

    @Test
    fun manualHasNoTotalOrTimeLimit() {
        assertNull(EndCondition.Manual.estimate(100_000, 1_000, 100_000))
        assertFalse(EndCondition.Manual.reached(Int.MAX_VALUE))
        assertFalse(EndCondition.Manual.excludes(Long.MAX_VALUE))
    }
}
