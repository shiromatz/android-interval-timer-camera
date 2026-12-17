package com.example.longintervalcamera

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionRepository
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.logging.CaptureLogger
import com.example.longintervalcamera.notification.SessionNotifier
import com.example.longintervalcamera.scheduler.CaptureAlarmScheduler
import com.example.longintervalcamera.service.CaptureForegroundService
import com.example.longintervalcamera.storage.ImageStorageManager
import com.example.longintervalcamera.ui.AppTheme
import com.example.longintervalcamera.ui.ActivePanel
import com.example.longintervalcamera.ui.FileIntents
import com.example.longintervalcamera.ui.Formats
import com.example.longintervalcamera.ui.ImageLoader
import com.example.longintervalcamera.ui.SessionText
import com.example.longintervalcamera.ui.SetupPanel
import com.example.longintervalcamera.ui.column
import com.example.longintervalcamera.ui.dp
import com.example.longintervalcamera.ui.padForSystemBars
import com.example.longintervalcamera.ui.primaryButton
import com.example.longintervalcamera.ui.showIf
import com.example.longintervalcamera.util.BatteryUtils
import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.SessionMath
import com.example.longintervalcamera.util.StorageUtils
import com.example.longintervalcamera.util.TimeUtils

/** Switches between setting up a session and watching the one in progress. */
class MainActivity : android.app.Activity() {
    private lateinit var repository: SessionRepository
    private lateinit var storageManager: ImageStorageManager
    private lateinit var logger: CaptureLogger
    private lateinit var images: ImageLoader
    private lateinit var setup: SetupPanel
    private lateinit var active: ActivePanel
    private lateinit var scroll: ScrollView
    private lateinit var startButton: Button
    private lateinit var resumeButton: Button
    private lateinit var blackoutButton: Button

