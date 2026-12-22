package com.example.longintervalcamera.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import androidx.annotation.MainThread
import com.example.longintervalcamera.data.SessionRepository
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.service.CaptureForegroundService

class CaptureAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CAPTURE_ALARM) return
        val scheduledTime = intent.getLongExtra(EXTRA_SCHEDULED_TIME, 0L)
        val current = SessionRepository(context).getSession() ?: return
        if (current.status != SessionStatus.WAITING || current.nextCaptureTimeMillis != scheduledTime) return
        val serviceIntent = Intent(context, CaptureForegroundService::class.java).apply {
            action = CaptureForegroundService.ACTION_CAPTURE
            putExtra(EXTRA_SCHEDULED_TIME, scheduledTime)
        }
        // Android keeps the CPU awake only through onReceive. Bridge the dispatch to the
        // service, which takes its own lock before camera preparation.
        releaseHandoff()
        handoff = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "${context.packageName}:captureAlarm")
            .apply { acquire(HANDOFF_TIMEOUT_MILLIS) }
        try {
            context.startForegroundService(serviceIntent)
        } catch (exception: IllegalStateException) {
            releaseHandoff()
            Log.w("IntervalCapture", "Cannot start capture service from the background", exception)
        } catch (exception: SecurityException) {
            releaseHandoff()
            Log.w("IntervalCapture", "Capture service permission unavailable", exception)
        }
    }

    companion object {
        const val ACTION_CAPTURE_ALARM = "com.example.longintervalcamera.action.CAPTURE_ALARM"
        const val EXTRA_SCHEDULED_TIME = "scheduled_time"

        private const val HANDOFF_TIMEOUT_MILLIS = 10_000L
        private var handoff: PowerManager.WakeLock? = null

        @MainThread
        fun releaseHandoff() {
            handoff?.let { if (it.isHeld) it.release() }
            handoff = null
        }
    }
}
