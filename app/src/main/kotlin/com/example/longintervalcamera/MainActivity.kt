package com.example.longintervalcamera

import android.Manifest
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionRepository
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.logging.CaptureLogger
import com.example.longintervalcamera.scheduler.CaptureAlarmScheduler
import com.example.longintervalcamera.service.CaptureForegroundService
import com.example.longintervalcamera.storage.ImageStorageManager
import com.example.longintervalcamera.storage.StoredFile
import com.example.longintervalcamera.ui.SessionText
import com.example.longintervalcamera.util.BatteryUtils
import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.SessionMath
import com.example.longintervalcamera.util.StorageUtils
import com.example.longintervalcamera.util.TimeUtils
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class MainActivity : android.app.Activity() {
    private lateinit var repository: SessionRepository
    private lateinit var storageManager: ImageStorageManager
    private lateinit var logger: CaptureLogger
    private lateinit var statusText: TextView
    private lateinit var nextCaptureText: TextView
    private lateinit var countText: TextView
    private lateinit var lastCaptureText: TextView
    private lateinit var lastResultText: TextView
    private lateinit var pathText: TextView
    private lateinit var batteryText: TextView
    private lateinit var storageText: TextView
    private lateinit var startTimeEdit: EditText
    private lateinit var endTimeEdit: EditText
    private lateinit var intervalLabel: TextView
    private lateinit var intervalEdit: EditText
    private lateinit var intervalUnitSpinner: Spinner
    private lateinit var folderEdit: EditText
    private lateinit var jpegQualityEdit: EditText
    private lateinit var minBatteryEdit: EditText
    private lateinit var minFreeSpaceEdit: EditText
    private lateinit var blackoutCheck: CheckBox
    private lateinit var startButton: Button
    private lateinit var pauseButton: Button
    private lateinit var resumeButton: Button
    private lateinit var stopButton: Button
    private lateinit var blackoutButton: Button
    private lateinit var logButton: Button
    private lateinit var latestImageButton: Button
    private lateinit var openFolderButton: Button

    private val handler = Handler(Looper.getMainLooper())
    private val fieldErrors = mutableMapOf<EditText, TextView>()
    private var pendingAction = PendingAction.NONE
    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshStatus()
            handler.postDelayed(this, REFRESH_INTERVAL_MILLIS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = SessionRepository(this)
        storageManager = ImageStorageManager(this)
        logger = CaptureLogger(storageManager)
        setContentView(buildContent())
        initializeDefaults()
        savedInstanceState?.let { restoreForm(it) }
        maybeShowBatteryGuidance()
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        super.onPause()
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
            PendingAction.START -> validateAndConfirmStart()
            PendingAction.RESUME -> resumeSessionClicked()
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
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        root.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 21f
            setTypeface(typeface, Typeface.BOLD)
        })

        root.addView(TextView(this).apply {
            text = getString(R.string.app_subtitle)
            textSize = 13f
            setPadding(0, dp(1), 0, dp(8))
        })

        root.addView(sectionTitle(getString(R.string.section_settings)))
        val dateRow = horizontalRow()
        startTimeEdit = labeledEditColumn(dateRow, getString(R.string.label_start_datetime), inputType = InputType.TYPE_NULL, marginEnd = true)
        endTimeEdit = labeledEditColumn(dateRow, getString(R.string.label_end_datetime), inputType = InputType.TYPE_NULL)
        root.addView(dateRow)
        startTimeEdit.setOnClickListener { pickDateTime(startTimeEdit) }
        endTimeEdit.setOnClickListener { pickDateTime(endTimeEdit) }

        val intervalQualityRow = horizontalRow()
        val intervalColumn = fieldColumn(marginEnd = true, weight = 1.35f)
        val intervalRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        intervalEdit = EditText(this).apply {
            hint = getString(R.string.hint_interval)
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            applyCompactEditStyle()
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(40))
        }
        intervalUnitSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_item,
                resources.getStringArray(R.array.interval_units).toList()
            ).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            minimumHeight = 0
            dropDownWidth = dp(148)
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                setMargins(dp(6), 0, 0, 0)
            }
        }
        intervalRow.addView(intervalEdit)
        intervalRow.addView(intervalUnitSpinner)
        intervalLabel = label(getString(R.string.label_capture_interval))
        intervalColumn.addView(intervalLabel)
        intervalColumn.addView(intervalRow)
        intervalColumn.addView(errorText(intervalEdit))
        intervalQualityRow.addView(intervalColumn)
        jpegQualityEdit = labeledEditColumn(intervalQualityRow, getString(R.string.label_jpeg_quality), InputType.TYPE_CLASS_NUMBER)
        root.addView(intervalQualityRow)

        folderEdit = labeledEdit(root, getString(R.string.label_save_folder_name))
        val thresholdRow = horizontalRow()
        minBatteryEdit = labeledEditColumn(thresholdRow, getString(R.string.label_min_battery_percent), InputType.TYPE_CLASS_NUMBER, marginEnd = true)
        minFreeSpaceEdit = labeledEditColumn(
            thresholdRow,
            getString(R.string.label_min_free_space_gb),
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        root.addView(thresholdRow)
        blackoutCheck = CheckBox(this).apply {
            text = getString(R.string.label_blackout_mode)
            textSize = 15f
            minHeight = dp(36)
            minimumHeight = 0
            includeFontPadding = false
        }
        root.addView(blackoutCheck)

        root.addView(sectionTitle(getString(R.string.section_status)))
        statusRow(root).also { row ->
            statusText = statusCell(row, getString(R.string.label_current_status), marginEnd = true)
            nextCaptureText = statusCell(row, getString(R.string.label_next_capture))
        }
        statusRow(root).also { row ->
            countText = statusCell(row, getString(R.string.label_captured_count), marginEnd = true)
            lastCaptureText = statusCell(row, getString(R.string.label_last_capture))
        }
        statusRow(root).also { row ->
            lastResultText = statusCell(row, getString(R.string.label_last_result), marginEnd = true)
            batteryText = statusCell(row, getString(R.string.label_battery))
        }
        statusRow(root).also { row ->
            storageText = statusCell(row, getString(R.string.label_free_space), marginEnd = true)
            pathText = statusCell(row, getString(R.string.label_save_location), singleLine = true)
        }

        root.addView(sectionTitle(getString(R.string.section_actions)))
        startButton = button(getString(R.string.button_start_capture)) { startSessionClicked() }
        pauseButton = button(getString(R.string.button_pause)) { CaptureForegroundService.pause(this); refreshStatus() }
        resumeButton = button(getString(R.string.button_resume)) { resumeSessionClicked() }
        stopButton = button(getString(R.string.button_stop)) { confirmStop() }
        blackoutButton = button(getString(R.string.button_blackout_display)) { startActivity(Intent(this, BlackoutActivity::class.java)) }
        logButton = button(getString(R.string.button_show_log)) { showLogDialog() }
        latestImageButton = button(getString(R.string.button_open_latest_image)) { openLatestImage() }
        openFolderButton = button(getString(R.string.button_open_save_folder)) { openSaveFolder() }

        root.addView(buttonRow(startButton, blackoutButton))
        root.addView(buttonRow(pauseButton, resumeButton, stopButton))
        root.addView(buttonRow(logButton, latestImageButton))
        root.addView(buttonRow(openFolderButton))

        setupInputChangeListeners()

        return ScrollView(this).apply {
            clipToPadding = true
            addView(root)
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                view.setPadding(0, systemBars.top, 0, systemBars.bottom)
                insets
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArray(KEY_FORM_TEXTS, formEdits().map { it.text.toString() }.toTypedArray())
        outState.putInt(KEY_FORM_UNIT, intervalUnitSpinner.selectedItemPosition)
        outState.putBoolean(KEY_FORM_BLACKOUT, blackoutCheck.isChecked)
        outState.putInt(KEY_PENDING_ACTION, pendingAction.ordinal)
    }

    private fun restoreForm(state: Bundle) {
        pendingAction = PendingAction.entries[state.getInt(KEY_PENDING_ACTION)]
        val texts = state.getStringArray(KEY_FORM_TEXTS) ?: return
        formEdits().zip(texts).forEach { (edit, text) -> edit.setText(text) }
        intervalUnitSpinner.setSelection(state.getInt(KEY_FORM_UNIT))
        blackoutCheck.isChecked = state.getBoolean(KEY_FORM_BLACKOUT)
    }

    private fun formEdits() = listOf(
        startTimeEdit,
        endTimeEdit,
        intervalEdit,
        folderEdit,
        jpegQualityEdit,
        minBatteryEdit,
        minFreeSpaceEdit
    )

    private fun initializeDefaults() {
        val previous = repository.getSession()
        val start: Long
        val end: Long
        if (previous != null && previous.status.isUnfinished) {
            start = previous.startTimeMillis
            end = previous.endTimeMillis
        } else {
            start = TimeUtils.defaultStartMillis()
            end = TimeUtils.defaultEndMillis(start)
        }
        startTimeEdit.setText(TimeUtils.formatDisplay(start))
        endTimeEdit.setText(TimeUtils.formatDisplay(end))
        val intervalMillis = previous?.intervalMillis?.takeIf { it > 0L } ?: CaptureInterval.HOURS.unitMillis
        val unit = CaptureInterval.fromMillis(intervalMillis)
        intervalEdit.setText((intervalMillis / unit.unitMillis).toString())
        intervalUnitSpinner.setSelection(unit.ordinal)
        // Left blank, the folder is named after the start time, so each session gets its own.
        folderEdit.setText(if (previous?.status?.isUnfinished == true) previous.sessionId else "")
        jpegQualityEdit.setText((previous?.jpegQuality ?: 90).toString())
        minBatteryEdit.setText((previous?.minBatteryPercent ?: 10).toString())
        minFreeSpaceEdit.setText(
            bytesToGbText(previous?.minFreeSpaceBytes ?: SessionRepository.DEFAULT_MIN_FREE_SPACE_BYTES)
        )
        blackoutCheck.isChecked = previous?.blackoutModeEnabled ?: true
    }

    private fun startSessionClicked() {
        if (!hasRequiredPermissions()) {
            pendingAction = PendingAction.START
            requestPermissions(requiredPermissions(), REQUEST_PERMISSIONS)
            return
        }
        validateAndConfirmStart()
    }

    private fun validateAndConfirmStart() {
        val config = buildSessionConfigFromForm() ?: return
        val estimate = SessionMath.estimateCaptureCount(
            config.startTimeMillis,
            config.endTimeMillis,
            config.intervalMillis
        )

        val summary = getString(
            R.string.start_session_message,
            TimeUtils.formatDisplay(config.startTimeMillis),
            TimeUtils.formatDisplay(config.endTimeMillis),
            formatInterval(config.intervalMillis),
            estimate
        )
        val message = if (CaptureInterval.isShort(config.intervalMillis)) {
            val estimatedBytes = estimate * 2_000_000L
            val size = if (estimatedBytes < 1_000_000_000L) {
                "%d MB".format(estimatedBytes / 1_000_000L)
            } else {
                formatBytes(estimatedBytes)
            }
            val warning = if (config.intervalMillis == CaptureInterval.SECONDS.unitMillis) {
                R.string.one_second_warning
            } else {
                R.string.short_interval_warning
            }
            summary + "\n\n" + getString(R.string.short_interval_notice, size, getString(warning))
        } else {
            summary
        }

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.start_session_title))
            .setMessage(message)
            .setPositiveButton(getString(R.string.button_start)) { _, _ ->
                repository.saveSession(config)
                CaptureForegroundService.start(this)
                if (config.blackoutModeEnabled) {
                    startActivity(Intent(this, BlackoutActivity::class.java))
                }
                refreshStatus()
            }
            .setNegativeButton(getString(R.string.button_cancel), null)
            .show()
    }

    private fun resumeSessionClicked() {
        val session = repository.getSession()
        if (session == null || !session.status.isUnfinished) {
            Toast.makeText(this, getString(R.string.no_resumable_session), Toast.LENGTH_LONG).show()
            return
        }
        if (!hasRequiredPermissions()) {
            pendingAction = PendingAction.RESUME
            requestPermissions(requiredPermissions(), REQUEST_PERMISSIONS)
            return
        }
        CaptureForegroundService.resume(this)
        if (session.blackoutModeEnabled) {
            startActivity(Intent(this, BlackoutActivity::class.java))
        }
        refreshStatus()
    }

    private fun confirmStop() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.stop_session_title))
            .setMessage(getString(R.string.stop_session_message))
            .setPositiveButton(getString(R.string.button_stop)) { _, _ ->
                CaptureForegroundService.stop(this)
                refreshStatus()
            }
            .setNegativeButton(getString(R.string.button_cancel), null)
            .show()
    }

    private fun buildSessionConfigFromForm(): SessionConfig? {
        clearFieldErrors()
        val start = TimeUtils.parseDisplay(startTimeEdit.text.toString())
        val end = TimeUtils.parseDisplay(endTimeEdit.text.toString())
        val jpegQuality = jpegQualityEdit.text.toString().toIntOrNull()
        val minBattery = minBatteryEdit.text.toString().toIntOrNull()
        val minFreeSpaceGb = minFreeSpaceEdit.text.toString().toDoubleOrNull()

        if (start == null || end == null) {
            showFieldError(if (start == null) startTimeEdit else endTimeEdit, getString(R.string.validation_datetime_format))
            return null
        }
        if (end < start) {
            showFieldError(endTimeEdit, getString(R.string.validation_end_after_start))
            return null
        }
        if (end < System.currentTimeMillis()) {
            showFieldError(endTimeEdit, getString(R.string.validation_end_future))
            return null
        }
        val intervalMillis = readIntervalMillis(end)
        if (intervalMillis == null) {
            val message = if (intervalUnitSpinner.selectedItemPosition == CaptureInterval.SECONDS.ordinal) {
                val range = CaptureInterval.secondsRange
                getString(R.string.validation_interval_seconds, range.first, range.last)
            } else {
                getString(R.string.validation_interval_positive)
            }
            showFieldError(intervalEdit, message)
            return null
        }
        if (jpegQuality == null || jpegQuality !in 1..100) {
            showFieldError(jpegQualityEdit, getString(R.string.validation_jpeg_quality))
            return null
        }
        if (minBattery == null || minBattery !in 0..100) {
            showFieldError(minBatteryEdit, getString(R.string.validation_battery))
            return null
        }
        if (minFreeSpaceGb == null || minFreeSpaceGb < 0.0) {
            showFieldError(minFreeSpaceEdit, getString(R.string.validation_free_space))
            return null
        }

        val sessionId = sanitizeFolderName(folderEdit.text.toString()).ifBlank { TimeUtils.sessionIdFor(start) }
        val saveDirectory = File(storageManager.baseDirectory(), sessionId).absolutePath

        return SessionConfig(
            sessionId = sessionId,
            startTimeMillis = start,
            endTimeMillis = end,
            intervalMillis = intervalMillis,
            saveDirectory = saveDirectory,
            jpegQuality = jpegQuality,
            minBatteryPercent = minBattery,
            minFreeSpaceBytes = (minFreeSpaceGb * 1_000_000_000L).toLong(),
            blackoutModeEnabled = blackoutCheck.isChecked,
            status = SessionStatus.WAITING,
            nextCaptureTimeMillis = start,
            capturedCount = 0,
            lastCaptureTimeMillis = null,
            runningStartedTimeMillis = null,
            lastResult = null
        )
    }

    private fun refreshStatus() {
        val config = recoverStaleRunningSession(repository.getSession())
        val status = config?.status ?: SessionStatus.NOT_CONFIGURED
        val showSeconds = config != null && CaptureInterval.isShort(config.intervalMillis)
        statusText.text = statusLineText(R.string.label_current_status, SessionText.status(this, status))
        nextCaptureText.text = statusLineText(R.string.label_next_capture, TimeUtils.formatDisplay(config?.nextCaptureTimeMillis, showSeconds))
        countText.text = statusLineText(R.string.label_captured_count, (config?.capturedCount ?: 0).toString())
        lastCaptureText.text = statusLineText(R.string.label_last_capture, TimeUtils.formatDisplay(config?.lastCaptureTimeMillis, showSeconds))
        lastResultText.text = statusLineText(R.string.label_last_result, SessionText.result(this, config?.lastResult))
        pathText.text = statusLineText(R.string.label_save_location, config?.saveDirectory ?: "-")
        batteryText.text = statusLineText(R.string.label_battery, "${BatteryUtils.batteryPercent(this)}%")
        val base = config?.saveDirectory?.let { File(it) } ?: storageManager.baseDirectory()
        storageText.text = statusLineText(R.string.label_free_space, formatBytes(StorageUtils.freeSpaceBytes(base)))
        updateButtonStates(config)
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
                lastResult = CaptureResult.FAILED_CAPTURE.name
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
        val directory = currentSaveDirectory()
        if (directory == null) {
            Toast.makeText(this, getString(R.string.no_save_location), Toast.LENGTH_LONG).show()
            return
        }
        startActivity(Intent(this, FolderActivity::class.java).putExtra(FolderActivity.EXTRA_DIRECTORY, directory.absolutePath))
    }

    private fun openLatestImage() {
        val storedFile = latestImageFile()
        if (storedFile == null) {
            Toast.makeText(this, getString(R.string.no_openable_image), Toast.LENGTH_LONG).show()
            return
        }
        openImageFile(storedFile)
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

    // Always the recorded session, not the form, which may already describe the next one.
    private fun currentSaveDirectory(): File? =
        repository.getSession()?.let { storageManager.sessionDirectory(it) }

    private fun latestImageFile(): StoredFile? {
        return currentSaveDirectory()?.let { storageManager.latestImageFile(it) }
    }

    private fun setupInputChangeListeners() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                clearFieldErrors()
                updateFolderHint()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        formEdits().forEach { it.addTextChangedListener(watcher) }

        intervalUnitSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                intervalLabel.text = if (position == CaptureInterval.SECONDS.ordinal) {
                    val range = CaptureInterval.secondsRange
                    getString(R.string.label_capture_interval_seconds, range.first, range.last)
                } else {
                    getString(R.string.label_capture_interval)
                }
                clearFieldErrors()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun updateButtonStates(config: SessionConfig?) {
        val status = config?.status ?: SessionStatus.NOT_CONFIGURED
        val hasSession = config != null

        setButtonEnabled(startButton, status !in ACTIVE_STATUSES)
        setButtonEnabled(pauseButton, status == SessionStatus.WAITING || status == SessionStatus.RUNNING)
        setButtonEnabled(resumeButton, status == SessionStatus.PAUSED)
        setButtonEnabled(stopButton, status == SessionStatus.WAITING || status == SessionStatus.RUNNING || status == SessionStatus.PAUSED)
        setButtonEnabled(blackoutButton, status == SessionStatus.WAITING || status == SessionStatus.RUNNING)
        setButtonEnabled(logButton, hasSession)
        val directory = currentSaveDirectory()
        val hasCaptured = config != null && status in ACTIVE_STATUSES &&
            config.capturedCount > 0 && directory?.absolutePath == config.saveDirectory
        setButtonEnabled(latestImageButton, hasCaptured || directory?.let { storageManager.latestImageFile(it) } != null)
        setButtonEnabled(openFolderButton, directory != null)
    }

    private fun setButtonEnabled(button: Button, enabled: Boolean) {
        button.isEnabled = enabled
        button.alpha = if (enabled) 1.0f else 0.42f
    }

    private fun logRowView(index: Int, columns: List<String>): View {
        val fileName = columns[4].substringAfterLast('/').ifBlank { "-" }
        val error = listOf(columns[7], columns[8]).filter { it.isNotBlank() }.joinToString(": ")
        val body = buildString {
            appendLine("${index}. ${SessionText.result(this@MainActivity, columns[3])}")
            appendLine(getString(R.string.log_row_scheduled, columns[1]))
            appendLine(getString(R.string.log_row_actual, columns[2]))
            appendLine(getString(R.string.log_row_image, fileName))
            appendLine(getString(R.string.log_row_battery_storage, columns[5].ifBlank { "-" }, formatBytes(columns[6].toLongOrNull() ?: 0L)))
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

    private fun pickDateTime(target: EditText) {
        val baseMillis = TimeUtils.parseDisplay(target.text.toString()) ?: TimeUtils.defaultStartMillis()
        val zone = ZoneId.systemDefault()
        val base = LocalDateTime.ofInstant(Instant.ofEpochMilli(baseMillis), zone)
        DatePickerDialog(
            this,
            { _, year, month, day ->
                TimePickerDialog(
                    this,
                    { _, hour, minute ->
                        val picked = LocalDateTime.of(year, month + 1, day, hour, minute)
                            .atZone(zone)
                            .toInstant()
                            .toEpochMilli()
                        target.setText(TimeUtils.formatDisplay(picked))
                    },
                    base.hour,
                    base.minute,
                    true
                ).show()
            },
            base.year,
            base.monthValue - 1,
            base.dayOfMonth
        ).show()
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

    private fun labeledEdit(
        parent: LinearLayout,
        label: String,
        inputType: Int = InputType.TYPE_CLASS_TEXT
    ): EditText {
        parent.addView(label(label))
        return EditText(this).apply {
            this.inputType = inputType
            setSingleLine(true)
            applyCompactEditStyle()
            parent.addView(this)
            parent.addView(errorText(this))
        }
    }

    private fun horizontalRow(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
    }

    private fun fieldColumn(marginEnd: Boolean = false, weight: Float = 1f): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
                if (marginEnd) setMargins(0, 0, dp(8), 0)
            }
        }
    }

    private fun labeledEditColumn(
        parent: LinearLayout,
        label: String,
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        marginEnd: Boolean = false,
        weight: Float = 1f
    ): EditText {
        val column = fieldColumn(marginEnd, weight)
        column.addView(label(label))
        val edit = EditText(this).apply {
            this.inputType = inputType
            setSingleLine(true)
            applyCompactEditStyle()
        }
        column.addView(edit)
        column.addView(errorText(edit))
        parent.addView(column)
        return edit
    }

    private fun EditText.applyCompactEditStyle() {
        textSize = 16f
        includeFontPadding = false
        minHeight = dp(40)
        minimumHeight = 0
        setPadding(0, 0, 0, 0)
    }

    private fun label(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 12f
            includeFontPadding = false
            setPadding(0, dp(6), 0, 0)
        }
    }

    private fun statusRow(parent: LinearLayout): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            parent.addView(this)
        }
    }

    private fun statusCell(
        parent: LinearLayout,
        label: String,
        marginEnd: Boolean = false,
        singleLine: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = getString(R.string.status_line, label, "-")
            textSize = 12f
            setPadding(0, dp(1), 0, dp(2))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (marginEnd) setMargins(0, 0, dp(8), 0)
            }
            if (singleLine) {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
            }
            parent.addView(this)
        }
    }

    private fun statusLineText(labelResId: Int, value: String): String {
        return getString(R.string.status_line, getString(labelResId), value)
    }

    private fun sectionTitle(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(10), 0, dp(4))
        }
    }

    private fun button(text: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            textSize = 15f
            includeFontPadding = false
            minHeight = dp(40)
            minimumHeight = 0
            setPadding(dp(8), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(40)
            ).apply {
                topMargin = dp(4)
            }
            setAllCaps(false)
            setOnClickListener { onClick() }
        }
    }

    private fun buttonRow(vararg buttons: Button): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
            }
            buttons.forEachIndexed { index, button ->
                button.layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                    if (index > 0) setMargins(dp(6), 0, 0, 0)
                }
                addView(button)
            }
        }
    }

    private fun showFieldError(field: EditText, message: String) {
        val error = fieldErrors.getValue(field)
        error.text = message
        error.visibility = View.VISIBLE
        error.requestRectangleOnScreen(Rect(0, 0, error.width, error.height))
        error.announceForAccessibility(message)
    }

    private fun clearFieldErrors() = fieldErrors.values.forEach { it.visibility = View.GONE }

    private fun updateFolderHint() {
        folderEdit.hint = TimeUtils.parseDisplay(startTimeEdit.text.toString())?.let { TimeUtils.sessionIdFor(it) }
    }

    private fun errorText(field: EditText): TextView = TextView(this).apply {
        textSize = 12f
        setTextColor(getColor(R.color.danger))
        visibility = View.GONE
        fieldErrors[field] = this
    }

    private fun sanitizeFolderName(value: String): String {
        return value.trim().replace(Regex("""[\\/:*?"<>|]"""), "_")
    }

    private fun readIntervalMillis(endMillis: Long): Long? {
        val unit = CaptureInterval.entries.getOrNull(intervalUnitSpinner.selectedItemPosition) ?: return null
        val millis = unit.toMillis(intervalEdit.text.toString().toLongOrNull()) ?: return null
        return millis.takeIf { endMillis <= Long.MAX_VALUE - it }
    }

    private fun bytesToGbText(bytes: Long): String {
        val gb = bytes / 1_000_000_000.0
        return if (gb % 1.0 == 0.0) gb.toInt().toString() else "%.2f".format(gb)
    }

    private fun formatBytes(bytes: Long): String {
        val gb = bytes / 1_000_000_000.0
        return "%.2f GB".format(gb)
    }

    private fun formatInterval(intervalMillis: Long): String {
        val unit = CaptureInterval.fromMillis(intervalMillis)
        val amount = intervalMillis / unit.unitMillis
        return when (unit) {
            CaptureInterval.HOURS -> getString(R.string.interval_hours, amount)
            CaptureInterval.MINUTES -> getString(R.string.interval_minutes, amount)
            CaptureInterval.SECONDS -> resources.getQuantityString(R.plurals.interval_seconds, amount.toInt(), amount)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private enum class PendingAction { NONE, START, RESUME }

    companion object {
        private const val KEY_FORM_TEXTS = "form_texts"
        private const val KEY_FORM_UNIT = "form_unit"
        private const val KEY_FORM_BLACKOUT = "form_blackout"
        private const val KEY_PENDING_ACTION = "pending_action"
        private const val REQUEST_PERMISSIONS = 9001
        private const val REFRESH_INTERVAL_MILLIS = 3_000L
        private const val STALE_RUNNING_TIMEOUT_MILLIS = 3L * 60L * 1000L
        private const val LOG_DIALOG_MAX_ROWS = 100
        private const val GOOGLE_PHOTOS_PACKAGE = "com.google.android.apps.photos"
        private val ACTIVE_STATUSES = setOf(
            SessionStatus.WAITING,
            SessionStatus.RUNNING,
            SessionStatus.PAUSED
        )
    }
}
