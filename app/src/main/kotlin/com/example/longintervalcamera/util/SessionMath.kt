package com.example.longintervalcamera.util

object SessionMath {
    fun estimateCaptureCount(startMillis: Long, endMillis: Long, intervalMillis: Long): Long {
        if (intervalMillis <= 0L || endMillis < startMillis) return 0L
        return ((endMillis - startMillis) / intervalMillis) + 1L
    }

    // A start in the past gets one late capture, then continues on the original grid.
    fun estimateRemainingCaptures(startMillis: Long, endMillis: Long, intervalMillis: Long, nowMillis: Long): Long {
        val total = estimateCaptureCount(startMillis, endMillis, intervalMillis)
        if (total == 0L || nowMillis <= startMillis) return total
        return (total - (nowMillis - startMillis) / intervalMillis).coerceAtLeast(0L)
    }

    fun nextScheduledAfter(
        previousScheduledMillis: Long,
        intervalMillis: Long,
        nowMillis: Long
    ): Long {
        if (previousScheduledMillis > Long.MAX_VALUE - intervalMillis) return Long.MAX_VALUE
        return firstSlotAfter(previousScheduledMillis + intervalMillis, intervalMillis, nowMillis)
    }

    // Keep the cadence on the elapsed clock. Only the displayed and persisted
    // deadline is translated back to local device time after each attempt.
    fun nextShortSlot(
        previous: Slot,
        intervalMillis: Long,
        elapsedNow: Long,
        wallNow: Long
    ): Slot {
        val elapsed = nextScheduledAfter(previous.elapsedTime, intervalMillis, elapsedNow)
        val planned = previous.wallTime + (elapsed - previous.elapsedTime)
        val projected = wallNow + (elapsed - elapsedNow)
        // Ignore millisecond sampling jitter so a slot exactly at the end is retained.
        return Slot(if (kotlin.math.abs(projected - planned) >= 1_000L) projected else planned, elapsed)
    }

    data class Slot(val wallTime: Long, val elapsedTime: Long)

    fun firstSlotAfter(baseMillis: Long, intervalMillis: Long, nowMillis: Long): Long {
        if (intervalMillis <= 0L) return baseMillis
        if (baseMillis > nowMillis) return baseMillis
        val skippedSlots = ((nowMillis - baseMillis) / intervalMillis) + 1L
        return baseMillis + skippedSlots * intervalMillis
    }
}
