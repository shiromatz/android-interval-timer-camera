package com.example.longintervalcamera.util

// Duration is independent of the capture interval. A day is always 24 hours.
enum class CapturePeriod(val unitMillis: Long) {
    SECONDS(1_000L), MINUTES(60_000L), HOURS(3_600_000L), DAYS(86_400_000L);

    fun endAt(start: Long, value: Long?): Long? {
        if (start < 0 || value == null || value <= 0 || value > (Long.MAX_VALUE - start) / unitMillis) return null
        return start + value * unitMillis
    }

    companion object {
        fun fromDuration(millis: Long): CapturePeriod = entries.last { millis % it.unitMillis == 0L }
    }
}
