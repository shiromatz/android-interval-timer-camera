package com.example.longintervalcamera.ui

import android.app.Activity
import android.content.res.Configuration
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.Insets
import com.example.longintervalcamera.R
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.data.EndCondition
import com.example.longintervalcamera.data.SessionConfig
import com.example.longintervalcamera.data.SessionStatus
import com.example.longintervalcamera.storage.ImageStorageManager
import com.example.longintervalcamera.storage.StoredFile
import com.example.longintervalcamera.util.BatteryUtils
import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.SessionMath
import com.example.longintervalcamera.util.StorageUtils
import com.example.longintervalcamera.util.TimeUtils

/** What matters while a session is unfinished: the latest photo, the wait for the next one, and the progress. */
class ActivePanel(
    private val activity: Activity,
    private val storageManager: ImageStorageManager,
    private val images: ImageLoader,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onBlackout: () -> Unit,
    onShowImages: () -> Unit,
    onShowLog: () -> Unit,
    onStop: () -> Unit,
    private val onOpenImage: (StoredFile) -> Unit
) {
    private val landscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private var latestFile: StoredFile? = null
    private var shownImageKey: String? = null
    private var imageRequestedAt = -IMAGE_REFRESH_MILLIS

    private val latestImage = ImageView(activity).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        contentDescription = activity.getString(R.string.button_open_latest_image)
        setOnClickListener { latestFile?.let(onOpenImage) }
    }
    private val waitingText = activity.text(
        activity.getString(R.string.active_no_photo), 16f, R.color.session_muted, bold = true
    ).apply { gravity = Gravity.CENTER }
    private val deviceLabel = overlay()
    private val takenLabel = overlay()
    private val photo = FrameLayout(activity).apply {
        addView(waitingText, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(latestImage, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(deviceLabel, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START))
        addView(takenLabel, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
    }

    private val ring = RingView(activity)
    private val countText = activity.text(size = 22f, color = R.color.session_text, font = Fonts.digits(activity))
    private val untilText = line(R.color.session_text)
    private val missedText = line(R.color.session_warning)
    private val noticeText = activity.text(size = 14f, color = R.color.session_warning)
    private val pauseButton = action(R.drawable.ic_pause_line, R.string.button_pause, R.color.session_text, onPause)
    private val resumeButton = yellowButton(R.string.button_resume, onResume)
    private val blackoutButton = yellowButton(R.string.button_blackout_display, onBlackout)

    private val lower = activity.column().apply {
        addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            addView(ring, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            addView(activity.column().apply {
                addView(countText)
                addSpaced(untilText, top = 8)
                addSpaced(missedText, top = 4)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = activity.dp(20) })
        })
        addSpaced(noticeText, top = 12)
        addSpaced(LinearLayout(activity).apply {
            listOf(
                pauseButton,
                action(R.drawable.ic_photos, R.string.button_images, R.color.session_text, onShowImages),
                action(R.drawable.ic_log, R.string.button_show_log, R.color.session_text, onShowLog),
                action(R.drawable.ic_end, R.string.button_end_session, R.color.session_danger, onStop)
            ).forEach { addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
        }, top = 12)
        addSpaced(resumeButton, top = 10)
        addSpaced(blackoutButton, top = 10)
    }

    val view: LinearLayout = LinearLayout(activity).apply {
        orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        setBackgroundColor(activity.getColor(R.color.black))
        isSaveFromParentEnabled = false
        val scroll = ScrollView(activity).apply {
            defaultFocusHighlightEnabled = false
            addView(lower)
        }
        if (landscape) {
            addView(photo, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            addView(scroll, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        } else {
            addView(photo, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    init {
        applyInsets(Insets.NONE)
    }

    /** The photo runs behind the status bar; everything written on it stays clear of it. */
    fun applyInsets(area: Insets) {
        val edge = activity.dp(16)
        (deviceLabel.layoutParams as FrameLayout.LayoutParams)
            .setMargins(edge + area.left, activity.dp(8) + area.top, edge, 0)
        (takenLabel.layoutParams as FrameLayout.LayoutParams)
            .setMargins(edge + area.left, 0, edge, activity.dp(14) + if (landscape) area.bottom else 0)
        photo.requestLayout()
        lower.setPadding(
            activity.dp(20) + if (landscape) 0 else area.left,
            activity.dp(18) + if (landscape) area.top else 0,
            activity.dp(20) + area.right,
            activity.dp(16) + area.bottom
        )
    }

    fun refresh(config: SessionConfig) {
        val now = TimeUtils.nowMillis()
        val short = CaptureInterval.isShort(config.intervalMillis)
        val paused = config.status == SessionStatus.PAUSED
        val next = config.nextCaptureTimeMillis
        when {
            paused -> ring.show("", SessionText.status(activity, config.status), "", 0f)
            config.status == SessionStatus.RUNNING || next == null ->
                ring.show("", SessionText.status(activity, SessionStatus.RUNNING), "", 1f)
            else -> ring.show(
                activity.getString(R.string.label_next_capture),
                Formats.countdown(activity, next - now),
                Formats.clock(activity, next, now, short),
                (next - now).toFloat() / config.intervalMillis
            )
        }

        showCount(
            config.capturedCount,
            config.endCondition.estimate(config.startTimeMillis, config.intervalMillis, config.startTimeMillis)
        )
        untilText.updateText(ending(config, paused, now, short))

        val result = CaptureResult.entries.firstOrNull { it.name == config.lastResult }
        val missed = result?.isMissedCapture == true
        // A shot skipped for low battery leaves the time of the one before it.
        val failedAt = config.lastCaptureTimeMillis.takeIf { missed && result != CaptureResult.SKIPPED_LOW_BATTERY }
        missedText.showIf(config.missedCount > 0)
        missedText.updateText(
            if (failedAt != null) activity.getString(R.string.active_failed, Formats.clock(activity, failedAt, now, short))
            else activity.getString(R.string.active_missed, config.missedCount)
        )
        val notice = when {
            paused && config.pauseWarning -> SessionText.result(activity, config.lastResult)
            missed || result == CaptureResult.DEVICE_REBOOTED_OPEN_APP_TO_RESUME ->
                SessionText.resultWithHint(activity, config.lastResult)
            paused -> activity.getString(R.string.active_paused_hint)
            else -> null
        }
        val power = activity.getString(R.string.active_power_limited).takeIf { !OptionsPanel.isPowerExempt(activity) }
        val notices = listOfNotNull(notice, power)
        noticeText.showIf(notices.isNotEmpty())
        noticeText.updateText(notices.joinToString("\n"))

        deviceLabel.updateText(
            activity.getString(
                if (BatteryUtils.isCharging(activity)) R.string.active_device_charging else R.string.active_device,
                BatteryUtils.batteryPercent(activity),
                Formats.bytes(StorageUtils.freeSpaceBytes(storageManager.sessionDirectory(config)))
            )
        )
        refreshLatest(config, now, short)
        pauseButton.showIf(!paused)
        resumeButton.showIf(paused)
        blackoutButton.showIf(!paused)
    }

    private fun ending(config: SessionConfig, paused: Boolean, now: Long, short: Boolean): String =
        when (val end = config.endCondition) {
            is EndCondition.Timed ->
                activity.getString(R.string.active_until, Formats.clock(activity, end.until, now, short))
            is EndCondition.Count -> {
                val remaining = (end.photos - config.capturedCount).coerceAtLeast(0)
                val next = config.nextCaptureTimeMillis.takeIf { !paused }
                val last = next?.let { SessionMath.lastSlot(it, config.intervalMillis, remaining) }
                if (last == null) activity.getString(R.string.remaining_count, remaining)
                else activity.getString(R.string.active_eta, Formats.clock(activity, last, now, short))
            }
            EndCondition.Manual -> activity.getString(R.string.active_manual)
        }

    private fun showCount(saved: Int, total: Long?) {
        val number = "%,d".format(saved)
        val text = if (total == null) {
            Formats.photos(activity, saved.toLong())
        } else {
            activity.getString(R.string.active_count, number, Formats.photos(activity, total))
        }
        if (countText.text.toString() == text) return
        countText.text = SpannableString(text).apply {
            if (startsWith(number)) setSpan(RelativeSizeSpan(2.1f), 0, number.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun refreshLatest(config: SessionConfig, now: Long, short: Boolean) {
        if (config.capturedCount == 0) {
            showPhoto(null, now, short)
            return
        }
        val key = "${config.sessionId}/${config.capturedCount}"
        val elapsed = SystemClock.elapsedRealtime()
        // Second-level intervals would otherwise reload the picture on every tick.
        if (key == shownImageKey || elapsed - imageRequestedAt < IMAGE_REFRESH_MILLIS) return
        shownImageKey = key
        imageRequestedAt = elapsed
        val directory = storageManager.sessionDirectory(config)
        images.run(work = { storageManager.latestImageFile(directory) }) { file ->
            showPhoto(file, now, short)
            if (file != null) {
                images.thumbnail(file, activity.resources.displayMetrics.widthPixels) { bitmap ->
                    if (bitmap != null && latestFile == file) latestImage.setImageBitmap(bitmap)
                }
            }
        }
    }

    private fun showPhoto(file: StoredFile?, now: Long, short: Boolean) {
        latestFile = file
        latestImage.showIf(file != null)
        waitingText.showIf(file == null)
        val taken = file?.let { TimeUtils.captureTimeOf(it.name) }
        takenLabel.showIf(taken != null)
        if (taken != null) {
            takenLabel.updateText(activity.getString(R.string.active_taken, Formats.clock(activity, taken, now, short)))
        }
    }

    private fun overlay(): TextView =
        activity.text(size = 14f, color = R.color.session_text, font = Fonts.digitsMedium(activity)).apply {
            background = activity.shape(activity.getColor(R.color.session_label), 8)
            setPadding(activity.dp(10), activity.dp(6), activity.dp(10), activity.dp(6))
        }

    private fun line(color: Int) = activity.text(size = 16f, color = color, font = Fonts.digitsMedium(activity))

    private fun yellowButton(label: Int, onClick: () -> Unit) =
        activity.pillButton(activity.getString(label), R.color.session_accent, R.color.black, onClick)

    private fun action(icon: Int, label: Int, color: Int, onClick: () -> Unit) = activity.column().apply {
        gravity = Gravity.CENTER
        minimumHeight = activity.dp(64)
        addView(activity.iconView(icon, color), LinearLayout.LayoutParams(activity.dp(24), activity.dp(24)))
        addView(
            activity.text(activity.getString(label), 13f, color, bold = true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = activity.dp(6) }
        )
        background = activity.pressable(null, 14, activity.getColor(color))
        setOnClickListener { onClick() }
    }

    companion object {
        private const val IMAGE_REFRESH_MILLIS = 5_000L
    }
}
