package com.example.longintervalcamera.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import com.example.longintervalcamera.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The wait for the next photo, as sixty ticks that go out one by one around the remaining time. */
class RingView(context: Context) : FrameLayout(context) {
    private val label = context.text(size = 13f, color = R.color.session_text, font = Fonts.digitsMedium(context))
    private val value = context.text(color = R.color.session_text, font = Fonts.digits(context))
    private val time = context.text(size = 16f, color = R.color.session_text, font = Fonts.digitsMedium(context))
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = context.dp(3).toFloat() }
    private var lit = 0

    init {
        setWillNotDraw(false)
        listOf(label, value, time).forEach {
            it.gravity = Gravity.CENTER
            it.maxLines = 2
        }
        addView(context.column().apply {
            gravity = Gravity.CENTER
            listOf(label, value, time).forEach { addView(it, MATCH_PARENT, WRAP_CONTENT) }
            setPadding(context.dp(22), 0, context.dp(22), 0)
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
    }

    /** [fraction] is the share of the interval still to wait. */
    fun show(labelText: CharSequence, valueText: String, timeText: CharSequence, fraction: Float) {
        label.updateText(labelText)
        label.showIf(labelText.isNotEmpty())
        time.updateText(timeText)
        time.showIf(timeText.isNotEmpty())
        if (value.text.toString() != valueText) {
            value.text = withLargeDigits(valueText)
            fit()
        }
        val ticks = kotlin.math.ceil(fraction.coerceIn(0f, 1f) * TICKS).toInt()
        if (ticks != lit) {
            lit = ticks
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = MeasureSpec.makeMeasureSpec(context.dp(SIZE), MeasureSpec.EXACTLY)
        super.onMeasure(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val center = width / 2f
        val outer = center - paint.strokeWidth
        for (tick in 0 until TICKS) {
            val on = tick < lit
            paint.color = context.getColor(if (on) R.color.session_accent else R.color.session_tick)
            val inner = outer - context.dp(if (on) 14 else 10)
            val angle = 2 * PI * tick / TICKS - PI / 2
            val x = cos(angle).toFloat()
            val y = sin(angle).toFloat()
            canvas.drawLine(center + x * inner, center + y * inner, center + x * outer, center + y * outer, paint)
        }
    }

    private fun withLargeDigits(text: String) = SpannableString(text).apply {
        if (text.none { it.isDigit() }) return@apply setSpan(RelativeSizeSpan(0.5f), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        Regex("""\D+""").findAll(text).forEach {
            setSpan(RelativeSizeSpan(0.44f), it.range.first, it.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun fit() {
        val room = context.dp(SIZE - 52).toFloat()
        val full = context.dp(50).toFloat()
        val width = android.text.Layout.getDesiredWidth(value.text, TextPaint(value.paint).apply { textSize = full })
        value.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (width <= room) full else full * room / width)
    }

    private companion object {
        const val TICKS = 60
        const val SIZE = 176
    }
}
