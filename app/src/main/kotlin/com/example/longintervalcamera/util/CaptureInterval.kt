package com.example.longintervalcamera.util

// Order matches the interval_units spinner in both languages.
enum class CaptureInterval(val unitMillis: Long) {
    HOURS(3_600_000L),
    MINUTES(60_000L),
    SECONDS(1_000L);

    fun toMillis(value: Long?, debug: Boolean = false): Long? {
        if (value == null || value <= 0L || value > Long.MAX_VALUE / unitMillis) return null
        if (this == SECONDS && value !in minimumSeconds(debug)..59L) return null
        return value * unitMillis
    }

    companion object {
        const val RELEASE_MIN_SECONDS = 10L

        fun minimumSeconds(debug: Boolean): Long = if (debug) 1L else RELEASE_MIN_SECONDS

        fun isShort(millis: Long): Boolean = millis in 1L until MINUTES.unitMillis

        fun fromMillis(millis: Long): CaptureInterval = when {
            millis % HOURS.unitMillis == 0L -> HOURS
            millis % MINUTES.unitMillis == 0L -> MINUTES
            else -> SECONDS
        }
    }
}