    private val handler = Handler(Looper.getMainLooper())
    private var pendingAction = PendingAction.NONE
    private var showingActive: Boolean? = null
    private val refreshRunnable = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, if (showingActive == true) ACTIVE_REFRESH_MILLIS else SETUP_REFRESH_MILLIS)
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppTheme.attach(this, newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppTheme.sync(this)
        repository = SessionRepository(this)
        storageManager = ImageStorageManager(this)
        logger = CaptureLogger(storageManager)
        images = ImageLoader(this)
        setContentView(buildContent())
        setup.applyDefaults(repository.getSession())
        savedInstanceState?.let {
            setup.restore(it)
            pendingAction = PendingAction.entries[it.getInt(KEY_PENDING_ACTION)]
        }
        maybeShowBatteryGuidance()
    }

    override fun onResume() {
        super.onResume()
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        images.close()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        setup.save(outState)
        outState.putInt(KEY_PENDING_ACTION, pendingAction.ordinal)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_PERMISSIONS) return
        val action = pendingAction
        pendingAction = PendingAction.NONE
        val granted = if (action == PendingAction.TEST_SHOT) {
            checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        } else {
            hasRequiredPermissions()
        }
        if (!granted) {
            showPermissionGuidance()
            return
        }
        when (action) {
            PendingAction.START -> startClicked()
            PendingAction.RESUME -> resumeClicked()
            PendingAction.TEST_SHOT -> testShotClicked()
            PendingAction.NONE -> Unit
        }
    }

    // Android stops showing its own prompt after repeated refusals, so offer the way out.
    private fun showPermissionGuidance() {
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.permission_required))
            .setPositiveButton(getString(R.string.button_open_app_settings)) { _, _ ->
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                )
            }
            .setNegativeButton(getString(R.string.button_cancel), null)
            .show()
    }

    private fun buildContent(): View {
        setup = SetupPanel(
            activity = this,
            storageManager = storageManager,
            onTestShot = ::testShotClicked,
            onShowImages = ::openSaveFolder,
            onShowLog = ::openLog
        )
        active = ActivePanel(
            activity = this,
            storageManager = storageManager,
            images = images,
            onPause = {
                CaptureForegroundService.pause(this)
                refresh()
            },
            onShowImages = ::openSaveFolder,
            onShowLog = ::openLog,
            onStop = ::confirmStop,
            onOpenImage = { FileIntents.openImage(this, it) }
        )
        startButton = primaryButton(getString(R.string.button_start_capture), ::startClicked)
        resumeButton = primaryButton(getString(R.string.button_resume), ::resumeClicked)
        blackoutButton = primaryButton(getString(R.string.button_blackout_display), ::openBlackout)

        val body = column().apply {
            setPadding(dp(16), 0, dp(16), dp(16))
            addView(setup.view)
            addView(active.view)
        }
        scroll = ScrollView(this).apply { addView(body) }
        val footer = column().apply {
            setPadding(dp(16), dp(4), dp(16), dp(8))
            addView(startButton)
            addView(resumeButton)
            addView(blackoutButton)
        }
        return column().apply {
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(footer)
            padForSystemBars()
        }
    }

    private fun refresh() {
        val session = recoverStaleRunningSession(repository.getSession())
        val unfinished = session?.status?.isUnfinished == true
        if (showingActive != unfinished) {
            // Once a session ends, the form is for the next one.
            if (showingActive == true) setup.applyDefaults(session)
            showingActive = unfinished
            setup.view.showIf(!unfinished)
            active.view.showIf(unfinished)
            scroll.scrollTo(0, 0)
        }
        if (session != null && unfinished) active.refresh(session) else setup.refresh(session)

        val paused = session?.status == SessionStatus.PAUSED
        startButton.showIf(!unfinished)
        resumeButton.showIf(unfinished && paused)
        blackoutButton.showIf(unfinished && !paused)
    }

    private fun startClicked() {
        val config = setup.buildConfig() ?: return
        if (!hasRequiredPermissions()) {
            pendingAction = PendingAction.START
            requestPermissions(requiredPermissions(), REQUEST_PERMISSIONS)
            return
        }
        confirmStart(config)
    }

    private fun confirmStart(config: SessionConfig) {
        val estimate = SessionText.estimate(
            this, config.endCondition, config.startTimeMillis, config.intervalMillis,
            TimeUtils.nowMillis(), setup.bytesPerImage
        )
        val summary = getString(
            R.string.start_session_message, Formats.interval(this, config.intervalMillis),
            estimate.summary, estimate.schedule
        )
        val message = buildString {
            append(summary)
            if (estimate.totalBytes == null) append("\n\n" + getString(R.string.manual_notice))
            if (CaptureInterval.isShort(config.intervalMillis)) {
                val warning = if (config.intervalMillis == 1_000L) R.string.one_second_warning else R.string.short_interval_warning
                append("\n\n" + getString(R.string.short_interval_notice, getString(warning), Formats.bytes(setup.bytesPerImage)))
            }
        }

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.start_session_title))
            .setMessage(message)
            .setPositiveButton(getString(R.string.button_start)) { _, _ ->
                // Rebuilt so that "now" means the moment of confirmation.
                val confirmed = setup.buildConfig() ?: return@setPositiveButton
                repository.saveSession(confirmed)
                CaptureForegroundService.start(this)
                if (confirmed.blackoutModeEnabled) openBlackout()
                refresh()
            }
            .setNegativeButton(getString(R.string.button_cancel), null)
            .show()
    }

    private fun resumeClicked() {
        val session = repository.getSession()?.takeIf { it.status.isUnfinished } ?: return
        if (!hasRequiredPermissions()) {
            pendingAction = PendingAction.RESUME
            requestPermissions(requiredPermissions(), REQUEST_PERMISSIONS)
            return
        }
        CaptureForegroundService.resume(this)
        if (session.blackoutModeEnabled) openBlackout()
        refresh()
    }

    private fun openBlackout() = startActivity(Intent(this, BlackoutActivity::class.java))

    private fun confirmStop() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.stop_session_title))
            .setMessage(getString(R.string.stop_session_message))
            .setPositiveButton(getString(R.string.button_stop)) { _, _ ->
                CaptureForegroundService.stop(this)
                refresh()
            }
            .setNegativeButton(getString(R.string.button_cancel), null)
            .show()
    }

    private fun recoverStaleRunningSession(config: SessionConfig?): SessionConfig? {
        if (config?.status != SessionStatus.RUNNING) return config
        val scheduled = config.nextCaptureTimeMillis ?: return config
        val runningStarted = config.runningStartedTimeMillis ?: scheduled
        val now = TimeUtils.nowMillis()
        if (now - runningStarted <= STALE_RUNNING_TIMEOUT_MILLIS) return config

        val sessionDirectory = storageManager.sessionDirectory(config)
        val battery = BatteryUtils.batteryPercent(this)
        val freeSpace = StorageUtils.freeSpaceBytes(sessionDirectory)

        logger.append(
            config = config,
            scheduledTimeMillis = scheduled,
            actualTimeMillis = now,
            result = if (config.pendingFinalShot) CaptureResult.SESSION_PAUSED else CaptureResult.FAILED_CAPTURE,
            file = null,
            batteryPercent = battery,
            freeSpaceBytes = freeSpace,
            errorType = "StaleRunningRecovery",
            errorMessage = "Recovered a capture that stayed RUNNING past its timeout"
        )

        val next = SessionMath.nextScheduledAfter(scheduled, config.intervalMillis, now)
        val failed = config.afterAttempt(CaptureResult.FAILED_CAPTURE, scheduled, now)
        val recovered = if (config.targetReached || config.endCondition.excludes(next)) {
            logger.append(
                config = config,
                scheduledTimeMillis = config.nextCaptureTimeMillis,
                actualTimeMillis = now,
                result = CaptureResult.SESSION_COMPLETED,
                file = null,
                batteryPercent = battery,
                freeSpaceBytes = freeSpace,
                errorType = "StaleRunningRecovery",
                errorMessage = "Session ended during recovery"
            )
            config.copy(
                status = SessionStatus.COMPLETED,
                nextCaptureTimeMillis = null,
                runningStartedTimeMillis = null,
                lastResult = CaptureResult.SESSION_COMPLETED.name
            ).also {
                CaptureAlarmScheduler(this).cancel()
            }
        } else {
            when {
                config.pendingFinalShot -> config.paused(SessionConfig.RESULT_UNCERTAIN)
                failed.needsFailurePause(now) -> failed.paused(SessionConfig.RESULT_FAILURE_PAUSE)
                else -> {
                    val canResume = !CaptureInterval.isShort(config.intervalMillis) || hasRequiredPermissions()
                    failed.copy(
                        status = if (canResume) SessionStatus.WAITING else SessionStatus.PAUSED,
                        nextCaptureTimeMillis = next
                    )
                }
            }
        }

        repository.saveSession(recovered)
        if (recovered.status == SessionStatus.PAUSED && recovered.pauseWarning) {
            CaptureAlarmScheduler(this).cancel()
            SessionNotifier(this).showPauseAlert(recovered)
        }
        if (recovered.status == SessionStatus.WAITING) {
            if (CaptureInterval.isShort(recovered.intervalMillis)) {
                CaptureForegroundService.start(this)
            } else {
                CaptureAlarmScheduler(this).schedule(next)
            }
        }
        return recovered
    }

    private fun openSaveFolder() {
        val session = repository.getSession() ?: return
        startActivity(
            Intent(this, FolderActivity::class.java).putExtra(FolderActivity.EXTRA_SESSION_ID, session.sessionId)
        )
    }

    private fun openLog() {
        val session = repository.getSession() ?: return
        startActivity(LogActivity.intent(this, session.sessionId))
    }

    private fun testShotClicked() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pendingAction = PendingAction.TEST_SHOT
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_PERMISSIONS)
            return
        }
        startActivityForResult(TestShotActivity.intent(this, setup.jpegQuality), REQUEST_TEST_SHOT)
    }

    @Deprecated("The platform Activity has no other way to receive a result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_TEST_SHOT || resultCode != RESULT_OK) return
        setup.onTestShotTaken(data?.getLongExtra(TestShotActivity.EXTRA_BYTES, 0L) ?: 0L)
    }

    private fun maybeShowBatteryGuidance() {
        val prefs = getSharedPreferences("app_guidance", MODE_PRIVATE)
        if (prefs.getBoolean("battery_guidance_seen", false)) return
        prefs.edit().putBoolean("battery_guidance_seen", true).apply()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.battery_guidance_title))
            .setMessage(getString(R.string.battery_guidance_message))
            .setPositiveButton(getString(R.string.button_ok), null)
            .setNeutralButton(getString(R.string.button_open_power_settings)) { _, _ ->
                runCatching {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            .show()
    }

    private fun hasRequiredPermissions(): Boolean {
        return requiredPermissions().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    private fun requiredPermissions(): Array<String> {
        val permissions = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return permissions.toTypedArray()
    }

    private enum class PendingAction { NONE, START, RESUME, TEST_SHOT }

    companion object {
        private const val KEY_PENDING_ACTION = "pending_action"
        private const val REQUEST_PERMISSIONS = 9001
        private const val REQUEST_TEST_SHOT = 9002
        private const val ACTIVE_REFRESH_MILLIS = 1_000L
        private const val SETUP_REFRESH_MILLIS = 3_000L
        private const val STALE_RUNNING_TIMEOUT_MILLIS = 3L * 60L * 1000L
    }
}
