package com.example.longintervalcamera.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.data.SessionRepository
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.notification.SessionNotifier

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val repository = SessionRepository(context)
        val interrupted = repository.getSession()?.status?.isUnfinished == true
        val updated = repository.updateSession { config ->
            if (config.status.isUnfinished) {
                config.paused(
                    if (config.pendingFinalShot || config.lastResult == SessionConfig.RESULT_UNCERTAIN) {
                        SessionConfig.RESULT_UNCERTAIN
                    } else {
                        CaptureResult.DEVICE_REBOOTED_OPEN_APP_TO_RESUME.name
                    }
                )
            } else {
                config
            }
        }
        if (interrupted && updated != null) SessionNotifier(context).showInterruptedByReboot(updated)
    }
}
