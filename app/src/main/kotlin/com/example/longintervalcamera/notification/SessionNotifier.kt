package com.example.longintervalcamera.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.longintervalcamera.MainActivity
import com.example.longintervalcamera.R
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.service.CaptureForegroundService
import com.example.longintervalcamera.ui.SessionText
import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.TimeUtils

class SessionNotifier(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(
            NotificationChannel(
                ONGOING_CHANNEL_ID,
                context.getString(R.string.app_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_description)
                setShowBadge(false)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                ALERT_CHANNEL_ID,
                context.getString(R.string.notification_alert_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_alert_channel_description)
            }
        )
    }

    fun updateOngoing(config: SessionConfig) = manager.notify(ONGOING_ID, ongoing(config))

    /** The service notification disappears with the service, so endings need their own one. */
    fun showEnding(config: SessionConfig) {
        val completed = config.status == SessionStatus.COMPLETED
        val count = context.getString(R.string.notification_captured_count, config.capturedCount)
        showAlert(
            title = context.getString(
                if (completed) R.string.notification_completed_title else R.string.notification_error_title
            ),
            text = if (completed) count else "${SessionText.resultWithHint(context, config.lastResult)}\n$count"
        )
    }

    fun showPauseAlert(config: SessionConfig) = showAlert(
        title = context.getString(R.string.status_paused),
        text = SessionText.result(context, config.lastResult)
    )

    fun showInterruptedByReboot(config: SessionConfig) = showAlert(
        title = context.getString(R.string.notification_interrupted_title),
        text = SessionText.resultWithHint(context, config.lastResult)
    )

    fun clearAlert() = manager.cancel(ALERT_ID)

    fun ongoing(config: SessionConfig): Notification {
        val text = if (config.status == SessionStatus.PAUSED) {
            if (config.pauseWarning) {
                SessionText.result(context, config.lastResult)
            } else SessionText.saved(context, config)
        } else {
            context.getString(
                R.string.notification_status_text,
                TimeUtils.formatDisplay(config.nextCaptureTimeMillis, CaptureInterval.isShort(config.intervalMillis)),
                SessionText.saved(context, config)
            )
        }
        val builder = Notification.Builder(context, ONGOING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_photos)
            .setContentTitle(
                context.getString(R.string.notification_title, SessionText.status(context, config.status))
            )
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(config.status == SessionStatus.WAITING || config.status == SessionStatus.RUNNING)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
        // Stopping cannot be undone, so it is only offered in the app behind a confirmation.
        when (config.status) {
            SessionStatus.WAITING, SessionStatus.RUNNING -> builder.addAction(
                action(
                    R.drawable.ic_pause,
                    R.string.button_pause,
                    CaptureForegroundService.ACTION_PAUSE,
                    REQUEST_PAUSE
                )
            )
            SessionStatus.PAUSED -> builder.addAction(
                action(
                    R.drawable.ic_resume,
                    R.string.button_resume,
                    CaptureForegroundService.ACTION_RESUME,
                    REQUEST_RESUME
                )
            )
            else -> Unit
        }
        return builder.build()
    }

    private fun showAlert(title: String, text: String) {
        manager.notify(
            ALERT_ID,
            Notification.Builder(context, ALERT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_photos)
                .setContentTitle(title)
                .setContentText(text.substringBefore('\n'))
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(openApp())
                .build()
        )
    }

    private fun action(icon: Int, label: Int, action: String, requestCode: Int): Notification.Action {
        val target = Intent(context, CaptureForegroundService::class.java).setAction(action)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        // A paused session has no running service, so resuming must start a foreground one.
        // Pausing must not: a second tap could reach a service that is already stopping.
        val intent = if (action == CaptureForegroundService.ACTION_RESUME) {
            PendingIntent.getForegroundService(context, requestCode, target, flags)
        } else {
            PendingIntent.getService(context, requestCode, target, flags)
        }
        return Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(context, icon),
            context.getString(label),
            intent
        ).build()
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_OPEN_APP,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    companion object {
        const val ONGOING_ID = 40_001
        private const val ALERT_ID = 40_002
        private const val ONGOING_CHANNEL_ID = "capture_session"
        private const val ALERT_CHANNEL_ID = "capture_alerts"
        private const val REQUEST_OPEN_APP = 40_010
        private const val REQUEST_PAUSE = 40_011
        private const val REQUEST_RESUME = 40_013
    }
}
