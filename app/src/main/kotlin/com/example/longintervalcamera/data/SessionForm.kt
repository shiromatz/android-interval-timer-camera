package com.example.longintervalcamera.data

import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.CapturePeriod
import com.example.longintervalcamera.util.DateTimeInput
import com.example.longintervalcamera.util.SessionMath
import java.time.ZoneId

enum class FormError {
    START_FORMAT, START_PAST, INTERVAL, INTERVAL_SECONDS, DURATION, END_FORMAT, END_ORDER, COUNT,
    JPEG_QUALITY, MIN_BATTERY, MIN_FREE_SPACE
}

/** The setup form as typed. Kept apart from the views so that its rules can be tested. */
data class SessionForm(
    val startLater: Boolean,
    val startDate: String,
    val startTime: String,
    val interval: String,
    val intervalUnit: CaptureInterval,
    val endMode: EndMode,
    val duration: String,
    val durationUnit: CapturePeriod,
    val endDate: String,
    val endTime: String,
    val count: String,
    val jpegQuality: String,
    val minBattery: String,
    val minFreeSpaceGb: String,
    val zone: ZoneId = ZoneId.systemDefault()
) {
    val intervalMillis: Long?
        get() = intervalUnit.toMillis(interval.toLongOrNull())?.takeIf { it <= MAX_DATE }
    val quality: Int? get() = jpegQuality.toIntOrNull()?.takeIf { it in 1..100 }
    val minBatteryPercent: Int? get() = minBattery.toIntOrNull()?.takeIf { it in 0..100 }
    val minFreeSpaceBytes: Long?
        get() = minFreeSpaceGb.toDoubleOrNull()?.takeIf { it in 0.0..MAX_GIGABYTES }?.let { (it * 1_000_000_000L).toLong() }

    fun startMillis(now: Long): Long? = if (startLater) DateTimeInput.toMillis(startDate, startTime, zone) else now

    fun condition(now: Long): EndCondition? {
        val start = startMillis(now) ?: return null
        val step = intervalMillis ?: return null
        return when (endMode) {
            EndMode.DURATION -> durationUnit.endAt(start, duration.toLongOrNull())
                ?.takeIf { it <= MAX_DATE && it <= Long.MAX_VALUE - step }
                ?.let { EndCondition.Timed(it, fromDuration = true) }
            EndMode.DATE_TIME -> DateTimeInput.toMillis(endDate, endTime, zone)
                ?.let { EndCondition.Timed(it, fromDuration = false) }
            EndMode.COUNT -> count.toIntOrNull()
                ?.takeIf { it > 0 && (SessionMath.lastSlot(start, step, it) ?: Long.MAX_VALUE) <= MAX_DATE }
                ?.let { EndCondition.Count(it) }
            EndMode.MANUAL -> EndCondition.Manual
        }
    }

    /** The first problem, in the order the form is read. */
    fun error(now: Long): FormError? {
        val start = startMillis(now) ?: return FormError.START_FORMAT
        // The form works in minutes, so the current minute still counts as now.
        if (start <= now - START_GRACE_MILLIS) return FormError.START_PAST
        if (intervalMillis == null) {
            return if (intervalUnit == CaptureInterval.SECONDS) FormError.INTERVAL_SECONDS else FormError.INTERVAL
        }
        val end = condition(now) ?: return when (endMode) {
            EndMode.DURATION, EndMode.MANUAL -> FormError.DURATION
            EndMode.DATE_TIME -> FormError.END_FORMAT
            EndMode.COUNT -> FormError.COUNT
        }
        if (end is EndCondition.Timed && end.until <= maxOf(start, now)) return FormError.END_ORDER
        if (quality == null) return FormError.JPEG_QUALITY
        if (minBatteryPercent == null) return FormError.MIN_BATTERY
        if (minFreeSpaceBytes == null) return FormError.MIN_FREE_SPACE
        return null
    }

    companion object {
        // Dates in the form have four-digit years.
        const val MAX_DATE = 253_402_300_799_999L
        private const val MAX_GIGABYTES = 1_000_000.0
        private const val START_GRACE_MILLIS = 60_000L
    }
}
