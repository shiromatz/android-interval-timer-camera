package com.example.longintervalcamera

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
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
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionRepository
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.logging.CaptureLogger
import com.example.longintervalcamera.scheduler.CaptureAlarmScheduler
import com.example.longintervalcamera.service.CaptureForegroundService
import com.example.longintervalcamera.storage.ImageStorageManager
import com.example.longintervalcamera.storage.StoredFile
import com.example.longintervalcamera.ui.ActivePanel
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        if (!hasRequiredPermissions()) {
            showPermissionGuidance()
            return
        }
        when (action) {
            PendingAction.START -> startClicked()
            PendingAction.RESUME -> resumeClicked()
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
        setup = SetupPanel(this, storageManager, onShowImages = ::openSaveFolder, onShowLog = ::showLogDialog)
        active = ActivePanel(
            activity = this,
            storageManager = storageManager,
            images = images,
            onPause = {
                CaptureForegroundService.pause(this)
                refresh()
            },
            onShowImages = ::openSaveFolder,
            onShowLog = ::showLogDialog,
            onStop = ::confirmStop,
            onOpenImage = ::openImageFile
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
        val captures = SessionMath.estimateRemainingCaptures(
            config.startTimeMillis,
            config.endTimeMillis,
            config.intervalMillis,
            TimeUtils.nowMillis()
        )
        val summary = getString(
            R.string.start_session_message,
            TimeUtils.formatDisplay(config.startTimeMillis),
            TimeUtils.formatDisplay(config.endTimeMillis),
            Formats.interval(this, config.intervalMillis),
            captures
        )
        val message = if (CaptureInterval.isShort(config.intervalMillis)) {
            val warning = if (config.intervalMillis == CaptureInterval.SECONDS.unitMillis) {
                R.string.one_second_warning
            } else {
                R.string.short_interval_warning
            }
            val size = Formats.bytes(setup.estimatedBytes(captures))
            summary + "\n\n" + getString(R.string.short_interval_notice, size, getString(warning))
        } else {
            summary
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
            result = CaptureResult.FAILED_CAPTURE,
            file = null,
            batteryPercent = battery,
            freeSpaceBytes = freeSpace,
            errorType = "StaleRunningRecovery",
            errorMessage = "Recovered a capture that stayed RUNNING past its timeout"
        )

        val next = SessionMath.nextScheduledAfter(scheduled, config.intervalMillis, now)
        val recovered = if (now > config.endTimeMillis || next > config.endTimeMillis) {
            logger.append(
                config = config,
                scheduledTimeMillis = config.nextCaptureTimeMillis,
                actualTimeMillis = now,
                result = CaptureResult.SESSION_COMPLETED,
                file = null,
                batteryPercent = battery,
                freeSpaceBytes = freeSpace,
                errorType = "StaleRunningRecovery",
                errorMessage = "Session end time had passed during recovery"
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
            val canResume = !CaptureInterval.isShort(config.intervalMillis) || hasRequiredPermissions()
            config.copy(
                status = if (canResume) SessionStatus.WAITING else SessionStatus.PAUSED,
                nextCaptureTimeMillis = next,
                runningStartedTimeMillis = null,
                lastResult = CaptureResult.FAILED_CAPTURE.name,
                missedCount = config.missedCount + 1
            )
        }

        repository.saveSession(recovered)
        if (recovered.status == SessionStatus.WAITING) {
            if (CaptureInterval.isShort(recovered.intervalMillis)) {
                CaptureForegroundService.start(this)
            } else {
                CaptureAlarmScheduler(this).schedule(next)
            }
        }
        return recovered
    }

    private fun showLogDialog() {
        val config = repository.getSession()
        val logText = config?.let { logger.readTail(it, LOG_DIALOG_MAX_ROWS + 1) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        if (logText == null) {
            container.addView(TextView(this).apply {
                text = getString(R.string.no_log)
                textSize = 15f
            })
        } else {
            val rows = logText.lines()
                .filter { it.isNotBlank() && !it.startsWith("session_id,") }
                .takeLast(LOG_DIALOG_MAX_ROWS)
                .mapNotNull { parseCsvLine(it) }

            if (rows.isEmpty()) {
                container.addView(TextView(this).apply {
                    text = getString(R.string.no_log)
                    textSize = 15f
                })
            } else {
                rows.forEachIndexed { index, columns ->
                    if (columns.size >= 9) {
                        container.addView(logRowView(index + 1, columns))
                    }
                }
            }
        }

        val scroll = ScrollView(this).apply { addView(container) }
        AlertDialog.Builder(this)
            .setTitle("capture_log.csv")
            .setView(scroll)
            .setPositiveButton(getString(R.string.button_close), null)
            .show()
    }

    private fun openSaveFolder() {
        val session = repository.getSession() ?: return
        val directory = storageManager.sessionDirectory(session)
        startActivity(
            Intent(this, FolderActivity::class.java).putExtra(FolderActivity.EXTRA_DIRECTORY, directory.absolutePath)
        )
    }

    private fun openImageFile(storedFile: StoredFile) {
        val uri: Uri = storedFile.uri
            ?: FileProvider.getUriForFile(this, "$packageName.fileprovider", storedFile.file)
        val photosIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "image/jpeg")
            setPackage(GOOGLE_PHOTOS_PACKAGE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        grantUriPermission(GOOGLE_PHOTOS_PACKAGE, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching {
            startActivity(photosIntent)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "image/jpeg")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                startActivity(fallback)
            }.onFailure {
                Toast.makeText(this, getString(R.string.no_image_app), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun logRowView(index: Int, columns: List<String>): View {
        val fileName = columns[4].substringAfterLast('/').ifBlank { "-" }
        val error = listOf(columns[7], columns[8]).filter { it.isNotBlank() }.joinToString(": ")
        val body = buildString {
            appendLine("${index}. ${SessionText.result(this@MainActivity, columns[3])}")
            appendLine(getString(R.string.log_row_scheduled, columns[1]))
            appendLine(getString(R.string.log_row_actual, columns[2]))
            appendLine(getString(R.string.log_row_image, fileName))
            appendLine(getString(R.string.log_row_battery_storage, columns[5].ifBlank { "-" }, Formats.bytes(columns[6].toLongOrNull() ?: 0L)))
            if (error.isNotBlank()) append(getString(R.string.log_row_error, error))
        }

        return TextView(this).apply {
            text = body.trimEnd()
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(10), 0, dp(10))
        }
    }

    private fun parseCsvLine(line: String): List<String>? {
        val values = mutableListOf<String>()
        val current = StringBuilder()
        var index = 0
        var inQuotes = false
        while (index < line.length) {
            val char = line[index]
            when {
                char == '"' && inQuotes && index + 1 < line.length && line[index + 1] == '"' -> {
                    current.append('"')
                    index++
                }
                char == '"' -> inQuotes = !inQuotes
                char == ',' && !inQuotes -> {
                    values.add(current.toString())
                    current.clear()
                }
                else -> current.append(char)
            }
            index++
        }
        values.add(current.toString())
        return values.takeIf { it.size >= 9 }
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

    private enum class PendingAction { NONE, START, RESUME }

    companion object {
        private const val KEY_PENDING_ACTION = "pending_action"
        private const val REQUEST_PERMISSIONS = 9001
        private const val ACTIVE_REFRESH_MILLIS = 1_000L
        private const val SETUP_REFRESH_MILLIS = 3_000L
        private const val STALE_RUNNING_TIMEOUT_MILLIS = 3L * 60L * 1000L
        private const val LOG_DIALOG_MAX_ROWS = 100
        private const val GOOGLE_PHOTOS_PACKAGE = "com.google.android.apps.photos"
    }
}
