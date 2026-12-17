package com.example.longintervalcamera

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.window.OnBackInvokedDispatcher
import androidx.core.view.ViewCompat
import com.example.longintervalcamera.data.SessionRepository
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.ui.SessionText
import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.TimeUtils

class BlackoutActivity : android.app.Activity() {
    private lateinit var repository: SessionRepository
    private lateinit var statusText: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var exitRequested = false
    private var statusVisibleUntilMillis = 0L

    private val holdRunnable = Runnable {
        exitRequested = true
        confirmExit()
    }

    private val hideStatusRunnable = Runnable {
        statusVisibleUntilMillis = 0L
        refresh()
    }

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 5_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = SessionRepository(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setBrightness(DIM_BRIGHTNESS)

        statusText = TextView(this).apply {
            textSize = 12f
            setTextColor(DIM_TEXT_COLOR)
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            addView(
                statusText,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
            setOnTouchListener { _, event -> handleTouch(event) }
            // Screen readers cannot time a long press, so they get a named action instead.
            ViewCompat.addAccessibilityAction(this, getString(R.string.blackout_close_action)) { _, _ ->
                confirmExit()
                true
            }
            systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
        setContentView(root)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) {
                handleBack()
            }
        }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        handler.removeCallbacks(hideStatusRunnable)
        handler.removeCallbacks(holdRunnable)
        statusVisibleUntilMillis = 0L
        super.onPause()
    }

    override fun onDestroy() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
    }

    private fun refresh() {
        val session = repository.getSession()
        if (session?.status?.isTerminal == true) {
            returnToMain()
            return
        }

        val isVisible = System.currentTimeMillis() < statusVisibleUntilMillis
        statusText.setTextColor(if (isVisible) VISIBLE_TEXT_COLOR else DIM_TEXT_COLOR)
        statusText.textSize = if (isVisible) 18f else 11f
        setBrightness(if (isVisible) REVEAL_BRIGHTNESS else DIM_BRIGHTNESS)
        shiftText()
        statusText.text = if (session == null) {
            if (isVisible) getString(R.string.status_not_configured) else ""
        } else if (isVisible) {
            val showSeconds = CaptureInterval.isShort(session.intervalMillis)
            getString(
                R.string.blackout_status_details,
                SessionText.status(this, session.status),
                TimeUtils.formatDisplay(
                    session.nextCaptureTimeMillis.takeIf { session.status != SessionStatus.PAUSED },
                    showSeconds
                ),
                SessionText.saved(this, session),
                TimeUtils.formatDisplay(session.lastCaptureTimeMillis, showSeconds),
                SessionText.result(this, session.lastResult)
            )
        } else {
            SessionText.status(this, session.status)
        }
    }

    private fun handleTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                exitRequested = false
                handler.postDelayed(holdRunnable, EXIT_HOLD_MILLIS)
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(holdRunnable)
                if (!exitRequested) revealStatus()
            }
            MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(holdRunnable)
        }
        return true
    }

    // Going back only explains how to leave; a stray swipe must not light up the screen for days.
    private fun handleBack() = revealStatus()

    @Deprecated("Used before Android 16; newer versions call the registered callback")
    @SuppressLint("GestureBackNavigation", "MissingSuperCall")
    override fun onBackPressed() = handleBack()

    // Moves the faint text once a minute so that it does not burn into the display.
    private fun shiftText() {
        val step = (System.currentTimeMillis() / SHIFT_INTERVAL_MILLIS).toInt()
        statusText.translationX = dp(SHIFT_STEPS[step % SHIFT_STEPS.size] * 6).toFloat()
        statusText.translationY = dp(SHIFT_STEPS[step / SHIFT_STEPS.size % SHIFT_STEPS.size] * 24).toFloat()
    }

    private fun revealStatus() {
        statusVisibleUntilMillis = System.currentTimeMillis() + STATUS_REVEAL_MILLIS
        handler.removeCallbacks(hideStatusRunnable)
        refresh()
        handler.postDelayed(hideStatusRunnable, STATUS_REVEAL_MILLIS)
    }

    private fun confirmExit() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.blackout_close_title))
            .setMessage(getString(R.string.blackout_close_message))
            .setPositiveButton(getString(R.string.button_close)) { _, _ -> finish() }
            .setNegativeButton(getString(R.string.button_cancel), null)
            .show()
    }

    private fun returnToMain() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        )
        finish()
    }

    private fun setBrightness(value: Float) {
        if (window.attributes.screenBrightness == value) return
        window.attributes = window.attributes.apply { screenBrightness = value }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val EXIT_HOLD_MILLIS = 1_500L
        private const val STATUS_REVEAL_MILLIS = 8_000L
        private const val SHIFT_INTERVAL_MILLIS = 60_000L
        private const val DIM_BRIGHTNESS = 0.01f
        private const val REVEAL_BRIGHTNESS = 0.2f
        private val SHIFT_STEPS = intArrayOf(0, 2, -1, 3, -3, 1, -2)
        private const val DIM_TEXT_COLOR = 0xFF111111.toInt()
        private const val VISIBLE_TEXT_COLOR = 0xFFE5E7EB.toInt()
    }
}

private val SessionStatus.isTerminal: Boolean
    get() = this == SessionStatus.COMPLETED || this == SessionStatus.STOPPED || this == SessionStatus.ERROR
