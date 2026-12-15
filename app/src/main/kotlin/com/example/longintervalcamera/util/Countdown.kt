package com.example.longintervalcamera.util

/** Splits a wait into the two largest useful units. */
sealed class Countdown {
    data object Due : Countdown()
    data class Seconds(val seconds: Int) : Countdown()
    data class Minutes(val minutes: Int) : Countdown()
    data class Hours(val hours: Int, val minutes: Int) : Countdown()
    data class Days(val days: Int, val hours: Int) : Countdown()

    companion object {
        fun of(remainingMillis: Long): Countdown {
            if (remainingMillis <= 0L) return Due
            val seconds = (remainingMillis + 999L) / 1_000L
            if (seconds < 60L) return Seconds(seconds.toInt())
            val minutes = (seconds + 59L) / 60L
            if (minutes < 60L) return Minutes(minutes.toInt())
            val hours = minutes / 60L
            if (hours < 24L) return Hours(hours.toInt(), (minutes % 60L).toInt())
            return Days((hours / 24L).toInt(), (hours % 24L).toInt())
        }
    }
}
