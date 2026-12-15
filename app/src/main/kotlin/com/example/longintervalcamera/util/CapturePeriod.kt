package com.example.longintervalcamera.util

// Order matches the capture_periods spinner in both languages.
enum class CapturePeriod(val durationMillis: Long?) {
    HOUR(3_600_000L),
    DAY(24L * 3_600_000L),
    WEEK(7L * 24L * 3_600_000L),
    MONTH(30L * 24L * 3_600_000L),
    CUSTOM(null);

    companion object {
        fun fromDuration(millis: Long): CapturePeriod =
            entries.firstOrNull { it.durationMillis == millis } ?: CUSTOM
    }
}
