package com.example.longintervalcamera.util

// Order matches the units in the interval editor.
enum class CaptureInterval(val unitMillis: Long) {
    SECONDS(1_000L),
    MINUTES(60_000L),
    HOURS(3_600_000L),
    DAYS(86_400_000L);

    fun toMillis(value: Long?): Long? {
        if (value == null || value <= 0L || value > Long.MAX_VALUE / unitMillis) return null
        if (this == SECONDS && value !in secondsRange) return null
        return value * unitMillis
    }

    companion object {
        val secondsRange = 1L..59L

        fun isShort(millis: Long): Boolean = millis in 1L until MINUTES.unitMillis

        fun fromMillis(millis: Long): CaptureInterval =
            entries.lastOrNull { millis % it.unitMillis == 0L } ?: SECONDS
    }
}
