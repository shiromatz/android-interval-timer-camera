package com.example.longintervalcamera.ui

import android.content.Context
import com.example.longintervalcamera.R
import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.Countdown
import java.text.DecimalFormat

object Formats {
    fun bytes(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> "%.2f GB".format(bytes / 1_000_000_000.0)
        // One photo is a few MB, so whole numbers would not add up to the session total.
        bytes >= 10_000_000L -> "%d MB".format(bytes / 1_000_000L)
        bytes >= 1_000_000L -> "${DecimalFormat("0.##").format(bytes / 1_000_000.0)} MB"
        bytes >= 1_000L -> "%d KB".format(bytes / 1_000L)
        else -> "$bytes B"
    }

    fun interval(context: Context, intervalMillis: Long): String {
        val unit = CaptureInterval.fromMillis(intervalMillis)
        val value = intervalMillis / unit.unitMillis
        return when (unit) {
            CaptureInterval.HOURS -> context.getString(R.string.interval_hours, value)
            CaptureInterval.MINUTES -> context.getString(R.string.interval_minutes, value)
            CaptureInterval.SECONDS ->
                context.resources.getQuantityString(R.plurals.interval_seconds, value.toInt(), value.toInt())
        }
    }

    fun countdown(context: Context, remainingMillis: Long): String =
        when (val left = Countdown.of(remainingMillis)) {
            Countdown.Due -> context.getString(R.string.countdown_due)
            is Countdown.Seconds -> context.getString(R.string.countdown_seconds, left.seconds)
            is Countdown.Minutes -> context.getString(R.string.countdown_minutes, left.minutes)
            is Countdown.Hours -> context.getString(R.string.countdown_hours, left.hours, left.minutes)
            is Countdown.Days -> context.getString(R.string.countdown_days, left.days, left.hours)
        }
}
