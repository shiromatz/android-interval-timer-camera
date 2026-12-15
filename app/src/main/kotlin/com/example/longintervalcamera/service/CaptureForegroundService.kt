package com.example.longintervalcamera.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import com.example.longintervalcamera.MainActivity
import com.example.longintervalcamera.R
import com.example.longintervalcamera.camera.CameraCaptureOutcome
import com.example.longintervalcamera.camera.CameraCaptureManager
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionRepository
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.logging.CaptureLogger
import com.example.longintervalcamera.scheduler.CaptureAlarmReceiver
import com.example.longintervalcamera.scheduler.CaptureAlarmScheduler
import com.example.longintervalcamera.storage.ImageStorageManager
import com.example.longintervalcamera.util.BatteryUtils
import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.SessionMath
import com.example.longintervalcamera.util.SessionMath.Slot
import com.example.longintervalcamera.util.StorageUtils
import com.example.longintervalcamera.util.TimeUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class CaptureForegroundService : Service() {
    // Serialize session changes with service commands and CameraX lifecycle calls.
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var repository: SessionRepository
    private lateinit var scheduler: CaptureAlarmScheduler
    private lateinit var storageManager: ImageStorageManager
    private lateinit var logger: CaptureLogger
    private lateinit var cameraCaptureManager: CameraCaptureManager
    private var captureJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        repository = SessionRepository(this)
        scheduler = CaptureAlarmScheduler(this)
        storageManager = ImageStorageManager(this)
        logger = CaptureLogger(storageManager)
        cameraCaptureManager = CameraCaptureManager(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        val current = repository.getSession()
        if (current == null || !current.status.isUnfinished ||
            (current.status == SessionStatus.PAUSED && action != ACTION_RESUME && action != ACTION_STOP)
        ) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundSafely(current)

        when (action) {
            ACTION_START -> handleStart(current)
            ACTION_CAPTURE -> {
                val scheduled = intent?.getLongExtra(CaptureAlarmReceiver.EXTRA_SCHEDULED_TIME, 0L) ?: 0L
                if (current.status == SessionStatus.WAITING && current.nextCaptureTimeMillis == scheduled &&
                    captureJob?.isActive != true
                ) {
                    queueCapture(current, slotAt(scheduled))
                }
            }
            ACTION_PAUSE -> handlePause()
            ACTION_RESUME -> if (current.status == SessionStatus.PAUSED) handleResume(current)
            ACTION_STOP -> handleStopByUser()
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        cameraCaptureManager.shutdown()
        super.onDestroy()
    }

    private fun handleStart(config: SessionConfig) {
        if (config.status == SessionStatus.RUNNING) {
            // After a process restart we cannot know if the in-flight image was saved.
            if (captureJob?.isActive != true) handleResume(config)
            return
        }
        cancelPending()
        val next = config.nextCaptureTimeMillis ?: config.startTimeMillis
        queueCapture(config, slotAt(next))
    }

    private fun handleResume(config: SessionConfig) {
        cancelPending()
        val now = TimeUtils.nowMillis()
        if (now > config.endTimeMillis) {
            completeSession(config, now)
            return
        }
        val base = config.nextCaptureTimeMillis ?: config.startTimeMillis
        val next = SessionMath.firstSlotAfter(base, config.intervalMillis, now)
        if (next > config.endTimeMillis) {
            completeSession(config, now)
            return
        }
        val updated = config.copy(
            status = SessionStatus.WAITING,
            nextCaptureTimeMillis = next,
            runningStartedTimeMillis = null,
            lastResult = "RESUMED"
        )
        repository.saveSession(updated)
        queueCapture(updated, slotAt(next))
        updateNotification(updated)
    }

    private fun cancelPending() {
        scheduler.cancel()
        captureJob?.cancel()
        captureJob = null
        cameraCaptureManager.release()
    }

    private fun handlePause() {
        val config = repository.getSession() ?: return
        cancelPending()
        logger.append(
            config = config,
            scheduledTimeMillis = config.nextCaptureTimeMillis,
            actualTimeMillis = TimeUtils.nowMillis(),
            result = CaptureResult.SESSION_PAUSED,
            file = null,
            batteryPercent = BatteryUtils.batteryPercent(this),
            freeSpaceBytes = StorageUtils.freeSpaceBytes(storageManager.sessionDirectory(config))
        )
        val updated = config.copy(
            status = SessionStatus.PAUSED,
            runningStartedTimeMillis = null,
            lastResult = CaptureResult.SESSION_PAUSED.name
        )
        repository.saveSession(updated)
        updateNotification(updated)
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    private fun handleStopByUser() {
        val config = repository.getSession() ?: return
        cancelPending()
        logger.append(
            config = config,
            scheduledTimeMillis = config.nextCaptureTimeMillis,
            actualTimeMillis = TimeUtils.nowMillis(),
            result = CaptureResult.SESSION_STOPPED_BY_USER,
            file = null,
            batteryPercent = BatteryUtils.batteryPercent(this),
            freeSpaceBytes = StorageUtils.freeSpaceBytes(storageManager.sessionDirectory(config))
        )
        val updated = config.copy(
            status = SessionStatus.STOPPED,
            nextCaptureTimeMillis = null,
            runningStartedTimeMillis = null,
            lastResult = CaptureResult.SESSION_STOPPED_BY_USER.name
        )
        repository.saveSession(updated)
        updateNotification(updated)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun slotAt(wallTime: Long): Slot {
        val remaining = wallTime - TimeUtils.nowMillis()
        return Slot(wallTime, SystemClock.elapsedRealtime() + remaining)
    }

    private fun queueCapture(config: SessionConfig, target: Slot) {
        val short = CaptureInterval.isShort(config.intervalMillis)
        if (!short && target.elapsedTime > SystemClock.elapsedRealtime()) {
            scheduler.schedule(target.wallTime)
            return
        }
        captureJob = serviceScope.launch {
            // An inexact alarm can miss several short slots even with the screen on.
            // During a distant start wait, follow device time without holding a wake lock.
            var slot = target
            val minute = CaptureInterval.MINUTES.unitMillis
            while (short && slot.elapsedTime - SystemClock.elapsedRealtime() > minute) {
                delay((slot.wallTime - TimeUtils.nowMillis() - minute).coerceAtMost(minute))
                slot = slotAt(target.wallTime)
            }
            val wakeLock = acquireCaptureWakeLock()
            try {
                delay(slot.elapsedTime - SystemClock.elapsedRealtime())
                if (repository.getSession() != config) return@launch
                // After a late start or a long sleep, skip expired slots rather than
                // taking a catch-up shot immediately before the next scheduled one.
                if (short && SystemClock.elapsedRealtime() - slot.elapsedTime >= config.intervalMillis) {
                    scheduleAfterAttempt(config, slot)
                } else {
                    performCapture(config, slot)
                }
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
            }
        }
    }

    private suspend fun performCapture(config: SessionConfig, slot: Slot) {
        val scheduledTimeMillis = slot.wallTime
        val short = CaptureInterval.isShort(config.intervalMillis)
        val now = TimeUtils.nowMillis()
        if (scheduledTimeMillis > config.endTimeMillis || now - config.endTimeMillis > config.intervalMillis) {
            completeSession(config, now)
            return
        }

        val runningConfig = config.copy(
            status = SessionStatus.RUNNING,
            nextCaptureTimeMillis = scheduledTimeMillis,
            runningStartedTimeMillis = now
        )
        repository.saveSession(runningConfig)
        updateNotification(runningConfig)

        val sessionDirectory = storageManager.sessionDirectory(runningConfig)
        val batteryPercent = BatteryUtils.batteryPercent(this)
        val freeSpaceBytes = StorageUtils.freeSpaceBytes(sessionDirectory)
        val actualTime = TimeUtils.nowMillis()

        if (batteryPercent < runningConfig.minBatteryPercent) {
            cameraCaptureManager.release()
            logger.append(
                config = runningConfig,
                scheduledTimeMillis = scheduledTimeMillis,
                actualTimeMillis = actualTime,
                result = CaptureResult.SKIPPED_LOW_BATTERY,
                file = null,
                batteryPercent = batteryPercent,
                freeSpaceBytes = freeSpaceBytes
            )
            val afterSkip = runningConfig.copy(
                runningStartedTimeMillis = null,
                lastResult = CaptureResult.SKIPPED_LOW_BATTERY.name
            )
            scheduleAfterAttempt(afterSkip, slot)
            return
        }

        if (freeSpaceBytes < runningConfig.minFreeSpaceBytes) {
            logger.append(
                config = runningConfig,
                scheduledTimeMillis = scheduledTimeMillis,
                actualTimeMillis = actualTime,
                result = CaptureResult.SKIPPED_LOW_STORAGE,
                file = null,
                batteryPercent = batteryPercent,
                freeSpaceBytes = freeSpaceBytes
            )
            val updated = runningConfig.copy(
                status = SessionStatus.ERROR,
                nextCaptureTimeMillis = null,
                runningStartedTimeMillis = null,
                lastResult = CaptureResult.SKIPPED_LOW_STORAGE.name
            )
            repository.saveSession(updated)
            cancelPending()
            updateNotification(updated)
            stopSelf()
            return
        }

        val target = storageManager.imageTarget(runningConfig, actualTime)
        val outcome = withTimeoutOrNull(CAPTURE_TIMEOUT_MILLIS) {
            cameraCaptureManager.capture(target, runningConfig.jpegQuality, keepBound = short)
        } ?: CameraCaptureOutcome(
            result = CaptureResult.FAILED_CAPTURE,
            file = target.file,
            errorType = "CaptureTimeout",
            errorMessage = "Capture did not finish within ${CAPTURE_TIMEOUT_MILLIS / 1000} seconds"
        )
        if (repository.getSession() != runningConfig) return
        val freeSpaceAfterCapture = withContext(Dispatchers.IO) {
            val freeSpace = StorageUtils.freeSpaceBytes(sessionDirectory)
            logger.append(
                config = runningConfig,
                scheduledTimeMillis = scheduledTimeMillis,
                actualTimeMillis = actualTime,
                result = outcome.result,
                file = if (outcome.result == CaptureResult.SUCCESS) outcome.file else null,
                batteryPercent = batteryPercent,
                freeSpaceBytes = freeSpace,
                errorType = outcome.errorType,
                errorMessage = outcome.errorMessage
            )
            freeSpace
        }
        if (repository.getSession() != runningConfig) return

        val cameraFailures = if (outcome.result == CaptureResult.FAILED_CAMERA_INIT) {
            runningConfig.consecutiveCameraFailures + 1
        } else {
            0
        }

        val capturedCount = if (outcome.result == CaptureResult.SUCCESS) {
            runningConfig.capturedCount + 1
        } else {
            runningConfig.capturedCount
        }

        val shouldStopForSaveFailure =
            outcome.result == CaptureResult.FAILED_SAVE && freeSpaceAfterCapture < runningConfig.minFreeSpaceBytes
        val shouldStopForCameraFailure = cameraFailures >= MAX_CAMERA_FAILURES

        val updated = runningConfig.copy(
            capturedCount = capturedCount,
            lastCaptureTimeMillis = actualTime,
            lastResult = outcome.result.name,
            runningStartedTimeMillis = null,
            consecutiveCameraFailures = cameraFailures
        )

        if (shouldStopForSaveFailure || shouldStopForCameraFailure) {
            val stopped = updated.copy(
                status = SessionStatus.ERROR,
                nextCaptureTimeMillis = null,
                runningStartedTimeMillis = null
            )
            repository.saveSession(stopped)
            cancelPending()
            updateNotification(stopped)
            stopSelf()
            return
        }

        scheduleAfterAttempt(updated, slot)
    }

    private fun scheduleAfterAttempt(config: SessionConfig, previous: Slot) {
        val now = TimeUtils.nowMillis()
        val next = if (CaptureInterval.isShort(config.intervalMillis)) {
            SessionMath.nextShortSlot(previous, config.intervalMillis, SystemClock.elapsedRealtime(), now)
        } else {
            slotAt(SessionMath.nextScheduledAfter(previous.wallTime, config.intervalMillis, now))
        }
        if (next.wallTime > config.endTimeMillis) {
            completeSession(config, now)
            return
        }

        val updated = config.copy(
            status = SessionStatus.WAITING,
            nextCaptureTimeMillis = next.wallTime,
            runningStartedTimeMillis = null
        )
        repository.saveSession(updated)
        queueCapture(updated, next)
        updateNotification(updated)
    }

    private fun completeSession(config: SessionConfig, actualTimeMillis: Long) {
        cancelPending()
        logger.append(
            config = config,
            scheduledTimeMillis = config.nextCaptureTimeMillis,
            actualTimeMillis = actualTimeMillis,
            result = CaptureResult.SESSION_COMPLETED,
            file = null,
            batteryPercent = BatteryUtils.batteryPercent(this),
            freeSpaceBytes = StorageUtils.freeSpaceBytes(storageManager.sessionDirectory(config))
        )
        val updated = config.copy(
            status = SessionStatus.COMPLETED,
            nextCaptureTimeMillis = null,
            runningStartedTimeMillis = null,
            lastResult = CaptureResult.SESSION_COMPLETED.name
        )
        repository.saveSession(updated)
        updateNotification(updated)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.app_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        notificationManager().createNotificationChannel(channel)
    }

    private fun startForegroundSafely(config: SessionConfig?) {
        val notification = buildNotification(config)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(config: SessionConfig?) {
        notificationManager().notify(NOTIFICATION_ID, buildNotification(config))
    }

    private fun buildNotification(config: SessionConfig?): Notification {
        val status = config?.status ?: SessionStatus.NOT_CONFIGURED
        val text = if (config == null) {
            getString(R.string.notification_no_session)
        } else {
            getString(
                R.string.notification_status_text,
                TimeUtils.formatDisplay(config.nextCaptureTimeMillis, CaptureInterval.isShort(config.intervalMillis)),
                config.capturedCount
            )
        }

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_camera)
            .setContentTitle(getString(R.string.notification_title, statusLabel(status)))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(status == SessionStatus.WAITING || status == SessionStatus.RUNNING)
            .setContentIntent(activityPendingIntent())
            .addAction(
                Notification.Action.Builder(
                    R.drawable.ic_pause,
                    getString(R.string.button_pause),
                    servicePendingIntent(ACTION_PAUSE, REQUEST_PAUSE)
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    R.drawable.ic_stop,
                    getString(R.string.button_stop),
                    servicePendingIntent(ACTION_STOP, REQUEST_STOP)
                ).build()
            )
            .build()
    }

    private fun statusLabel(status: SessionStatus): String {
        return when (status) {
            SessionStatus.NOT_CONFIGURED -> getString(R.string.status_not_configured)
            SessionStatus.WAITING -> getString(R.string.status_waiting)
            SessionStatus.RUNNING -> getString(R.string.status_running)
            SessionStatus.PAUSED -> getString(R.string.status_paused)
            SessionStatus.COMPLETED -> getString(R.string.status_completed)
            SessionStatus.ERROR -> getString(R.string.status_error)
            SessionStatus.STOPPED -> getString(R.string.status_stopped)
        }
    }

    private fun activityPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
        return PendingIntent.getActivity(
            this,
            REQUEST_OPEN_APP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, CaptureForegroundService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notificationManager(): NotificationManager = getSystemService(NotificationManager::class.java)

    private fun acquireCaptureWakeLock(): PowerManager.WakeLock {
        val powerManager = getSystemService(PowerManager::class.java)
        return powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:capture").apply {
            acquire(CAPTURE_WAKE_LOCK_TIMEOUT_MILLIS)
        }
    }

    companion object {
        const val ACTION_START = "com.example.longintervalcamera.action.START"
        const val ACTION_CAPTURE = "com.example.longintervalcamera.action.CAPTURE"
        const val ACTION_PAUSE = "com.example.longintervalcamera.action.PAUSE"
        const val ACTION_RESUME = "com.example.longintervalcamera.action.RESUME"
        const val ACTION_STOP = "com.example.longintervalcamera.action.STOP"

        private const val CHANNEL_ID = "capture_session"
        private const val NOTIFICATION_ID = 40_001
        private const val REQUEST_OPEN_APP = 40_010
        private const val REQUEST_PAUSE = 40_011
        private const val REQUEST_STOP = 40_012
        private const val MAX_CAMERA_FAILURES = 3
        private const val CAPTURE_WAKE_LOCK_TIMEOUT_MILLIS = 3L * 60L * 1000L
        private const val CAPTURE_TIMEOUT_MILLIS = 120L * 1000L

        fun start(context: Context) {
            context.startServiceIntent(ACTION_START)
        }

        fun resume(context: Context) {
            context.startServiceIntent(ACTION_RESUME)
        }

        fun stop(context: Context) {
            context.startServiceIntent(ACTION_STOP)
        }

        fun pause(context: Context) {
            context.startServiceIntent(ACTION_PAUSE)
        }

        private fun Context.startServiceIntent(action: String) {
            val intent = Intent(this, CaptureForegroundService::class.java).apply { this.action = action }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }
}
