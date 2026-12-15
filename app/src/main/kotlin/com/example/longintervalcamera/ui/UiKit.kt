package com.example.longintervalcamera.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.longintervalcamera.R

// Small building blocks shared by the screens. Sizes are minimums so large font settings can grow them.

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun Context.text(
    value: CharSequence = "",
    size: Float = 15f,
    color: Int = R.color.text_primary,
    bold: Boolean = false
): TextView = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(getColor(color))
    if (bold) setTypeface(typeface, Typeface.BOLD)
}

fun Context.heading(value: CharSequence): TextView = text(value, size = 20f, bold = true).apply {
    ViewCompat.setAccessibilityHeading(this, true)
}

fun Context.column(padding: Int = 0): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
}

fun Context.card(): LinearLayout = column(padding = 14).apply {
    background = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(getColor(R.color.card))
    }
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

fun Context.primaryButton(label: CharSequence, onClick: () -> Unit): Button =
    styledButton(android.R.style.Widget_Material_Button_Colored, label, onClick).apply {
        textSize = 16f
        setTextColor(getColor(R.color.on_accent))
    }

fun Context.secondaryButton(label: CharSequence, onClick: () -> Unit): Button =
    styledButton(android.R.style.Widget_Material_Button, label, onClick)

fun Context.textButton(label: CharSequence, color: Int = R.color.link, onClick: () -> Unit): Button =
    styledButton(android.R.style.Widget_Material_Button_Borderless, label, onClick).apply {
        setTextColor(getColor(color))
    }

private fun Context.styledButton(style: Int, label: CharSequence, onClick: () -> Unit): Button =
    Button(this, null, 0, style).apply {
        text = label
        isAllCaps = false
        minHeight = dp(48)
        setOnClickListener { onClick() }
    }

fun View.showIf(visible: Boolean) {
    val target = if (visible) View.VISIBLE else View.GONE
    if (visibility != target) visibility = target
}

/** Avoids needless layout passes and screen-reader events on periodic refreshes. */
fun TextView.updateText(value: CharSequence) {
    if (!text.contentEquals(value)) text = value
}

fun View.padForSystemBars() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val area = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.ime()
        )
        view.setPadding(area.left, area.top, area.right, area.bottom)
        insets
    }
}
