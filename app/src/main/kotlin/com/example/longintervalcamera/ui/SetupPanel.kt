package com.example.longintervalcamera.ui

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import com.example.longintervalcamera.R
import com.example.longintervalcamera.data.EndCondition
import com.example.longintervalcamera.data.EndMode
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionRepository
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.storage.ImageStorageManager
import com.example.longintervalcamera.util.BatteryUtils
import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.CapturePeriod
import com.example.longintervalcamera.util.SessionMath
import com.example.longintervalcamera.util.StorageUtils
import com.example.longintervalcamera.util.TimeUtils
import java.io.File
import java.math.BigDecimal
import java.text.DecimalFormat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Everything shown before a session starts: the previous result, the form, and the device check. */
class SetupPanel(
    private val activity: Activity,
    private val storageManager: ImageStorageManager,
    onTestShot: () -> Unit,
    onShowImages: () -> Unit,
    onShowLog: () -> Unit
) {
    val view: LinearLayout = activity.column()

    private val fieldErrors = mutableMapOf<View, TextView>()
    private var updating = false

    // Size of the last test shot, valid for the JPEG quality it was taken with.
    private var measuredBytes = 0L
    private var measuredQuality = 0

    private val previousCard = activity.card()
    private val previousTitle = activity.text(bold = true)
    private val previousDetail = activity.text(size = 14f, color = R.color.text_secondary)

    private val startNow = radio(R.string.start_now)
    private val startLater = radio(R.string.start_later)
    private val startTimeEdit = dateEdit()
    private val startTimeField = field(R.string.label_start_datetime, startTimeEdit)
    private val modes = linkedMapOf(
        EndMode.DURATION to radio(R.string.mode_duration),
        EndMode.DATE_TIME to radio(R.string.mode_date),
        EndMode.COUNT to radio(R.string.mode_count),
        EndMode.MANUAL to radio(R.string.mode_manual)
    )
    private val durationEdit = edit(InputType.TYPE_CLASS_NUMBER)
    private val durationUnit = spinner(R.array.duration_units)
    private val durationControls = activity.column()
    private val countEdit = edit(InputType.TYPE_CLASS_NUMBER)
    private val countControls = activity.column()
    private val manualNote = activity.text(activity.getString(R.string.manual_notice), 14f, R.color.warning)
    private val endTimeEdit = dateEdit()
    private val endTimeField = field(R.string.label_end_datetime, endTimeEdit)
    private val intervalEdit = edit(InputType.TYPE_CLASS_NUMBER)
    private val intervalUnitSpinner = spinner(R.array.interval_units)
    private val intervalLabel = label(R.string.label_capture_interval)
    private val blackoutCheck = CheckBox(activity).apply {
        setText(R.string.label_blackout_mode)
        textSize = 15f
        minHeight = activity.dp(48)
    }

    private val estimateText = activity.text(size = 18f, bold = true)
    private val scheduleText = activity.text(size = 13f, color = R.color.text_secondary)
    private val chargeCheck = activity.text(size = 14f)
    private val storageCheck = activity.text(size = 14f)
    private val screenCheck = activity.text(size = 14f)
    private val powerCheck = activity.text(size = 14f)
    private val powerButton = activity.textButton(activity.getString(R.string.button_open_power_settings)) {
        runCatching { activity.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }

    private val details = activity.column()
    private val detailsToggle = activity.textButton("") { showDetails(details.visibility != View.VISIBLE) }
    private val folderEdit = edit(InputType.TYPE_CLASS_TEXT)
    private val jpegQualityEdit = edit(InputType.TYPE_CLASS_NUMBER)
    private val minBatteryEdit = edit(InputType.TYPE_CLASS_NUMBER)
    private val minFreeSpaceEdit = edit(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)

    private val themeSpinner = spinner(R.array.app_themes)

    init {
        // The form is restored by hand, so generated view ids must not be matched to old state.
        view.isSaveFromParentEnabled = false

        previousCard.addView(activity.text(activity.getString(R.string.previous_session), 13f, R.color.text_secondary))
        previousCard.addView(previousTitle)
        previousCard.addView(previousDetail)
        previousCard.addSpaced(
            activity.evenRow(
                activity.secondaryButton(activity.getString(R.string.button_images), onShowImages),
                activity.secondaryButton(activity.getString(R.string.button_show_log), onShowLog)
            ),
            top = 8
        )
        view.addSpaced(previousCard)
        view.addSpaced(activity.heading(activity.getString(R.string.new_session)))

        view.addSpaced(activity.secondaryButton(activity.getString(R.string.button_test_shot), onTestShot), top = 8)

        view.addSpaced(label(R.string.label_start), top = 8)
        view.addView(RadioGroup(activity).apply {
            orientation = RadioGroup.HORIZONTAL
            addView(startNow, RadioGroup.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(startLater, RadioGroup.LayoutParams(0, WRAP_CONTENT, 1f))
            setOnCheckedChangeListener { _, _ -> onStartModeChanged() }
        })
        view.addView(startTimeField)

        intervalLabel.labelFor = intervalEdit.id
        view.addSpaced(intervalLabel, top = 8)
        view.addView(activity.evenRow(intervalEdit, intervalUnitSpinner))
        view.addView(errorText(intervalEdit))

        view.addSpaced(label(R.string.label_end_condition), top = 8)
        view.addView(modeSelector())
        durationControls.addView(label(R.string.label_period).apply { labelFor = durationEdit.id })
        durationControls.addView(activity.evenRow(durationEdit, durationUnit))
        durationControls.addView(errorText(durationEdit))
        val presets = listOf(1 to CapturePeriod.HOURS, 1 to CapturePeriod.DAYS,
            7 to CapturePeriod.DAYS, 30 to CapturePeriod.DAYS)
        val labels = activity.resources.getStringArray(R.array.capture_periods)
        durationControls.addView(activity.evenRow(*presets.mapIndexed { i, (value, unit) ->
            presetButton(labels[i]) {
                durationUnit.setSelection(unit.ordinal)
                durationEdit.setText(DecimalFormat("0").format(value))
            }
        }.toTypedArray()))
        view.addView(durationControls)
        view.addView(endTimeField)
        countControls.addView(field(R.string.label_target_count, countEdit))
        countControls.addView(activity.evenRow(*listOf(100, 300, 600, 1000).map { count ->
            presetButton(activity.getString(R.string.count_preset, count)) {
                countEdit.setText(DecimalFormat("0").format(count))
            }
        }.toTypedArray()))
        view.addView(countControls)
        view.addView(manualNote)

        view.addSpaced(activity.card().apply {
            addView(estimateText)
            addView(scheduleText)
        })
        view.addView(blackoutCheck)

        view.addSpaced(label(R.string.device_check), top = 4)
        listOf(chargeCheck, storageCheck, screenCheck, powerCheck).forEach { view.addSpaced(it, top = 4) }
        view.addView(powerButton, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))

        view.addView(detailsToggle, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        folderEdit.setHint(R.string.folder_auto_hint)
        details.addView(field(R.string.label_save_folder_name, folderEdit))
        details.addSpaced(field(R.string.label_jpeg_quality, jpegQualityEdit), top = 8)
        details.addSpaced(
            activity.evenRow(
                field(R.string.label_min_battery_percent, minBatteryEdit),
                field(R.string.label_min_free_space_gb, minFreeSpaceEdit)
            ),
            top = 8
        )
        details.addSpaced(label(R.string.label_theme), top = 8)
        details.addView(themeSpinner)
        view.addView(details)
        showDetails(false)

        watchChanges()
    }

    private fun presetButton(text: String, choose: () -> Unit) = activity.textButton(text, onClick = choose).apply {
        setPadding(activity.dp(2), 0, activity.dp(2), 0)
        minWidth = 0
    }

    private fun modeSelector() = RadioGroup(activity).apply {
        orientation = RadioGroup.HORIZONTAL
        val buttons = modes.values
        buttons.forEach { button ->
            button.textSize = 14f
            addView(button, RadioGroup.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
        // Respond to the space actually available, including split-screen and large fonts.
        addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            val required = buttons.sumOf { it.compoundPaddingLeft + it.compoundPaddingRight +
                kotlin.math.ceil(it.paint.measureText(it.text.toString())).toInt() + activity.dp(4) }
            val direction = if (required <= right - left) RadioGroup.HORIZONTAL else RadioGroup.VERTICAL
            if (orientation != direction) orientation = direction
        }
        setOnCheckedChangeListener { _, _ -> onFormChanged() }
    }

    private fun mode() = modes.entries.firstOrNull { it.value.isChecked }?.key ?: EndMode.DURATION

    /** Fills the form for the next session, keeping the settings of the previous one. */
    fun applyDefaults(previous: SessionConfig?) = update {
        val start = TimeUtils.defaultStartMillis()
        val last = previous?.endCondition
        val duration = if (last is EndCondition.Timed && last.fromDuration) {
            (last.until - previous.startTimeMillis).takeIf { it > 0 && it % 1000L == 0L }
        } else null
        val span = duration ?: CapturePeriod.DAYS.unitMillis
        val durationFormat = CapturePeriod.fromDuration(span)
        val number = DecimalFormat("0")
        durationEdit.setText(number.format(span / durationFormat.unitMillis))
        durationUnit.setSelection(durationFormat.ordinal)
        countEdit.setText(number.format((last as? EndCondition.Count)?.photos ?: 300))
        startNow.isChecked = true
        startTimeEdit.setText(TimeUtils.formatDisplay(start))
        val futureDate = (last as? EndCondition.Timed)?.takeIf { !it.fromDuration && it.until > start }
        endTimeEdit.setText(TimeUtils.formatDisplay(futureDate?.until ?: start + CapturePeriod.DAYS.unitMillis))
        // Starting a new open-ended session always requires an explicit choice.
        val selected = when {
            last is EndCondition.Count -> EndMode.COUNT
            futureDate != null -> EndMode.DATE_TIME
            else -> EndMode.DURATION
        }
        modes.getValue(selected).isChecked = true
        val interval = previous?.intervalMillis?.takeIf { it > 0L } ?: CaptureInterval.HOURS.unitMillis
        val unit = CaptureInterval.fromMillis(interval)
        intervalEdit.setText((interval / unit.unitMillis).toString())
        intervalUnitSpinner.setSelection(unit.ordinal)
        // Left blank, the folder is named after the start time, so each session gets its own.
        folderEdit.setText("")
        jpegQualityEdit.setText((previous?.jpegQuality ?: 90).toString())
        minBatteryEdit.setText((previous?.minBatteryPercent ?: 10).toString())
        minFreeSpaceEdit.setText(
            gigabytes(previous?.minFreeSpaceBytes ?: SessionRepository.DEFAULT_MIN_FREE_SPACE_BYTES)
        )
        blackoutCheck.isChecked = previous?.blackoutModeEnabled ?: true
    }

    fun save(state: Bundle) {
        state.putStringArray(KEY_TEXTS, edits().map { it.text.toString() }.toTypedArray())
        state.putBoolean(KEY_START_LATER, startLater.isChecked)
        state.putString(KEY_MODE, mode().name)
        state.putInt(KEY_PERIOD, durationUnit.selectedItemPosition)
        state.putInt(KEY_UNIT, intervalUnitSpinner.selectedItemPosition)
        state.putBoolean(KEY_BLACKOUT, blackoutCheck.isChecked)
        state.putLong(KEY_MEASURED_BYTES, measuredBytes)
        state.putInt(KEY_MEASURED_QUALITY, measuredQuality)
        state.putBoolean(KEY_DETAILS, details.visibility == View.VISIBLE)
    }

    fun restore(state: Bundle) {
        val texts = state.getStringArray(KEY_TEXTS) ?: return
        update {
            if (state.getBoolean(KEY_START_LATER)) startLater.isChecked = true else startNow.isChecked = true
            edits().zip(texts).forEach { (edit, text) -> edit.setText(text) }
            val selected = EndMode.entries.firstOrNull { it.name == state.getString(KEY_MODE) }
            modes.getValue(selected ?: EndMode.DURATION).isChecked = true
            durationUnit.setSelection(state.getInt(KEY_PERIOD))
            intervalUnitSpinner.setSelection(state.getInt(KEY_UNIT))
            blackoutCheck.isChecked = state.getBoolean(KEY_BLACKOUT)
            measuredBytes = state.getLong(KEY_MEASURED_BYTES)
            measuredQuality = state.getInt(KEY_MEASURED_QUALITY)
            showDetails(state.getBoolean(KEY_DETAILS))
        }
    }

    /** Refreshes what depends on the clock, the device, or the previous session. */
    fun refresh(previous: SessionConfig?) {
        previousCard.showIf(previous != null)
        if (previous != null) {
            val failed = previous.status == SessionStatus.ERROR
            previousTitle.updateText(
                activity.getString(
                    R.string.previous_session_summary,
                    SessionText.status(activity, previous.status),
                    previous.capturedCount
                )
            )
            previousTitle.setTextColor(activity.getColor(if (failed) R.color.danger else R.color.text_primary))
            previousDetail.updateText(
                if (failed) {
                    SessionText.resultWithHint(activity, previous.lastResult)
                } else {
                    TimeUtils.formatDisplay(previous.startTimeMillis)
                }
            )
        }
        refreshSummary()
    }

    /** Returns null after pointing at the first field that needs attention. */
    fun buildConfig(): SessionConfig? {
        clearErrors()
        val now = TimeUtils.nowMillis()
        val start = startMillis(now)
            ?: return fail(startTimeEdit, activity.getString(R.string.validation_datetime_format))
        val interval = intervalMillis() ?: return fail(
            intervalEdit,
            if (intervalUnit() == CaptureInterval.SECONDS) {
                val range = CaptureInterval.secondsRange
                activity.getString(R.string.validation_interval_seconds, range.first, range.last)
            } else {
                activity.getString(R.string.validation_interval_positive)
            }
        )
        val condition = condition(start, interval) ?: return when (mode()) {
            EndMode.DURATION -> fail(durationEdit, activity.getString(R.string.validation_duration))
            EndMode.COUNT -> fail(countEdit, activity.getString(R.string.validation_count))
            EndMode.DATE_TIME -> fail(endTimeEdit, activity.getString(R.string.validation_datetime_format))
            EndMode.MANUAL -> fail(intervalEdit, activity.getString(R.string.validation_interval_positive))
        }
        if (condition is EndCondition.Timed) {
            val endField = if (condition.fromDuration) durationEdit else endTimeEdit
            if (condition.until < start) return fail(endField, activity.getString(R.string.validation_end_after_start))
            if (condition.until < now) return fail(endField, activity.getString(R.string.validation_end_future))
        }
        val quality = jpegQuality
            ?: return fail(jpegQualityEdit, activity.getString(R.string.validation_jpeg_quality))
        val minBattery = minBatteryEdit.text.toString().toIntOrNull()?.takeIf { it in 0..100 }
            ?: return fail(minBatteryEdit, activity.getString(R.string.validation_battery))
        val minFreeSpace = minFreeSpaceBytes()
            ?: return fail(minFreeSpaceEdit, activity.getString(R.string.validation_free_space))

        val sessionId = folderEdit.text.toString().trim().replace(Regex("""[\\/:*?"<>|]"""), "_")
            .ifBlank { TimeUtils.sessionIdFor(start) }
        return SessionConfig(
            sessionId = sessionId,
            startTimeMillis = start,
            endCondition = condition,
            intervalMillis = interval,
            saveDirectory = File(storageManager.baseDirectory(), sessionId).absolutePath,
            jpegQuality = quality,
            minBatteryPercent = minBattery,
            minFreeSpaceBytes = minFreeSpace,
            blackoutModeEnabled = blackoutCheck.isChecked,
            status = SessionStatus.WAITING,
            nextCaptureTimeMillis = start,
            capturedCount = 0,
            lastCaptureTimeMillis = null,
            lastResult = null
        )
    }

    val jpegQuality: Int?
        get() = jpegQualityEdit.text.toString().toIntOrNull()?.takeIf { it in 1..100 }

    val bytesPerImage: Long
        get() = if (isMeasured()) measuredBytes else DEFAULT_BYTES_PER_IMAGE

    fun onTestShotTaken(bytes: Long) {
        measuredBytes = bytes
        measuredQuality = jpegQuality ?: 0
        refreshSummary()
    }

    private fun isMeasured() = measuredBytes > 0L && measuredQuality == jpegQuality

    private fun refreshSummary() {
        val now = TimeUtils.nowMillis()
        val start = startMillis(now)
        val interval = intervalMillis()
        val end = if (start != null && interval != null) condition(start, interval) else null
        val valid = start != null && interval != null && end != null && !end.excludes(maxOf(start, now))
        val estimate = if (valid) SessionText.estimate(activity, end, start, interval, now, bytesPerImage) else null
        estimateText.updateText(estimate?.summary ?: activity.getString(R.string.estimate_unavailable))
        val basis = activity.getString(
            if (isMeasured()) R.string.estimate_basis_measured else R.string.estimate_basis_default,
            Formats.bytes(bytesPerImage)
        )
        scheduleText.updateText(estimate?.let { it.schedule + "\n" + basis } ?: "")
        val bytes = estimate?.totalBytes ?: 0L

        val charging = BatteryUtils.isCharging(activity)
        showCheck(
            chargeCheck,
            charging,
            activity.getString(
                if (charging) R.string.check_charging else R.string.check_not_charging,
                BatteryUtils.batteryPercent(activity)
            )
        )
        val free = StorageUtils.freeSpaceBytes(storageManager.baseDirectory())
        val enough = free - (minFreeSpaceBytes() ?: 0L) >= bytes
        showCheck(
            storageCheck,
            enough,
            activity.getString(
                if (enough) R.string.check_storage_ok else R.string.check_storage_low,
                Formats.bytes(free)
            )
        )
        val exempt = activity.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(activity.packageName)
        showCheck(
            powerCheck,
            exempt,
            activity.getString(if (exempt) R.string.check_power_ok else R.string.check_power_limited)
        )
        powerButton.showIf(!exempt)
        // Doze lets an idle app wake up only about once every nine minutes.
        screenCheck.showIf(!blackoutCheck.isChecked && interval != null && interval < DOZE_SAFE_INTERVAL_MILLIS)
        showCheck(screenCheck, false, activity.getString(R.string.check_screen_off))
    }

    private fun showCheck(target: TextView, ok: Boolean, message: String) {
        target.updateText((if (ok) "✓ " else "⚠ ") + message)
        target.setTextColor(activity.getColor(if (ok) R.color.text_secondary else R.color.warning))
    }

    private fun startMillis(now: Long): Long? =
        if (startNow.isChecked) now else TimeUtils.parseDisplay(startTimeEdit.text.toString())

    private fun condition(start: Long, interval: Long): EndCondition? = when (mode()) {
        EndMode.DURATION -> CapturePeriod.entries.getOrNull(durationUnit.selectedItemPosition)
            ?.endAt(start, durationEdit.text.toString().toLongOrNull())
            ?.takeIf { it <= MAX_DATE && it <= Long.MAX_VALUE - interval }
            ?.let { EndCondition.Timed(it, fromDuration = true) }
        EndMode.DATE_TIME -> TimeUtils.parseDisplay(endTimeEdit.text.toString())
            ?.takeIf { it <= Long.MAX_VALUE - interval }
            ?.let { EndCondition.Timed(it, fromDuration = false) }
        EndMode.COUNT -> countEdit.text.toString().toIntOrNull()?.takeIf { count ->
            count > 0 && (SessionMath.lastSlot(start, interval, count) ?: Long.MAX_VALUE) <= MAX_DATE
        }?.let { EndCondition.Count(it) }
        EndMode.MANUAL -> EndCondition.Manual
    }

    private fun intervalUnit(): CaptureInterval? =
        CaptureInterval.entries.getOrNull(intervalUnitSpinner.selectedItemPosition)

    private fun intervalMillis(): Long? =
        intervalUnit()?.toMillis(intervalEdit.text.toString().toLongOrNull())?.takeIf { it <= MAX_DATE }


    private fun minFreeSpaceBytes(): Long? =
        minFreeSpaceEdit.text.toString().toDoubleOrNull()?.takeIf { it >= 0.0 }?.let { (it * 1_000_000_000L).toLong() }

    private fun gigabytes(bytes: Long): String = BigDecimal.valueOf(bytes, 9).stripTrailingZeros().toPlainString()

    private fun onStartModeChanged() {
        val start = TimeUtils.parseDisplay(startTimeEdit.text.toString())
        if (!updating && startLater.isChecked && (start == null || start < TimeUtils.nowMillis())) {
            startTimeEdit.setText(TimeUtils.formatDisplay(TimeUtils.defaultStartMillis()))
        }
        onFormChanged()
    }

    private fun onFormChanged() {
        if (updating) return
        startTimeField.showIf(startLater.isChecked)
        val selected = mode()
        durationControls.showIf(selected == EndMode.DURATION)
        endTimeField.showIf(selected == EndMode.DATE_TIME)
        countControls.showIf(selected == EndMode.COUNT)
        manualNote.showIf(selected == EndMode.MANUAL)
        intervalLabel.updateText(
            if (intervalUnit() == CaptureInterval.SECONDS) {
                val range = CaptureInterval.secondsRange
                activity.getString(R.string.label_capture_interval_seconds, range.first, range.last)
            } else {
                activity.getString(R.string.label_capture_interval)
            }
        )
        clearErrors()
        refreshSummary()
    }

    private fun update(change: () -> Unit) {
        updating = true
        change()
        updating = false
        onFormChanged()
    }

    private fun showDetails(show: Boolean) {
        details.showIf(show)
        detailsToggle.text = activity.getString(if (show) R.string.details_hide else R.string.details_show)
    }

    private fun fail(field: View, message: String): SessionConfig? {
        if (field === folderEdit || field === jpegQualityEdit || field === minBatteryEdit || field === minFreeSpaceEdit) {
            showDetails(true)
        }
        if (field === startTimeEdit) startTimeField.showIf(true)
        val error = fieldErrors.getValue(field)
        error.text = message
        error.showIf(true)
        error.announceForAccessibility(message)
        error.post { error.requestRectangleOnScreen(Rect(0, 0, error.width, error.height)) }
        return null
    }

    private fun clearErrors() = fieldErrors.values.forEach { it.showIf(false) }

    private fun edits() = listOf(
        startTimeEdit,
        endTimeEdit,
        intervalEdit,
        folderEdit,
        jpegQualityEdit,
        minBatteryEdit,
        minFreeSpaceEdit,
        durationEdit,
        countEdit
    )

    private fun watchChanges() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = onFormChanged()
            override fun afterTextChanged(s: Editable?) = Unit
        }
        edits().forEach { it.addTextChangedListener(watcher) }
        val selection = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = onFormChanged()
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        durationUnit.onItemSelectedListener = selection
        intervalUnitSpinner.onItemSelectedListener = selection
        themeSpinner.setSelection(AppTheme.current(activity).ordinal)
        themeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val chosen = AppTheme.entries[position]
                if (chosen != AppTheme.current(activity)) AppTheme.choose(activity, chosen)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        blackoutCheck.setOnCheckedChangeListener { _, _ -> onFormChanged() }
    }

    private fun label(text: Int): TextView = activity.text(activity.getString(text), 13f, R.color.text_secondary)

    private fun radio(label: Int): RadioButton = RadioButton(activity).apply {
        id = View.generateViewId()
        setText(label)
        textSize = 15f
        minHeight = activity.dp(48)
    }

    private fun edit(type: Int): EditText = EditText(activity).apply {
        id = View.generateViewId()
        inputType = type
        setSingleLine(true)
        textSize = 16f
        minHeight = activity.dp(48)
    }

    private fun dateEdit(): EditText = edit(InputType.TYPE_NULL).apply {
        isFocusable = false
        setOnClickListener { pickDateTime(this) }
    }

    private fun spinner(entries: Int): Spinner = Spinner(activity).apply {
        adapter = ArrayAdapter(
            activity,
            android.R.layout.simple_spinner_item,
            resources.getStringArray(entries)
        ).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        minimumHeight = activity.dp(48)
    }

    private fun field(label: Int, edit: EditText): LinearLayout = activity.column().apply {
        addView(label(label).apply { labelFor = edit.id })
        addView(edit)
        addView(errorText(edit))
    }

    private fun errorText(field: View): TextView = activity.text(size = 13f, color = R.color.danger).apply {
        visibility = View.GONE
        fieldErrors[field] = this
    }

    private fun pickDateTime(target: EditText) {
        val zone = ZoneId.systemDefault()
        val millis = TimeUtils.parseDisplay(target.text.toString()) ?: TimeUtils.defaultStartMillis()
        val base = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)
        DatePickerDialog(activity, { _, year, month, day ->
            TimePickerDialog(activity, { _, hour, minute ->
                val picked = LocalDateTime.of(year, month + 1, day, hour, minute).atZone(zone)
                target.setText(TimeUtils.formatDisplay(picked.toInstant().toEpochMilli()))
            }, base.hour, base.minute, true).show()
        }, base.year, base.monthValue - 1, base.dayOfMonth).show()
    }

    companion object {
        private const val DEFAULT_BYTES_PER_IMAGE = 2_000_000L
        private const val DOZE_SAFE_INTERVAL_MILLIS = 10L * 60L * 1000L
        private const val KEY_TEXTS = "form_texts"
        private const val KEY_START_LATER = "form_start_later"
        // Dates in the form have four-digit years.
        private const val MAX_DATE = 253_402_300_799_999L
        private const val KEY_MODE = "form_end_mode"
        private const val KEY_PERIOD = "form_duration_unit"
        private const val KEY_UNIT = "form_unit"
        private const val KEY_BLACKOUT = "form_blackout"
        private const val KEY_DETAILS = "form_details"
        private const val KEY_MEASURED_BYTES = "measured_bytes"
        private const val KEY_MEASURED_QUALITY = "measured_quality"
    }
}
