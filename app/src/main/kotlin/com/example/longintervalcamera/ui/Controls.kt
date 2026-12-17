package com.example.longintervalcamera.ui

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextPaint
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import com.example.longintervalcamera.R
import com.example.longintervalcamera.util.DateTimeInput
import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalTime

/** One line of the sentence that describes a session: a large value to tap, with plain words around it. */
class SentenceRow(context: Context, onClick: () -> Unit) : LinearLayout(context) {
    private val before = word()
    private val value = context.baseButton("", onClick).apply {
        typeface = Fonts.black(context)
        minHeight = context.dp(56)
        setSingleLine()
        setPadding(context.dp(14), 0, context.dp(14), 0)
    }
    private val after = word()
    private val fullSize = context.displayPx(42)

    init {
        gravity = Gravity.CENTER_VERTICAL
        addView(before, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = context.dp(GAP) })
        addView(value, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(after, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(GAP) })
    }

    /** The line as it reads, for places that cannot show the layout. */
    val sentence: String
        get() = listOf(before, value, after).map { it.text }.filter { it.isNotEmpty() }.joinToString(" ")

    fun show(words: Pair<Int, Int>, text: CharSequence, action: Int, active: Boolean) {
        listOf(before to words.first, after to words.second).forEach { (view, id) ->
            view.updateText(context.getString(id))
            view.showIf(view.text.isNotEmpty())
        }
        value.updateText(text)
        value.contentDescription = context.getString(R.string.sentence_value_description, text, context.getString(action))
        if (value.isSelected != active || value.background == null || value.tag == null) {
            value.tag = true
            value.isSelected = active
            val ink = context.getColor(if (active) R.color.on_value_active else R.color.link)
            value.setTextColor(ink)
            val fill = context.getColor(if (active) R.color.value_active else R.color.value)
            value.background = context.pressable(context.shape(fill, 16), 16, ink)
        }
    }

    // Long values shrink so that the line never wraps in the middle of a number.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val words = listOf(before, after).filter { it.visibility == View.VISIBLE }
            .sumOf { (it.paint.measureText(it.text.toString()) + context.dp(GAP)).toDouble() }
        val room = MeasureSpec.getSize(widthMeasureSpec) - words - value.paddingLeft - value.paddingRight - context.dp(2)
        val wanted = TextPaint(value.paint).apply { textSize = fullSize }.measureText(value.text.toString())
        val size = if (wanted <= room) fullSize else (fullSize * room / wanted).toFloat().coerceAtLeast(context.displayPx(16))
        if (kotlin.math.abs(value.textSize - size) > 0.5f) value.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun word() = context.text(bold = true).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, context.displayPx(24))
    }

    private companion object {
        const val GAP = 10
    }
}

/** A row of exclusive choices. */
class Segmented(context: Context, labels: List<String>, private val onPick: (Int) -> Unit) : LinearLayout(context) {
    private val buttons = labels.mapIndexed { index, label ->
        context.choiceButton(label) { select(index); onPick(index) }
    }
    var selected = -1
        private set

    init {
        setPadding(context.dp(4), context.dp(4), context.dp(4), context.dp(4))
        background = context.shape(context.getColor(R.color.card), 16)
        // Longer labels get more room, without squeezing the short ones.
        buttons.forEachIndexed { index, button ->
            addView(button, LayoutParams(0, context.dp(44), labels[index].length.coerceIn(5, 16) + 3f))
        }
    }

    fun select(index: Int) {
        if (index == selected) return
        selected = index
        buttons.forEachIndexed { i, button ->
            val on = i == index
            button.isSelected = on
            val ink = context.getColor(if (on) R.color.on_accent else R.color.text_primary)
            button.setTextColor(ink)
            val fill = if (on) context.shape(context.getColor(R.color.accent), 12) else null
            button.background = context.pressable(fill, 12, ink)
        }
    }
}

/** Shortcuts for common values. None is highlighted once the value differs from all of them. */
class Chips(context: Context, labels: List<String>, columns: Int, onPick: (Int) -> Unit) : LinearLayout(context) {
    private val buttons = labels.mapIndexed { index, label ->
        context.choiceButton(label) { onPick(index) }.apply { setTextColor(context.getColor(R.color.link)) }
    }
    private var shown = NOTHING_SHOWN

    init {
        orientation = VERTICAL
        buttons.chunked(columns).forEachIndexed { index, row ->
            addSpaced(context.evenRow(*row.toTypedArray()), if (index == 0) 0 else 8)
        }
        buttons.forEach { it.layoutParams = it.layoutParams.apply { height = context.dp(44) } }
        highlight(-1)
    }

