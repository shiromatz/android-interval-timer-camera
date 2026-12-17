package com.example.longintervalcamera.ui

import android.content.Context
import com.example.longintervalcamera.R
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.data.EndCondition
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionStatus

/** User-facing wording for persisted session values. The CSV log keeps the raw names. */
object SessionText {
    fun saved(context: Context, config: SessionConfig): String = when (val end = config.endCondition) {
        is EndCondition.Count -> context.getString(
            R.string.active_count, "%,d".format(config.capturedCount), Formats.photos(context, end.photos.toLong())
        )
        is EndCondition.Timed -> context.getString(R.string.notification_captured_count, config.capturedCount)
        EndCondition.Manual -> context.getString(R.string.manual_saved, config.capturedCount)
    }

    fun status(context: Context, status: SessionStatus): String = context.getString(
        when (status) {
            SessionStatus.NOT_CONFIGURED -> R.string.status_not_configured
            SessionStatus.WAITING -> R.string.status_waiting
            SessionStatus.RUNNING -> R.string.status_running
            SessionStatus.PAUSED -> R.string.status_paused
            SessionStatus.COMPLETED -> R.string.status_completed
            SessionStatus.ERROR -> R.string.status_error
            SessionStatus.STOPPED -> R.string.status_stopped
        }
    )

    fun result(context: Context, name: String?): String {
        if (name.isNullOrBlank()) return "-"
        if (name == SessionConfig.RESULT_RESUMED) return context.getString(R.string.result_resumed)
        if (name == SessionConfig.RESULT_FAILURE_PAUSE) return context.getString(R.string.pause_failures)
        if (name == SessionConfig.RESULT_UNCERTAIN) return context.getString(R.string.pause_uncertain)
        val label = when (parse(name)) {
            CaptureResult.SUCCESS -> R.string.result_success
            CaptureResult.SKIPPED_LOW_BATTERY -> R.string.result_low_battery
            CaptureResult.SKIPPED_LOW_STORAGE -> R.string.result_low_storage
            CaptureResult.FAILED_CAMERA_INIT -> R.string.result_camera_failed
            CaptureResult.FAILED_CAPTURE -> R.string.result_capture_failed
            CaptureResult.FAILED_SAVE -> R.string.result_save_failed
            CaptureResult.SESSION_COMPLETED -> R.string.result_completed
            CaptureResult.SESSION_STOPPED_BY_USER -> R.string.result_stopped
            CaptureResult.SESSION_PAUSED -> R.string.result_paused
            CaptureResult.DEVICE_REBOOTED_OPEN_APP_TO_RESUME -> R.string.result_rebooted
            null -> return name
        }
        return context.getString(label)
    }

    /** What the user can do about the result, or null when nothing is needed. */
    fun hint(context: Context, name: String?): String? {
        val hint = when (parse(name)) {
            CaptureResult.SKIPPED_LOW_BATTERY -> R.string.result_hint_low_battery
            CaptureResult.SKIPPED_LOW_STORAGE, CaptureResult.FAILED_SAVE -> R.string.result_hint_storage
            CaptureResult.FAILED_CAMERA_INIT, CaptureResult.FAILED_CAPTURE -> R.string.result_hint_camera
            CaptureResult.DEVICE_REBOOTED_OPEN_APP_TO_RESUME -> R.string.result_hint_rebooted
            else -> return null
        }
        return context.getString(hint)
    }

    fun resultWithHint(context: Context, name: String?): String =
        listOfNotNull(result(context, name), hint(context, name)).joinToString("\n")

    private fun parse(name: String?): CaptureResult? = CaptureResult.entries.firstOrNull { it.name == name }
}
