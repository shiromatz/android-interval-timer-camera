package com.example.longintervalcamera.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

class CaptureAlarmScheduler(private val context: Context) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun schedule(scheduledTimeMillis: Long, leadMillis: Long, preferExact: Boolean) {
        // Wake for preparation, but keep the photo's original deadline as the slot identity.
        val triggerAtMillis = (scheduledTimeMillis - leadMillis)
            .coerceAtLeast(System.currentTimeMillis() + MIN_DELAY_MILLIS)
        val pendingIntent = capturePendingIntent(context, scheduledTimeMillis)
        if (preferExact && canUseExactAlarm()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
                return
            } catch (denied: SecurityException) {
                // Access may have changed since the check. Keep the same slot and a wakeup.
                Log.w("IntervalCapture", "Exact wakeup unavailable, using an inexact alarm", denied)
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
    }

    fun canUseExactAlarm(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    fun cancel() {
        alarmManager.cancel(capturePendingIntent(context, 0L))
    }

    companion object {
        private const val REQUEST_CAPTURE = 10_001
        private const val MIN_DELAY_MILLIS = 1_000L

        fun capturePendingIntent(context: Context, scheduledTimeMillis: Long): PendingIntent {
            val intent = Intent(context, CaptureAlarmReceiver::class.java).apply {
                action = CaptureAlarmReceiver.ACTION_CAPTURE_ALARM
                putExtra(CaptureAlarmReceiver.EXTRA_SCHEDULED_TIME, scheduledTimeMillis)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getBroadcast(context, REQUEST_CAPTURE, intent, flags)
        }
    }
}