    fun highlight(index: Int) {
        if (index == shown) return
        shown = index
        buttons.forEachIndexed { i, button ->
            button.isSelected = i == index
            val line = context.getColor(if (i == index) R.color.accent else R.color.outline)
            button.background = context.pressable(context.shape(0, 22, line), 22)
        }
    }

    private companion object {
        const val NOTHING_SHOWN = -2
    }
}

private fun Context.choiceButton(label: String, onClick: () -> Unit): Button = baseButton(label, onClick).apply {
    minHeight = 0
    minimumHeight = 0
    maxLines = 1
    setPadding(dp(3), 0, dp(3), 0)
    setAutoSizeTextTypeUniformWithConfiguration(9, 15, 1, TypedValue.COMPLEX_UNIT_SP)
}

/** A number that can be typed, or moved with the buttons beside it. */
class Stepper(context: Context, label: String, private val step: Long, onChange: () -> Unit) : LinearLayout(context) {
    var maximum = MAX_VALUE
    val edit = context.numberEdit(label, MAX_DIGITS, onChange).apply {
        typeface = Fonts.black(context)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, context.displayPx(46))
        gravity = Gravity.CENTER
        minWidth = context.dp(72)
        minHeight = context.dp(56)
        val line = LayerDrawable(arrayOf(GradientDrawable().apply { setColor(context.getColor(R.color.accent)) }))
        line.setLayerGravity(0, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL)
        line.setLayerHeight(0, context.dp(3))
        background = line
        setPadding(context.dp(6), 0, context.dp(6), context.dp(3))
    }
    private val unit = context.text(size = 18f, font = Fonts.black(context))

    init {
        gravity = Gravity.CENTER_VERTICAL
        addView(roundButton("−", R.string.decrease) { move(up = false) })
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER
            isBaselineAligned = true
            addView(edit, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            addView(unit, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(6) })
        }, LayoutParams(0, WRAP_CONTENT, 1f))
        addView(roundButton("+", R.string.increase) { move(up = true) })
    }

    fun showUnit(text: CharSequence) = unit.updateText(text)

    /** Goes to the next multiple of the step, so that 1 leads to 10 and not to 11. */
    private fun move(up: Boolean) {
        val value = edit.text.toString().toLongOrNull() ?: 0L
        val target = if (up) (value / step + 1) * step else ((value + step - 1) / step - 1) * step
        edit.setText(target.coerceIn(1L, maximum).toString())
        edit.setSelection(edit.length())
    }

    private fun roundButton(sign: String, description: Int, onClick: () -> Unit) = context.baseButton(sign, onClick).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 28f)
        setPadding(0, 0, 0, 0)
        setTextColor(context.getColor(R.color.link))
        background = context.pressable(context.shape(context.getColor(R.color.card), 28), 28)
        contentDescription = context.getString(description)
        layoutParams = LayoutParams(context.dp(56), context.dp(56))
    }

    companion object {
        private const val MAX_DIGITS = 9
        const val MAX_VALUE = 999_999_999L
    }
}

/** A date and a time, each typed or chosen from a calendar and a clock. */
class DateTimeFields(
    private val activity: Activity, dateLabel: Int, timeLabel: Int, onChange: () -> Unit
) : LinearLayout(activity) {
    private val separator = activity.getString(R.string.date_separator)
    val date = field(dateLabel, InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE, 10, onChange)
    val time = field(timeLabel, InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME, 5, onChange)

    init {
        addView(boxed(R.string.label_date, date, R.drawable.ic_calendar, R.string.choose_date, ::pickDate),
            LayoutParams(0, WRAP_CONTENT, 1.45f))
        addView(boxed(R.string.label_time, time, R.drawable.ic_clock, R.string.choose_time, ::pickTime),
            LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = activity.dp(10) })
    }

    fun set(day: LocalDate, clock: LocalTime) {
        date.setText(DateTimeInput.formatDate(day, separator))
        time.setText(DateTimeInput.formatTime(clock))
    }

    private fun pickDate() {
        val shown = DateTimeInput.parseDate(date.text.toString()) ?: LocalDate.now()
        DatePickerDialog(activity, { _, year, month, day ->
            date.setText(DateTimeInput.formatDate(LocalDate.of(year, month + 1, day), separator))
        }, shown.year, shown.monthValue - 1, shown.dayOfMonth).apply {
            datePicker.minDate = System.currentTimeMillis() - 1_000L
        }.show()
    }

    private fun pickTime() {
        val shown = DateTimeInput.parseTime(time.text.toString()) ?: LocalTime.now()
        TimePickerDialog(activity, { _, hour, minute ->
            time.setText(DateTimeInput.formatTime(LocalTime.of(hour, minute)))
        }, shown.hour, shown.minute, true).show()
    }

    private fun field(label: Int, type: Int, length: Int, onChange: () -> Unit) =
        activity.plainEdit(activity.getString(label), type, onChange).apply {
            filters = typedFilters(length)
            textSize = 18f
            maxLines = 1
        }

    private fun boxed(label: Int, edit: EditText, icon: Int, pickLabel: Int, pick: () -> Unit) = activity.column().apply {
        addView(activity.text(activity.getString(label), 13f, R.color.text_secondary, bold = true))
        addSpaced(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = activity.shape(activity.getColor(R.color.card), 16)
            setPadding(activity.dp(12), 0, 0, 0)
            addView(edit, LayoutParams(0, WRAP_CONTENT, 1f))
            addView(activity.iconButton(icon, pickLabel, R.color.link, pick), LayoutParams(activity.dp(44), activity.dp(56)))
        }, top = 6)
    }
}

