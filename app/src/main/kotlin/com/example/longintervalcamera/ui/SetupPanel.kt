package com.example.longintervalcamera.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import androidx.core.graphics.Insets
import androidx.core.text.buildSpannedString
import androidx.core.text.inSpans
import androidx.core.view.ViewCompat
import com.example.longintervalcamera.R
import com.example.longintervalcamera.data.CaptureLocks
import com.example.longintervalcamera.data.EndCondition
import com.example.longintervalcamera.data.EndMode
import com.example.longintervalcamera.data.FormError
import com.example.longintervalcamera.data.ScreenMode
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionForm
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.scheduler.CaptureAlarmScheduler
import com.example.longintervalcamera.storage.ImageStorageManager
import com.example.longintervalcamera.util.BatteryUtils
import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.CapturePeriod
import com.example.longintervalcamera.util.DateTimeInput
import com.example.longintervalcamera.util.SessionMath
import com.example.longintervalcamera.util.StorageUtils
import com.example.longintervalcamera.util.TimeUtils
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Describes the next session as a sentence. Tapping a value in it opens the editor for that value below. */
class SetupPanel(
    private val activity: Activity,
    private val storageManager: ImageStorageManager,
    private val options: OptionsPanel,
    onOpenOptions: () -> Unit,
    onTestShot: () -> Unit,
    onShowImages: () -> Unit,
    onStart: () -> Unit,
    private val onEditorChanged: () -> Unit
) {
    private enum class Editor { START, INTERVAL, END, SCREEN }

    private var editor: Editor? = null

    // Views report changes while they are being built or filled; those must not be acted on yet.
    private var updating = true

    // Size of the last test shot, valid for the JPEG quality it was taken with.
    private var measuredBytes = 0L
    private var measuredQuality = 0
    private var captureLocks: CaptureLocks? = null

    private val startRow = SentenceRow(activity) { toggle(Editor.START) }
    private val intervalRow = SentenceRow(activity) { toggle(Editor.INTERVAL) }
    private val endRow = SentenceRow(activity) { toggle(Editor.END) }
    private val photosText = activity.text(size = 20f, font = Fonts.black(activity))
    private val sizeText = activity.text(size = 14f, bold = true)
    private val noteText = activity.text(size = 14f, bold = true)

    private val testShotRow = ListRow(activity, R.drawable.ic_camera, onTestShot)
    private val scheduler = CaptureAlarmScheduler(activity)
    private val screenRow = ListRow(activity, R.drawable.ic_moon, { toggle(Editor.SCREEN) })
    private val screenChoices = ScreenMode.entries.associateWith { mode -> screenChoice(mode) }
    private val screenGroup = RadioGroup(activity).apply {
        screenChoices.values.forEach { addView(it, MATCH_PARENT, WRAP_CONTENT) }
        setOnCheckedChangeListener { _, _ -> onFormChanged() }
    }
    private val screenMode: ScreenMode
        get() = screenChoices.entries.firstOrNull { it.value.isChecked }?.key ?: ScreenMode.DIM
    private val shortScreenNote = activity.text(string(R.string.screen_short_note), 13f, R.color.text_secondary)
    private val deviceRow = ListRow(activity, R.drawable.ic_info, null).apply {
        ViewCompat.setScreenReaderFocusable(this, true)
    }
    private val powerSettings = activity.baseButton(string(R.string.button_open_power_settings)) {
        OptionsPanel.openPowerSettings(activity)
    }.apply {
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        setPaddingRelative(activity.dp(38), paddingTop, 0, paddingBottom)
        setTextColor(activity.getColor(R.color.link))
        background = activity.pressable(null, 12)
        val chevron = activity.getDrawable(R.drawable.ic_chevron)?.mutate()
        chevron?.setTint(activity.getColor(R.color.link))
        setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, chevron, null)
        visibility = View.GONE
    }
    private val previousRow = ListRow(activity, R.drawable.ic_photos, onShowImages)

    private val units = strings(R.array.time_units)
    private val startMode = Segmented(activity, listOf(string(R.string.start_now), string(R.string.start_later))) {
        if (it == 1) ensureFutureStart()
        onFormChanged()
    }
    private val startFields = DateTimeFields(activity, R.string.label_start_date, R.string.label_start_time, ::onFormChanged)

    private val intervalStepper = Stepper(activity, string(R.string.label_capture_interval), 1L, ::onFormChanged)
    private val intervalUnits = Segmented(activity, units) { onFormChanged() }
    private val intervalChips = Chips(activity, strings(R.array.interval_shortcuts), INTERVAL_SHORTCUTS.size) {
        val (value, unit) = INTERVAL_SHORTCUTS[it]
        update {
            intervalUnits.select(unit.ordinal)
            intervalStepper.edit.setText(value.toString())
        }
    }

    private val endMode = Segmented(
        activity,
        listOf(R.string.mode_duration, R.string.mode_date, R.string.mode_count, R.string.mode_manual).map { string(it) }
    ) { onFormChanged() }
    private val durationStepper = Stepper(activity, string(R.string.mode_duration), 1L, ::onFormChanged)
    private val durationUnits = Segmented(activity, units) { onFormChanged() }
    private val durationChips = Chips(activity, strings(R.array.duration_shortcuts), 3) {
        val (value, unit) = DURATION_SHORTCUTS[it]
        update {
            durationUnits.select(unit.ordinal)
            durationStepper.edit.setText(value.toString())
        }
    }
    private val durationControls = group(durationStepper, durationUnits, durationChips)
    private val endFields = DateTimeFields(activity, R.string.label_end_date, R.string.label_end_time, ::onFormChanged)
    private val countStepper = Stepper(activity, string(R.string.label_target_count), 10L, ::onFormChanged)
    private val countChips = Chips(activity, COUNT_SHORTCUTS.map { "%,d".format(it) }, COUNT_SHORTCUTS.size) {
        countStepper.edit.setText(COUNT_SHORTCUTS[it].toString())
    }
    private val countControls = group(countStepper, countChips)
    private val manualNote = activity.text(string(R.string.manual_notice), 15f, R.color.text_secondary)

    private val home = group(testShotRow, screenRow, deviceRow, powerSettings, previousRow, gap = 0)
    private val editors = mapOf(
        Editor.START to section(R.string.label_start, startMode, startFields),
        Editor.INTERVAL to section(R.string.label_capture_interval, intervalStepper, intervalUnits, intervalChips),
        Editor.END to section(R.string.label_end_condition, endMode, durationControls, endFields, countControls, manualNote),
        Editor.SCREEN to section(R.string.screen_power, screenGroup, shortScreenNote)
    )

    private val startButton = activity.primaryButton(string(R.string.button_start_capture), onStart)
    private val doneButton = activity.doneButton(string(R.string.button_done), ::closeEditor)

    private val header = activity.column().apply {
        setBackgroundColor(activity.getColor(R.color.header))
        addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(activity.heading(string(R.string.new_session), 18f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(
                activity.iconButton(R.drawable.ic_tune, R.string.options_title, onClick = onOpenOptions),
                LinearLayout.LayoutParams(activity.dp(48), activity.dp(48)).apply { marginEnd = -activity.dp(12) }
            )
        })
        addSpaced(startRow, top = 4)
        addSpaced(intervalRow, top = 8)
        addSpaced(endRow, top = 8)
        addSpaced(LinearLayout(activity).apply {
            addView(photosText)
            addView(sizeText, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = activity.dp(12) })
        }, top = 18)
        addSpaced(noteText, top = 4)
    }
    private val lower = activity.column().apply {
        addView(home)
        editors.values.forEach { addView(it) }
    }
    private val scroll = ScrollView(activity).apply {
        isFillViewport = true
        // Otherwise the whole form greys out when it takes keyboard focus.
        defaultFocusHighlightEnabled = false
        addView(activity.column().apply {
            addView(header)
            addView(lower)
        })
    }
    private val footer = activity.column().apply {
        addView(startButton)
        addView(doneButton)
    }
    // Sits behind the status bar outside the scroll, so the form never scrolls under the clock.
    private val statusBar = View(activity).apply { setBackgroundColor(activity.getColor(R.color.header)) }
    val view: LinearLayout = activity.column().apply {
        setBackgroundColor(activity.getColor(R.color.background))
        // The form is restored by hand, so generated view ids must not be matched to old state.
        isSaveFromParentEnabled = false
        addView(statusBar, MATCH_PARENT, 0)
        addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        addView(footer)
    }

    val isEditing: Boolean get() = editor != null

    init {
        applyInsets(Insets.NONE)
    }

    private fun screenTitle(mode: ScreenMode) = string(when (mode) {
        ScreenMode.DIM -> R.string.screen_dim
        ScreenMode.TIMING -> R.string.screen_timing
        ScreenMode.BATTERY -> R.string.screen_battery
    })

    private fun screenChoice(mode: ScreenMode) = RadioButton(activity).apply {
        id = View.generateViewId()
        val note = when (mode) {
            ScreenMode.DIM -> R.string.screen_dim_note
            ScreenMode.TIMING -> R.string.screen_timing_note
            ScreenMode.BATTERY -> R.string.screen_battery_note
        }
        text = buildSpannedString {
            append(screenTitle(mode)).append('\n')
            inSpans(RelativeSizeSpan(0.85f), ForegroundColorSpan(activity.getColor(R.color.text_secondary))) {
                append(string(note))
            }
        }
        typeface = Fonts.medium(activity)
        textSize = 16f
        setTextColor(activity.getColor(R.color.text_primary))
        buttonTintList = ColorStateList.valueOf(activity.getColor(R.color.link))
        setPaddingRelative(activity.dp(8), activity.dp(10), 0, activity.dp(10))
        minHeight = activity.dp(48)
    }

    /** The header colour runs behind the status bar. */
    fun applyInsets(area: Insets) {
        val left = activity.dp(24) + area.left
        val right = activity.dp(24) + area.right
        statusBar.layoutParams = statusBar.layoutParams.apply { height = area.top }
        header.setPadding(left, activity.dp(12), right, activity.dp(18))
        lower.setPadding(left, activity.dp(16), right, activity.dp(16))
        footer.setPadding(left, activity.dp(8), right, activity.dp(16) + area.bottom)
    }

    fun closeEditor() = showEditor(null)

    /** Fills the form for the next session, keeping the settings of the previous one. */
    fun applyDefaults(previous: SessionConfig?) {
        update {
            captureLocks = null
            options.applyDefaults(previous)
            val start = TimeUtils.defaultStartMillis()
            val last = previous?.endCondition
            val duration = if (last is EndCondition.Timed && last.fromDuration) {
                (last.until - previous.startTimeMillis).takeIf { it > 0 && it % 1000L == 0L }
            } else null
            val span = duration ?: DEFAULT_DURATION_MILLIS
            val spanUnit = CapturePeriod.fromDuration(span)
            durationStepper.edit.setText((span / spanUnit.unitMillis).toString())
            durationUnits.select(spanUnit.ordinal)
            countStepper.edit.setText(((last as? EndCondition.Count)?.photos ?: 300).toString())
            startMode.select(0)
            setFields(startFields, start)
            val futureDate = (last as? EndCondition.Timed)?.takeIf { !it.fromDuration && it.until > start }
            setFields(endFields, futureDate?.until ?: (start + CapturePeriod.DAYS.unitMillis))
            // Starting a new open-ended session always requires an explicit choice.
            endMode.select(
                when {
                    last is EndCondition.Count -> EndMode.COUNT
                    futureDate != null -> EndMode.DATE_TIME
                    else -> EndMode.DURATION
                }.ordinal
            )
            val interval = previous?.intervalMillis?.takeIf { it > 0L } ?: CaptureInterval.MINUTES.unitMillis
            val unit = CaptureInterval.fromMillis(interval)
            intervalStepper.edit.setText((interval / unit.unitMillis).toString())
            intervalUnits.select(unit.ordinal)
            screenGroup.check(screenChoices.getValue(previous?.screenMode ?: ScreenMode.DIM).id)
        }
        closeEditor()
    }

    fun save(state: Bundle, includeLocks: Boolean) {
        options.save(state)
        state.putStringArray(KEY_TEXTS, edits().map { it.text.toString() }.toTypedArray())
        state.putIntArray(KEY_CHOICES, choices().map { it.selected }.toIntArray())
        state.putString(KEY_EDITOR, editor?.name)
        state.putString(KEY_SCREEN_MODE, screenMode.name)
        state.putLong(KEY_MEASURED_BYTES, measuredBytes)
        state.putInt(KEY_MEASURED_QUALITY, measuredQuality)
        if (includeLocks) state.putString(KEY_CAPTURE_LOCKS, captureLocks?.encode())
    }

    fun restore(state: Bundle) {
        val texts = state.getStringArray(KEY_TEXTS) ?: return
        update {
            options.restore(state)
            edits().zip(texts).forEach { (edit, text) -> edit.setText(text) }
            state.getIntArray(KEY_CHOICES)?.let { saved ->
                choices().zip(saved.toList()).forEach { (choice, index) -> choice.select(index) }
            }
            val mode = ScreenMode.restore(state.getString(KEY_SCREEN_MODE), state.getBoolean(KEY_BLACKOUT, true))
            screenGroup.check(screenChoices.getValue(mode).id)
            measuredBytes = state.getLong(KEY_MEASURED_BYTES)
            measuredQuality = state.getInt(KEY_MEASURED_QUALITY)
            captureLocks = CaptureLocks.decode(state.getString(KEY_CAPTURE_LOCKS))
        }
        showEditor(Editor.entries.firstOrNull { it.name == state.getString(KEY_EDITOR) })
    }

    /** Refreshes what depends on the clock, the device, or the previous session. */
    fun refresh(previous: SessionConfig?) {
        previousRow.showIf(previous != null)
        if (previous != null) {
            val failed = previous.status == SessionStatus.ERROR
            val summary = string(
                R.string.previous_session_summary, SessionText.status(activity, previous.status),
                Formats.photos(activity, previous.capturedCount.toLong())
            )
            previousRow.show(
                string(R.string.previous_session),
                if (failed) summary + "\n" + SessionText.resultWithHint(activity, previous.lastResult) else summary,
                if (failed) R.drawable.ic_warning else R.drawable.ic_photos,
                if (failed) R.color.danger else R.color.link
            )
        }
        refreshSummary()
    }

    /** Returns null while the form has an error, which is shown under the sentence. */
    fun buildConfig(): SessionConfig? {
        val now = TimeUtils.nowMillis()
        val form = form()
        if (form.error(now) != null) {
            refreshSummary()
            return null
        }
        val start = form.startMillis(now) ?: return null
        val sessionId = options.folder.trim().replace(Regex("""[\\/:*?"<>|]"""), "_")
            .ifBlank { TimeUtils.sessionIdFor(start) }
        return SessionConfig(
            sessionId = sessionId,
            startTimeMillis = start,
            endCondition = form.condition(now) ?: return null,
            intervalMillis = form.intervalMillis ?: return null,
            saveDirectory = File(storageManager.baseDirectory(), sessionId).absolutePath,
            jpegQuality = form.quality ?: return null,
            captureLocks = captureLocks,
            minBatteryPercent = form.minBatteryPercent ?: return null,
            minFreeSpaceBytes = form.minFreeSpaceBytes ?: return null,
            screenMode = screenMode,
            status = SessionStatus.WAITING,
            nextCaptureTimeMillis = start,
            capturedCount = 0,
            lastCaptureTimeMillis = null,
            lastResult = null
        )
    }

    /** The sentence and the estimate as shown, as plain text. */
    fun summary(): String {
        val estimate = listOf(photosText.text, sizeText.text).filter { it.isNotEmpty() }.joinToString(" ")
        return (listOf(startRow, intervalRow, endRow).map { it.sentence } + estimate + noteText.text.toString() +
            listOfNotNull(screenTitle(screenMode), lockSummary()))
            .joinToString("\n")
    }

    private fun lockSummary() = captureLocks?.let { locks ->
        val names = buildList {
            if (locks.exposure != null) add(string(R.string.lock_exposure))
            if (locks.focusDistance != null) add(string(R.string.lock_focus))
            if (locks.whiteBalance != null) add(string(R.string.lock_white_balance))
        }
        string(R.string.test_shot_locked, names.joinToString(string(R.string.lock_separator)))
    }

    val jpegQuality: Int? get() = form().quality

    val bytesPerImage: Long
        get() = if (isMeasured()) measuredBytes else DEFAULT_BYTES_PER_IMAGE

    fun onTestShotTaken(bytes: Long, locks: CaptureLocks? = captureLocks) {
        captureLocks = locks
        measuredBytes = bytes
        measuredQuality = jpegQuality ?: 0
        refreshSummary()
    }

    /** Also called when an advanced setting changes. */
    fun onFormChanged() {
        if (updating) return
        startFields.showIf(startMode.selected == 1)
        val mode = EndMode.entries[endMode.selected]
        durationControls.showIf(mode == EndMode.DURATION)
        endFields.showIf(mode == EndMode.DATE_TIME)
        countControls.showIf(mode == EndMode.COUNT)
        manualNote.showIf(mode == EndMode.MANUAL)
        refreshSummary()
    }

    private fun isMeasured() = measuredBytes > 0L && measuredQuality == options.quality.toIntOrNull()

    private fun form() = SessionForm(
        startLater = startMode.selected == 1,
        startDate = startFields.date.text.toString(),
        startTime = startFields.time.text.toString(),
        interval = intervalStepper.edit.text.toString(),
        intervalUnit = CaptureInterval.entries[intervalUnits.selected],
        endMode = EndMode.entries[endMode.selected],
        duration = durationStepper.edit.text.toString(),
        durationUnit = CapturePeriod.entries[durationUnits.selected],
        endDate = endFields.date.text.toString(),
        endTime = endFields.time.text.toString(),
        count = countStepper.edit.text.toString(),
        jpegQuality = options.quality,
        minBattery = options.minBattery,
        minFreeSpaceGb = options.minFreeSpace
    )

    private fun refreshSummary() {
        val now = TimeUtils.nowMillis()
        val form = form()
        refreshSentence(form, now)
        refreshEditors(form)

        val error = form.error(now)
        startButton.isEnabled = error == null
        val free = StorageUtils.freeSpaceBytes(storageManager.baseDirectory())
        val bytes = if (error != null) {
            photosText.updateText(string(R.string.estimate_unavailable))
            sizeText.updateText("")
            showNote(message(error), warn = true)
            0L
        } else {
            showEstimate(
                form, requireNotNull(form.startMillis(now)), requireNotNull(form.intervalMillis),
                requireNotNull(form.condition(now)), free, now
            )
        }
        val estimate = if (isMeasured()) string(R.string.test_shot_measured, Formats.bytes(measuredBytes)) else null
        val detail = listOfNotNull(lockSummary(), estimate).joinToString("\n")
        testShotRow.show(string(R.string.button_test_shot), detail.ifEmpty { string(R.string.test_shot_note) })
        screenRow.show(string(R.string.screen_power), screenTitle(screenMode))
        shortScreenNote.showIf(form.intervalMillis?.let(CaptureInterval::isShort) == true)
        refreshDevice(form, free, bytes)
    }

    /** Returns the expected size of the session, or 0 when it has no end. */
    private fun showEstimate(
        form: SessionForm, start: Long, interval: Long, end: EndCondition, free: Long, now: Long
    ): Long {
        val photos = end.estimate(start, interval, now)
        if (photos == null) {
            val rate = Formats.rate(activity, interval)
            photosText.updateText(rate.text)
            sizeText.updateText(rate.photos?.let { approximate(SessionMath.estimatedBytes(it, bytesPerImage)) } ?: "")
            showNote(string(R.string.manual_free_space), warn = false)
            return 0L
        }
        val bytes = SessionMath.estimatedBytes(photos, bytesPerImage)
        val count = Formats.photos(activity, photos)
        photosText.updateText(if (end is EndCondition.Count) count else string(R.string.approximate_photos, count))
        sizeText.updateText(approximate(bytes))
        when {
            !hasRoom(form, free, bytes) -> showNote(string(R.string.storage_short), warn = true)
            end is EndCondition.Timed && photos == 1L -> showNote(string(R.string.single_photo), warn = false)
            end is EndCondition.Timed ->
                showNote(string(R.string.ends_at, Formats.moment(activity, end.until, now)), warn = false)
            else -> {
                val last = SessionMath.lastSlot(start, interval, quantity(photos)) ?: start
                showNote(string(R.string.ends_at_earliest, Formats.moment(activity, last, now)), warn = false)
            }
        }
        return bytes
    }

    private fun approximate(bytes: Long) = string(R.string.approximate_size, Formats.bytes(bytes))

    private fun hasRoom(form: SessionForm, free: Long, bytes: Long) = free - (form.minFreeSpaceBytes ?: 0L) >= bytes

    private fun showNote(text: String, warn: Boolean) {
        noteText.updateText(text)
        noteText.setTextColor(activity.getColor(if (warn) R.color.warning else R.color.text_primary))
    }

    private fun refreshSentence(form: SessionForm, now: Long) {
        if (form.startLater) {
            startRow.show(
                R.string.start_later_before to R.string.start_later_after,
                form.startMillis(now)?.let { Formats.moment(activity, it, now) } ?: UNKNOWN,
                R.string.change_start, editor == Editor.START
            )
        } else {
            startRow.show(
                R.string.start_now_before to R.string.start_now_after, string(R.string.start_now_value),
                R.string.change_start, editor == Editor.START
            )
        }
        intervalRow.show(
            R.string.interval_before to R.string.interval_after,
            form.interval.toLongOrNull()?.let { Formats.amount(activity, it, form.intervalUnit.unitMillis) } ?: UNKNOWN,
            R.string.change_interval, editor == Editor.INTERVAL
        )
        val words = when (form.endMode) {
            EndMode.DURATION -> R.string.duration_before to R.string.duration_after
            EndMode.DATE_TIME -> R.string.until_date_before to R.string.until_date_after
            EndMode.COUNT -> R.string.until_count_before to R.string.until_count_after
            EndMode.MANUAL -> R.string.until_manual_before to R.string.until_manual_after
        }
        val value = when (form.endMode) {
            EndMode.DURATION ->
                form.duration.toLongOrNull()?.let { Formats.amount(activity, it, form.durationUnit.unitMillis) }
            EndMode.DATE_TIME ->
                DateTimeInput.toMillis(form.endDate, form.endTime)?.let { Formats.moment(activity, it, now) }
            EndMode.COUNT -> form.count.toLongOrNull()?.let { Formats.photos(activity, it) }
            EndMode.MANUAL -> string(R.string.until_manual_value)
        }
        endRow.show(words, value ?: UNKNOWN, R.string.change_end, editor == Editor.END)
    }

    private fun refreshEditors(form: SessionForm) {
        val interval = form.interval.toLongOrNull() ?: 0L
        intervalStepper.maximum =
            if (form.intervalUnit == CaptureInterval.SECONDS) CaptureInterval.secondsRange.last else Stepper.MAX_VALUE
        intervalStepper.showUnit(Formats.unit(activity, interval, form.intervalUnit.unitMillis))
        intervalChips.highlight(INTERVAL_SHORTCUTS.indexOf(interval to form.intervalUnit))
        val duration = form.duration.toLongOrNull() ?: 0L
        durationStepper.showUnit(Formats.unit(activity, duration, form.durationUnit.unitMillis))
        durationChips.highlight(DURATION_SHORTCUTS.indexOf(duration to form.durationUnit))
        val count = form.count.toLongOrNull() ?: 0L
        countStepper.showUnit(activity.resources.getQuantityString(R.plurals.unit_photos, quantity(count)))
        countChips.highlight(COUNT_SHORTCUTS.indexOf(count))
    }

    private fun refreshDevice(form: SessionForm, free: Long, bytes: Long) {
        val battery = BatteryUtils.batteryPercentOrNull(activity)
        val pluggedIn = BatteryUtils.isCharging(activity)
        val minimum = form.minBatteryPercent ?: 0
        val reserve = form.minFreeSpaceBytes ?: 0L
        val powerLimited = !OptionsPanel.isPowerExempt(activity)
        val interval = form.intervalMillis
        val exactUnavailable = screenMode == ScreenMode.TIMING && interval != null &&
            !CaptureInterval.isShort(interval) && !scheduler.canUseExactAlarm()
        val delayTip = screenMode == ScreenMode.BATTERY && interval != null && interval < DOZE_SAFE_INTERVAL_MILLIS

        val lowBattery = battery != null && battery < minimum
        val lowStorage = !hasRoom(form, free, bytes)
        val warning = lowBattery || lowStorage || exactUnavailable || powerLimited
        val details = buildList {
            val level = battery?.let { string(R.string.device_battery, it) } ?: string(R.string.device_battery_unknown)
            add(string(if (pluggedIn) R.string.device_plugged else R.string.device_unplugged, level, Formats.bytes(free)))
            if (lowBattery) {
                add(string(if (pluggedIn) R.string.check_battery_low else R.string.check_plug_in, minimum))
            }
            if (free < reserve) {
                add(string(R.string.check_storage_minimum, Formats.bytes(reserve)))
            } else if (lowStorage) {
                add(string(R.string.check_storage_low, Formats.bytes(bytes), Formats.bytes(free - reserve)))
            }
            if (delayTip) add(string(R.string.check_screen_off))
            when {
                exactUnavailable && powerLimited -> add(string(R.string.check_exact_power))
                exactUnavailable -> add(string(R.string.check_exact_unavailable))
                powerLimited -> add(string(R.string.check_power_limited))
            }
            if (!pluggedIn && !warning && !delayTip) add(string(R.string.check_not_charging))
        }
        val (icon, color) = when {
            warning -> R.drawable.ic_warning to R.color.warning
            !pluggedIn || delayTip || battery == null -> R.drawable.ic_info to R.color.text_secondary
            else -> R.drawable.ic_check to R.color.link
        }
        deviceRow.show(string(R.string.device_status), details.joinToString("\n"), icon, color)
        powerSettings.showIf(powerLimited)
    }

    private fun message(error: FormError): String {
        val seconds = CaptureInterval.secondsRange
        return when (error) {
            FormError.START_FORMAT -> string(R.string.validation_start_format)
            FormError.START_PAST -> string(R.string.validation_start_past)
            FormError.INTERVAL -> string(R.string.validation_interval_positive)
            FormError.INTERVAL_SECONDS -> string(R.string.validation_interval_seconds, seconds.first, seconds.last)
            FormError.DURATION -> string(R.string.validation_duration)
            FormError.END_FORMAT -> string(R.string.validation_end_format)
            FormError.END_ORDER -> string(R.string.validation_end_after_start)
            FormError.COUNT -> string(R.string.validation_count)
            FormError.JPEG_QUALITY -> string(R.string.validation_jpeg_quality)
            FormError.MIN_BATTERY -> string(R.string.validation_battery)
            FormError.MIN_FREE_SPACE -> string(R.string.validation_free_space)
        }
    }

    private fun toggle(target: Editor) = showEditor(if (editor == target) null else target)

    private fun showEditor(target: Editor?) {
        if (target != editor) {
            view.findFocus()?.clearFocus()
            activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken, 0)
        }
        editor = target
        home.showIf(target == null)
        editors.forEach { (key, section) -> section.showIf(key == target) }
        startButton.showIf(target == null)
        doneButton.showIf(target != null)
        onFormChanged()
        onEditorChanged()
    }

    private fun ensureFutureStart() {
        val start = DateTimeInput.toMillis(startFields.date.text.toString(), startFields.time.text.toString())
        if (start == null || start < TimeUtils.nowMillis()) setFields(startFields, TimeUtils.defaultStartMillis())
    }

    private fun setFields(fields: DateTimeFields, millis: Long) {
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())
        fields.set(at.toLocalDate(), at.toLocalTime())
    }

    /** Applies several changes before anything is recalculated. */
    private fun update(change: () -> Unit) {
        updating = true
        change()
        updating = false
        onFormChanged()
    }

    private fun edits() = listOf(
        startFields.date, startFields.time, endFields.date, endFields.time,
        intervalStepper.edit, durationStepper.edit, countStepper.edit
    )

    private fun choices() = listOf(startMode, intervalUnits, endMode, durationUnits)

    private fun group(vararg views: View, gap: Int = 12) = activity.column().apply {
        views.forEachIndexed { index, view -> addSpaced(view, if (index == 0) 0 else gap) }
    }

    private fun section(title: Int, vararg views: View) =
        group(activity.heading(string(title), 16f), *views).apply { visibility = View.GONE }

    private fun string(id: Int, vararg args: Any): String = activity.getString(id, *args)

    private fun strings(id: Int) = activity.resources.getStringArray(id).toList()

    companion object {
        private const val UNKNOWN = "—"
        private const val DEFAULT_BYTES_PER_IMAGE = 2_000_000L
        private const val DEFAULT_DURATION_MILLIS = 30L * 60L * 1000L
        private const val DOZE_SAFE_INTERVAL_MILLIS = 10L * 60L * 1000L

        // In the order of R.array.interval_shortcuts and R.array.duration_shortcuts.
        private val INTERVAL_SHORTCUTS = listOf(
            10L to CaptureInterval.SECONDS, 1L to CaptureInterval.MINUTES, 30L to CaptureInterval.MINUTES,
            1L to CaptureInterval.HOURS, 1L to CaptureInterval.DAYS
        )
        private val DURATION_SHORTCUTS = listOf(
            30L to CapturePeriod.MINUTES, 1L to CapturePeriod.HOURS, 1L to CapturePeriod.DAYS,
            7L to CapturePeriod.DAYS, 30L to CapturePeriod.DAYS, 365L to CapturePeriod.DAYS
        )
        private val COUNT_SHORTCUTS = listOf(100L, 300L, 600L, 1000L)

        private const val KEY_TEXTS = "form_texts"
        private const val KEY_CHOICES = "form_choices"
        private const val KEY_EDITOR = "form_editor"
        private const val KEY_BLACKOUT = "form_blackout"
        private const val KEY_SCREEN_MODE = "form_screen_mode"
        private const val KEY_MEASURED_BYTES = "measured_bytes"
        private const val KEY_MEASURED_QUALITY = "measured_quality"
        private const val KEY_CAPTURE_LOCKS = "form_capture_locks"
    }
}
