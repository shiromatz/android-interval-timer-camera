package com.example.longintervalcamera

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import com.example.longintervalcamera.data.CaptureLocks
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.data.EndCondition
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionRepository
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.logging.CaptureLogger
import com.example.longintervalcamera.notification.SessionNotifier
import com.example.longintervalcamera.scheduler.CaptureAlarmScheduler
import com.example.longintervalcamera.service.CaptureForegroundService
import com.example.longintervalcamera.storage.ImageStorageManager
import com.example.longintervalcamera.ui.ActivePanel
import com.example.longintervalcamera.ui.AppTheme
import com.example.longintervalcamera.ui.FileIntents
import com.example.longintervalcamera.ui.Formats
import com.example.longintervalcamera.ui.ImageLoader
import com.example.longintervalcamera.ui.OptionsPanel
import com.example.longintervalcamera.ui.SessionText
import com.example.longintervalcamera.ui.SetupPanel
import com.example.longintervalcamera.ui.column
import com.example.longintervalcamera.ui.dp
import com.example.longintervalcamera.ui.heading
import com.example.longintervalcamera.ui.iconButton
import com.example.longintervalcamera.ui.showIf
import com.example.longintervalcamera.ui.systemBarInsets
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
    private lateinit var options: OptionsPanel
    private lateinit var optionsScreen: View

    private val handler = Handler(Looper.getMainLooper())
    private var pendingAction = PendingAction.NONE
    private var showingActive: Boolean? = null
    private var showingOptions = false
    private var backCallback: OnBackInvokedCallback? = null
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
            showingOptions = it.getBoolean(KEY_OPTIONS)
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
        // A session may finish while this activity is gone. Its locks belong only to the saved session.
        setup.save(outState, includeLocks = showingActive != true)
        outState.putInt(KEY_PENDING_ACTION, pendingAction.ordinal)
        outState.putBoolean(KEY_OPTIONS, showingOptions)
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
        options = OptionsPanel(this) { setup.onFormChanged() }
        setup = SetupPanel(
            activity = this,
            storageManager = storageManager,
            options = options,
            onOpenOptions = { showOptions(true) },
            onTestShot = ::testShotClicked,
            onShowImages = ::openSaveFolder,
            onStart = ::startClicked,
            onEditorChanged = ::updateBackHandling
        )
        active = ActivePanel(
            activity = this,
            storageManager = storageManager,
            images = images,
            onPause = {
                CaptureForegroundService.pause(this)
                refresh()
            },
            onResume = ::resumeClicked,
            onBlackout = ::openBlackout,
            onShowImages = ::openSaveFolder,
            onShowLog = ::openLog,
            onStop = ::confirmStop,
            onOpenImage = { FileIntents.openImage(this, it) }
        )
        val optionsHeader = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(getColor(R.color.header))
            addView(iconButton(R.drawable.ic_back, R.string.button_back) { showOptions(false) }, dp(48), dp(48))
            addView(heading(getString(R.string.options_title)))
        }
        val optionsScroll = ScrollView(this).apply {
            defaultFocusHighlightEnabled = false
            addView(options.view)
        }
        optionsScreen = column().apply {
            setBackgroundColor(getColor(R.color.background))
            isSaveFromParentEnabled = false
            visibility = View.GONE
            addView(optionsHeader)
            addView(optionsScroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        // Screens colour the area behind the system bars themselves, so each one gets the insets.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        return FrameLayout(this).apply {
            listOf(setup.view, active.view, optionsScreen).forEach { addView(it, MATCH_PARENT, MATCH_PARENT) }
            active.view.visibility = View.GONE
            ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
                val area = systemBarInsets(insets)
                setup.applyInsets(area)
                active.applyInsets(area)
                optionsHeader.setPadding(dp(8) + area.left, dp(8) + area.top, dp(24) + area.right, dp(8))
                optionsScroll.setPadding(area.left, 0, area.right, area.bottom)
                insets
            }
        }
    }

    private fun refresh() {
        val session = recoverStaleRunningSession(repository.getSession())
        val unfinished = session?.status?.isUnfinished == true
        if (showingActive != unfinished) {
            // Once a session ends, the form is for the next one.
            if (showingActive == true) setup.applyDefaults(session)
            showingActive = unfinished
            if (unfinished) showingOptions = false
            showScreen()
        }
        if (session != null && unfinished) active.refresh(session) else setup.refresh(session)
        if (showingOptions) options.refresh()
    }

    private fun showOptions(show: Boolean) {
        if (!show) {
            currentFocus?.clearFocus()
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(optionsScreen.windowToken, 0)
        }
        showingOptions = show
        if (show) options.refresh()
        showScreen()
    }

    private fun showScreen() {
        val session = showingActive == true
        setup.view.showIf(!session && !showingOptions)
        optionsScreen.showIf(!session && showingOptions)
        active.view.showIf(session)
        // The session screen is black even in the light theme.
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !session && !night
            isAppearanceLightNavigationBars = !session && !night
        }
        updateBackHandling()
    }

    private fun hasInnerScreen() = showingActive != true && (showingOptions || setup.isEditing)

    private fun closeInnerScreen() = if (showingOptions) showOptions(false) else setup.closeEditor()

    // Registered only while something can be closed, so that going back otherwise leaves the app as usual.
    private fun updateBackHandling() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val needed = hasInnerScreen()
        val current = backCallback
        if (needed && current == null) {
            backCallback = OnBackInvokedCallback { closeInnerScreen() }.also {
                onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it)
            }
        } else if (!needed && current != null) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(current)
            backCallback = null
        }
    }

    @Deprecated("Used before Android 16; newer versions call the registered callback")
    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (hasInnerScreen()) closeInnerScreen() else super.onBackPressed()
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
        val message = buildString {
            append(setup.summary())
            append("\n\n" + getString(R.string.start_session_message))
            if (config.endCondition is EndCondition.Count) append("\n" + getString(R.string.count_delay_note))
            if (CaptureInterval.isShort(config.intervalMillis)) {
                val warning = if (config.intervalMillis == 1_000L) R.string.one_second_warning else R.string.short_interval_warning
                append("\n\n" + getString(R.string.short_interval_notice, getString(warning)))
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
        if (requestCode != REQUEST_TEST_SHOT || resultCode != RESULT_OK || data == null) return
        val bytes = data.getLongExtra(TestShotActivity.EXTRA_BYTES, 0L)
        if (data.hasExtra(TestShotActivity.EXTRA_LOCKS)) {
            setup.onTestShotTaken(bytes, CaptureLocks.decode(data.getStringExtra(TestShotActivity.EXTRA_LOCKS)))
        } else {
            setup.onTestShotTaken(bytes)
        }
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
        private const val KEY_OPTIONS = "showing_options"
        private const val REQUEST_PERMISSIONS = 9001
        private const val REQUEST_TEST_SHOT = 9002
        private const val ACTIVE_REFRESH_MILLIS = 1_000L
        private const val SETUP_REFRESH_MILLIS = 3_000L
        private const val STALE_RUNNING_TIMEOUT_MILLIS = 3L * 60L * 1000L
    }
}
