package com.example.longintervalcamera.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Toast
import com.example.longintervalcamera.R
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionRepository
import java.math.BigDecimal

/** Settings that rarely change: where and how photos are saved, when to hold back, and the app's look. */
class OptionsPanel(private val activity: Activity, private val onChange: () -> Unit) {
    private val folderEdit = activity.plainEdit(string(R.string.label_save_folder_name), InputType.TYPE_CLASS_TEXT, ::changed).apply {
        setHint(R.string.folder_auto_hint)
        background = activity.shape(activity.getColor(R.color.card), 14)
        setPadding(activity.dp(14), 0, activity.dp(14), 0)
    }
    private val qualityEdit = number(R.string.label_jpeg_quality, 3)
    private val batteryEdit = number(R.string.label_min_battery_percent, 3)
    private val freeSpaceEdit = number(R.string.label_min_free_space_gb, 6, InputType.TYPE_NUMBER_FLAG_DECIMAL)
    private val qualitySlider = SeekBar(activity).apply {
        max = 99
        contentDescription = string(R.string.label_jpeg_quality)
        minimumHeight = activity.dp(40)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) qualityEdit.setText((progress + 1).toString())
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }
    private val powerRow = ListRow(activity, R.drawable.ic_warning, { openPowerSettings(activity) })

    val view: LinearLayout = activity.column().apply {
        setPadding(activity.dp(24), activity.dp(20), activity.dp(24), activity.dp(24))
        addView(section(R.string.options_photos))
        addSpaced(title(R.string.label_save_folder_name), top = 14)
        addSpaced(folderEdit, top = 6)
        addSpaced(valueRow(R.string.label_jpeg_quality, R.string.jpeg_quality_note, boxed(qualityEdit, null)), top = 16)
        addView(qualitySlider, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        addSpaced(section(R.string.options_limits), top = 24)
        addSpaced(valueRow(R.string.low_battery_title, R.string.low_battery_note, boxed(batteryEdit, "%")), top = 12)
        addSpaced(valueRow(R.string.low_space_title, R.string.low_space_note, boxed(freeSpaceEdit, "GB")), top = 12)

        addSpaced(section(R.string.options_app), top = 28)
        addSpaced(title(R.string.label_theme), top = 14)
        addSpaced(Segmented(activity, activity.resources.getStringArray(R.array.app_themes).toList()) {
            val chosen = AppTheme.entries[it]
            if (chosen != AppTheme.current(activity)) AppTheme.choose(activity, chosen)
        }.apply { select(AppTheme.current(activity).ordinal) }, top = 8)
        addSpaced(powerRow, top = 8)
    }

    val folder: String get() = folderEdit.text.toString()
    val quality: String get() = qualityEdit.text.toString()
    val minBattery: String get() = batteryEdit.text.toString()
    val minFreeSpace: String get() = freeSpaceEdit.text.toString()

    fun applyDefaults(previous: SessionConfig?) {
        // Left blank, the folder is named after the start time, so each session gets its own.
        folderEdit.setText("")
        qualityEdit.setText((previous?.jpegQuality ?: 90).toString())
        batteryEdit.setText((previous?.minBatteryPercent ?: 10).toString())
        val bytes = previous?.minFreeSpaceBytes ?: SessionRepository.DEFAULT_MIN_FREE_SPACE_BYTES
        freeSpaceEdit.setText(BigDecimal.valueOf(bytes, 9).stripTrailingZeros().toPlainString())
    }

    fun refresh() {
        val exempt = isPowerExempt(activity)
        powerRow.show(
            string(R.string.button_open_power_settings),
            string(if (exempt) R.string.check_power_ok else R.string.check_power_limited),
            if (exempt) R.drawable.ic_check else R.drawable.ic_warning,
            if (exempt) R.color.link else R.color.warning
        )
    }

    fun save(state: Bundle) = state.putStringArray(KEY, edits().map { it.text.toString() }.toTypedArray())

    fun restore(state: Bundle) {
        state.getStringArray(KEY)?.let { texts -> edits().zip(texts).forEach { (edit, text) -> edit.setText(text) } }
    }

    private fun edits() = listOf(folderEdit, qualityEdit, batteryEdit, freeSpaceEdit)

    private fun changed() {
        val value = qualityEdit.text.toString().toIntOrNull()
        if (value != null && value in 1..100) qualitySlider.progress = value - 1
        onChange()
    }

    private fun number(label: Int, digits: Int, flags: Int = 0): EditText =
        activity.plainEdit(string(label), InputType.TYPE_CLASS_NUMBER or flags, { numberChanged() }).apply {
            filters = typedFilters(digits)
            typeface = Fonts.black(activity)
            textSize = 22f
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            minWidth = activity.dp(48)
        }

    // Fields report their first text while this panel is still being built.
    private fun numberChanged() {
        @Suppress("SENSELESS_COMPARISON")
        if (view != null) changed()
    }

    private fun boxed(edit: EditText, unit: String?) = LinearLayout(activity).apply {
        isBaselineAligned = true
        background = activity.shape(activity.getColor(R.color.card), 14)
        setPadding(activity.dp(14), 0, activity.dp(14), 0)
        addView(edit, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        if (unit != null) {
            addView(activity.text(unit, 15f, bold = true), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginStart = activity.dp(6)
            })
        }
        setOnClickListener { edit.requestFocus() }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun valueRow(title: Int, note: Int, value: View) = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(activity.column().apply {
            addView(title(title))
            addSpaced(activity.text(string(note), 13f, R.color.text_secondary), top = 2)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = activity.dp(12) })
        addView(value)
    }

    private fun section(text: Int) = activity.heading(string(text), 14f).apply {
        typeface = Fonts.bold(activity)
        setTextColor(activity.getColor(R.color.text_secondary))
    }

    private fun title(text: Int) = activity.text(string(text), 16f, bold = true)

    private fun string(id: Int) = activity.getString(id)

    companion object {
        private const val KEY = "options_texts"

        fun isPowerExempt(activity: Activity): Boolean = activity.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(activity.packageName)

        fun openPowerSettings(activity: Activity) {
            runCatching { activity.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                .onFailure { Toast.makeText(activity, R.string.power_settings_unavailable, Toast.LENGTH_LONG).show() }
        }
    }
}
