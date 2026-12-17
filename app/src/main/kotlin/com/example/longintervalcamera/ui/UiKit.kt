package com.example.longintervalcamera.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.longintervalcamera.R

// Small building blocks shared by the screens. Sizes are minimums so large font settings can grow them.

object Fonts {
    private val loaded = mutableMapOf<Int, Typeface>()

    fun medium(context: Context) = font(context, R.font.zen_maru_gothic_medium)
    fun bold(context: Context) = font(context, R.font.zen_maru_gothic_bold)
    fun black(context: Context) = font(context, R.font.zen_maru_gothic_black)

    /** For the session screen, where the numbers are read from a distance. */
    fun digits(context: Context) = font(context, R.font.saira_semi_condensed_semibold)
    fun digitsMedium(context: Context) = font(context, R.font.saira_semi_condensed_medium)

    private fun font(context: Context, id: Int) = loaded.getOrPut(id) { context.resources.getFont(id) }
}

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

/** Pixels for display text, which is large already and grows only a little with the font setting. */
fun Context.displayPx(value: Int): Float =
    value * resources.displayMetrics.density * resources.configuration.fontScale.coerceIn(0.85f, 1.3f)

fun Context.text(
    value: CharSequence = "",
    size: Float = 15f,
    color: Int = R.color.text_primary,
    bold: Boolean = false,
    font: Typeface = if (bold) Fonts.bold(this) else Fonts.medium(this)
): TextView = TextView(this).apply {
    text = value
    textSize = size
    typeface = font
    includeFontPadding = false
    setTextColor(getColor(color))
}

fun Context.heading(value: CharSequence, size: Float = 20f): TextView =
    text(value, size, font = Fonts.black(this)).apply { ViewCompat.setAccessibilityHeading(this, true) }

fun Context.column(padding: Int = 0): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
}

/** Lays views out side by side with equal widths. */
fun Context.evenRow(vararg views: View): LinearLayout = LinearLayout(this).apply {
    gravity = Gravity.TOP
    views.forEachIndexed { index, view ->
        addView(view, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            if (index > 0) marginStart = dp(8)
        })
    }
}

fun LinearLayout.addSpaced(view: View, top: Int = 12) {
    addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(top) })
}

fun Context.shape(color: Int, radius: Int, outline: Int? = null): GradientDrawable = GradientDrawable().apply {
    cornerRadius = dp(radius).toFloat()
    setColor(color)
    if (outline != null) setStroke(dp(2), outline)
}

/** Adds touch feedback that stays inside the rounded corners. */
fun Context.pressable(content: Drawable?, radius: Int, ink: Int = getColor(R.color.text_primary)): Drawable =
    RippleDrawable(ColorStateList.valueOf(ink and 0xFFFFFF or 0x30000000), content, shape(-1, radius))

fun Context.primaryButton(label: CharSequence, onClick: () -> Unit): Button =
    pillButton(label, R.color.accent, R.color.on_accent, onClick)

/** Confirms an edit, as opposed to starting something. */
fun Context.doneButton(label: CharSequence, onClick: () -> Unit): Button =
    pillButton(label, R.color.value_active, R.color.on_value_active, onClick)

fun Context.pillButton(label: CharSequence, color: Int, textColor: Int, onClick: () -> Unit): Button =
    baseButton(label, onClick).apply {
        textSize = 18f
        typeface = Fonts.black(context)
        minHeight = dp(58)
        setTextColor(enabledColors(getColor(textColor), getColor(R.color.on_disabled)))
        val fill = shape(0, 29).apply { setColor(enabledColors(getColor(color), getColor(R.color.disabled))) }
        background = pressable(fill, 29, getColor(textColor))
    }

fun Context.secondaryButton(label: CharSequence, onClick: () -> Unit): Button = baseButton(label, onClick).apply {
    setTextColor(enabledColors(getColor(R.color.link), getColor(R.color.on_disabled)))
    background = pressable(shape(getColor(R.color.card), 24), 24)
}

fun Context.baseButton(label: CharSequence, onClick: () -> Unit): Button =
    Button(this, null, 0, android.R.style.Widget_Material_Button_Borderless).apply {
        text = label
        textSize = 15f
        typeface = Fonts.bold(context)
        includeFontPadding = false
        isAllCaps = false
        letterSpacing = 0f
        stateListAnimator = null
        minWidth = 0
        minimumWidth = 0
        minHeight = dp(48)
        setPadding(dp(8), dp(4), dp(8), dp(4))
        setOnClickListener { onClick() }
    }

fun Context.iconButton(icon: Int, description: Int, color: Int = R.color.text_primary, onClick: () -> Unit): ImageButton =
    ImageButton(this).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(getColor(color))
        scaleType = ImageView.ScaleType.CENTER
        background = pressable(null, 24)
        contentDescription = getString(description)
        minimumWidth = dp(48)
        minimumHeight = dp(48)
        setOnClickListener { onClick() }
    }

fun Context.iconView(icon: Int, color: Int): ImageView = ImageView(this).apply {
    setImageResource(icon)
    imageTintList = ColorStateList.valueOf(getColor(color))
    scaleType = ImageView.ScaleType.CENTER
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

private fun enabledColors(enabled: Int, disabled: Int) =
    ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(disabled, enabled))

fun View.showIf(visible: Boolean) {
    val target = if (visible) View.VISIBLE else View.GONE
    if (visibility != target) visibility = target
}

/** Avoids needless layout passes and screen-reader events on periodic refreshes. */
fun TextView.updateText(value: CharSequence) {
    if (!text.contentEquals(value)) text = value
}

fun systemBarInsets(insets: WindowInsetsCompat) = insets.getInsets(
    WindowInsetsCompat.Type.systemBars() or
        WindowInsetsCompat.Type.displayCutout() or
        WindowInsetsCompat.Type.ime()
)

fun View.padForSystemBars() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val area = systemBarInsets(insets)
        view.setPadding(area.left, area.top, area.right, area.bottom)
        insets
    }
}