/** An icon, a title with a line under it, and something at the end. Tappable when it has an action. */
class ListRow(context: Context, icon: Int, onClick: (() -> Unit)?, end: View? = null) : LinearLayout(context) {
    private val image = context.iconView(icon, R.color.link)
    private val title = context.text(size = 16f, bold = true)
    private val detail = context.text(size = 13f, color = R.color.text_secondary)

    init {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.dp(62)
        addView(image, LayoutParams(context.dp(24), context.dp(24)))
        addView(context.column().apply {
            addView(title)
            addView(detail, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(2) })
        }, LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = context.dp(14)
            marginEnd = context.dp(8)
        })
        if (end != null) addView(end)
        if (onClick != null) {
            addView(context.iconView(R.drawable.ic_chevron, R.color.text_primary))
            background = context.pressable(null, 12)
            setOnClickListener { onClick() }
        }
    }

    fun show(title: CharSequence, detail: CharSequence, icon: Int? = null, color: Int = R.color.link) {
        this.title.updateText(title)
        this.detail.updateText(detail)
        if (icon != null && image.tag != icon) {
            image.tag = icon
            image.setImageResource(icon)
            image.imageTintList = ColorStateList.valueOf(context.getColor(color))
        }
    }
}

fun Context.pillSwitch(description: CharSequence, onChange: () -> Unit): Switch = Switch(this).apply {
    val checked = intArrayOf(android.R.attr.state_checked)
    trackDrawable = GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        setSize(dp(56), dp(32))
        color = ColorStateList(arrayOf(checked, intArrayOf()), intArrayOf(getColor(R.color.accent), getColor(R.color.switch_off)))
    }
    trackTintList = null
    thumbDrawable = InsetDrawable(GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setSize(dp(24), dp(24))
        setColor(getColor(R.color.on_accent))
    }, dp(4))
    thumbTintList = null
    switchMinWidth = dp(56)
    minHeight = dp(48)
    contentDescription = description
    setOnCheckedChangeListener { _, _ -> onChange() }
}

fun Context.numberEdit(label: String, digits: Int, onChange: () -> Unit): EditText =
    plainEdit(label, InputType.TYPE_CLASS_NUMBER, onChange).apply {
        filters = typedFilters(digits)
    }

fun Context.plainEdit(label: String, type: Int, onChange: () -> Unit): EditText = EditText(this).apply {
    id = View.generateViewId()
    inputType = type
    setSingleLine(true)
    imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
    typeface = Fonts.bold(context)
    includeFontPadding = false
    textSize = 16f
    minHeight = dp(52)
    background = null
    setPadding(0, 0, 0, 0)
    setTextColor(getColor(R.color.text_primary))
    setHintTextColor(getColor(R.color.text_secondary))
    setAccessibilityDelegate(LabelledField(label))
    addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = onChange()
        override fun afterTextChanged(s: Editable?) = Unit
    })
}

/** Japanese keyboards may send full-width digits, which number fields would otherwise drop. */
fun typedFilters(length: Int): Array<InputFilter> = arrayOf(
    InputFilter { source, start, end, _, _, _ ->
        val typed = source.subSequence(start, end).toString()
        Normalizer.normalize(typed, Normalizer.Form.NFKC).takeIf { it != typed }
    },
    InputFilter.LengthFilter(length)
)

/** Names a field for screen readers without hiding what was typed in it. */
private class LabelledField(private val label: String) : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.hintText = label
    }
}
