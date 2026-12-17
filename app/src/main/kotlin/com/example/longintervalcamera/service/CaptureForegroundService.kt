package com.example.longintervalcamera.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import com.example.longintervalcamera.camera.CameraCaptureOutcome
import com.example.longintervalcamera.camera.CameraCaptureManager
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionRepository
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.logging.CaptureLogger
import com.example.longintervalcamera.notification.SessionNotifier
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
    private lateinit var notifier: SessionNotifier
    private var captureJob: Job? = null

    // The attempt whose photo has been requested but not recorded yet.
    private var shotJob: Job? = null
    private var endJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        repository = SessionRepository(this)
        scheduler = CaptureAlarmScheduler(this)
        storageManager = ImageStorageManager(this)
        logger = CaptureLogger(storageManager)
        cameraCaptureManager = CameraCaptureManager(this)
        notifier = SessionNotifier(this)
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
        if (action == ACTION_START || action == ACTION_RESUME) notifier.clearAlert()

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
            // A stop that is already waiting for the last photo must not turn into a pause.
            ACTION_PAUSE -> if (endJob?.isActive != true) afterCurrentShot(::handlePause)
            ACTION_RESUME -> if (current.status == SessionStatus.PAUSED) handleResume(current)
            ACTION_STOP -> afterCurrentShot(::handleStopByUser)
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
            lastResult = SessionConfig.RESULT_RESUMED
        )
        repository.saveSession(updated)
        queueCapture(updated, slotAt(next))
        notifier.updateOngoing(updated)
    }

    private fun cancelPending() {
        scheduler.cancel()
        captureJob?.cancel()
        captureJob = null
        cameraCaptureManager.release()
    }

    /** Runs [end] once a photo that is already being taken has been counted and logged. */
    private fun afterCurrentShot(end: () -> Unit) {
        endJob?.cancel()
        val shot = shotJob?.takeIf { it.isActive }
        if (shot == null) {
            end()
            return
        }
        endJob = serviceScope.launch {
            withTimeoutOrNull(SHOT_GRACE_MILLIS) { shot.join() }
            end()
        }
    }

    private fun handlePause() {
        // The photo it waited for may have been the last one of the session.
        val config = repository.getSession()?.takeIf { it.status.isUnfinished } ?: return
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
        notifier.updateOngoing(updated)
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    private fun handleStopByUser() {
        val config = repository.getSession()?.takeIf { it.status.isUnfinished } ?: return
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
        notifier.updateOngoing(runningConfig)

        val sessionDirectory = storageManager.sessionDirectory(runningConfig)
        val batteryPercent = BatteryUtils.batteryPercent(this)
        val freeSpaceBytes = StorageUtils.freeSpaceBytes(sessionDirectory)
        var actualTime = TimeUtils.nowMillis()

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
                lastResult = CaptureResult.SKIPPED_LOW_BATTERY.name,
                missedCount = runningConfig.missedCount + 1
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
                lastResult = CaptureResult.SKIPPED_LOW_STORAGE.name,
                missedCount = runningConfig.missedCount + 1
            )
            finishWithAlert(updated)
            return
        }

        val outcome = withTimeoutOrNull(CAPTURE_TIMEOUT_MILLIS) {
            cameraCaptureManager.capture(
                createTarget = {
                    // Preparing the camera takes a moment, so the time is read again for the photo.
                    actualTime = TimeUtils.nowMillis()
                    storageManager.imageTarget(runningConfig, actualTime)
                },
                jpegQuality = runningConfig.jpegQuality,
                keepBound = short,
                onRequested = { shotJob = captureJob }
            )
        } ?: CameraCaptureOutcome(
            result = CaptureResult.FAILED_CAPTURE,
            file = null,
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
            consecutiveCameraFailures = cameraFailures,
            missedCount = runningConfig.missedCount + if (outcome.result.isMissedCapture) 1 else 0
        )

        if (shouldStopForSaveFailure || shouldStopForCameraFailure) {
            val stopped = updated.copy(
                status = SessionStatus.ERROR,
                nextCaptureTimeMillis = null,
                runningStartedTimeMillis = null
            )
            finishWithAlert(stopped)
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
        notifier.updateOngoing(updated)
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
        finishWithAlert(updated)
    }

    private fun finishWithAlert(config: SessionConfig) {
        repository.saveSession(config)
        cancelPending()
        stopForeground(STOP_FOREGROUND_REMOVE)
        notifier.showEnding(config)
        stopSelf()
    }

    private fun startForegroundSafely(config: SessionConfig) {
        val notification = notifier.ongoing(config)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                SessionNotifier.ONGOING_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
        } else {
            startForeground(SessionNotifier.ONGOING_ID, notification)
        }
    }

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

        private const val MAX_CAMERA_FAILURES = 3
        private const val CAPTURE_WAKE_LOCK_TIMEOUT_MILLIS = 3L * 60L * 1000L
        private const val SHOT_GRACE_MILLIS = 10L * 1000L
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
