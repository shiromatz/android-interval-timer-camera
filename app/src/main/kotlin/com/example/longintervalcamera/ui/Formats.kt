package com.example.longintervalcamera.ui

import android.content.Context
import com.example.longintervalcamera.R
import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.Countdown
import java.text.DecimalFormat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Formats {
    /** How often a session without an end takes photos. [photos] is the number behind a size, if one fits. */
    data class Rate(val text: String, val photos: Long?)

    fun bytes(bytes: Long): String = when {
        bytes >= 1_000_000_000_000L -> "%.1f TB".format(bytes / 1_000_000_000_000.0)
        bytes >= 10_000_000_000L -> "%d GB".format(bytes / 1_000_000_000L)
        bytes >= 1_000_000_000L -> "%.2f GB".format(bytes / 1_000_000_000.0)
        // One photo is a few MB, so whole numbers would not add up to the session total.
        bytes >= 10_000_000L -> "%d MB".format(bytes / 1_000_000L)
        bytes >= 1_000_000L -> "${DecimalFormat("0.##").format(bytes / 1_000_000.0)} MB"
        bytes >= 1_000L -> "%d KB".format(bytes / 1_000L)
        else -> "$bytes B"
    }

    fun duration(context: Context, millis: Long): String {
        val seconds = millis / 1000L
        val days = seconds / 86_400L
        val time = java.lang.String.format(Locale.getDefault(), "%02d:%02d:%02d",
            seconds / 3600L % 24, seconds / 60L % 60, seconds % 60)
        return if (days > 0) context.getString(R.string.duration_days, days, time) else time
    }

    fun interval(context: Context, intervalMillis: Long): String {
        val unit = CaptureInterval.fromMillis(intervalMillis)
        return amount(context, intervalMillis / unit.unitMillis, unit.unitMillis)
    }

    /** A value with its unit, such as "30 minutes". */
    fun amount(context: Context, value: Long, unitMillis: Long): String {
        val label = when (unitMillis) {
            CaptureInterval.SECONDS.unitMillis -> R.plurals.interval_seconds
            CaptureInterval.MINUTES.unitMillis -> R.plurals.interval_minutes
            CaptureInterval.HOURS.unitMillis -> R.plurals.interval_hours
            else -> R.plurals.interval_days
        }
        return context.resources.getQuantityString(label, quantity(value), value)
    }

    /** The unit alone, in the form that follows [value]. */
    fun unit(context: Context, value: Long, unitMillis: Long): String {
        val label = when (unitMillis) {
            CaptureInterval.SECONDS.unitMillis -> R.plurals.unit_seconds
            CaptureInterval.MINUTES.unitMillis -> R.plurals.unit_minutes
            CaptureInterval.HOURS.unitMillis -> R.plurals.unit_hours
            else -> R.plurals.unit_days
        }
        return context.resources.getQuantityString(label, quantity(value))
    }

    fun photos(context: Context, count: Long): String =
        context.resources.getQuantityString(R.plurals.photos, quantity(count), count)

    fun rate(context: Context, intervalMillis: Long): Rate {
        val hour = CaptureInterval.HOURS.unitMillis
        val day = CaptureInterval.DAYS.unitMillis
        return when {
            intervalMillis <= hour -> (hour / intervalMillis).let {
                Rate(context.getString(R.string.rate_per_hour, photos(context, it)), it)
            }
            intervalMillis <= day -> (day / intervalMillis).let {
                Rate(context.getString(R.string.rate_per_day, photos(context, it)), it)
            }
            else -> Rate(context.getString(R.string.rate_slow, interval(context, intervalMillis)), null)
        }
    }

    /** A date and time for reading. The year appears only when it is not the current one. */
    fun moment(context: Context, millis: Long, now: Long, showSeconds: Boolean = false): String {
        val at = local(millis)
        val date = if (at.year == local(now).year) R.string.pattern_date else R.string.pattern_date_year
        val text = at.format(formatter(context, context.getString(date)))
        return context.getString(R.string.date_and_time, text, at.format(formatter(context, clockPattern(showSeconds))))
    }

    /** Only the time for today, otherwise the date as well. */
    fun clock(context: Context, millis: Long, now: Long, showSeconds: Boolean = false): String {
        val at = local(millis)
        if (at.toLocalDate() != local(now).toLocalDate()) return moment(context, millis, now, showSeconds)
        return at.format(formatter(context, clockPattern(showSeconds)))
    }

    fun countdown(context: Context, remainingMillis: Long): String =
        when (val left = Countdown.of(remainingMillis)) {
            Countdown.Due -> context.getString(R.string.countdown_due)
            is Countdown.Seconds -> context.getString(R.string.countdown_seconds, left.seconds)
            is Countdown.Minutes -> context.getString(R.string.countdown_minutes, left.minutes)
            is Countdown.Hours -> context.getString(R.string.countdown_hours, left.hours, left.minutes)
            is Countdown.Days -> context.getString(R.string.countdown_days, left.days, left.hours)
        }

    private fun clockPattern(showSeconds: Boolean) = if (showSeconds) "H:mm:ss" else "H:mm"

    private fun local(millis: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())

    // Month names follow the language of the app's texts, which may differ from the device's.
    private fun formatter(context: Context, pattern: String) =
        DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag(context.getString(R.string.language_tag)))
}

/** Plural rules take an Int; anything larger than that is simply "many". */
fun quantity(value: Long): Int = value.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
