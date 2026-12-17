package com.example.longintervalcamera.ui

import android.app.Activity
import android.os.PowerManager
import android.os.SystemClock
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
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

/** What matters while a session is unfinished: the next shot, the progress, and the latest photo. */
class ActivePanel(
    private val activity: Activity,
    private val storageManager: ImageStorageManager,
    private val images: ImageLoader,
    onPause: () -> Unit,
    onShowImages: () -> Unit,
    onShowLog: () -> Unit,
    onStop: () -> Unit,
    private val onOpenImage: (StoredFile) -> Unit
) {
    val view: LinearLayout = activity.column()

    private val statusText = activity.heading("")
    private val untilText = activity.text(size = 13f, color = R.color.text_secondary)
    private val nextLabel = activity.text(size = 13f, color = R.color.text_secondary)
    private val countdownText = activity.text(size = 30f, bold = true)
    private val nextTimeText = activity.text(color = R.color.text_secondary)
    private val countText = activity.text(size = 16f, bold = true)
    private val missedText = activity.text(size = 13f, color = R.color.text_secondary)
    private val progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1_000 }
    private val latestImage = ImageView(activity).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        contentDescription = activity.getString(R.string.button_open_latest_image)
        setOnClickListener { latestFile?.let(onOpenImage) }
    }
    private val latestText = activity.text(size = 14f)
    private val deviceText = activity.text(size = 14f, color = R.color.text_secondary)
    private val powerText = activity.text(activity.getString(R.string.active_power_limited), 14f, R.color.warning)
    private val pauseButton = activity.secondaryButton(activity.getString(R.string.button_pause), onPause)

    private var latestFile: StoredFile? = null
    private var shownImageKey: String? = null
    private var imageRequestedAt = -IMAGE_REFRESH_MILLIS

    init {
        view.addSpaced(statusText)
        view.addView(untilText)
        view.addSpaced(activity.card().apply {
            addView(nextLabel)
            addView(countdownText)
            addView(nextTimeText)
            addSpaced(countText)
            addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, activity.dp(16)))
            addView(missedText)
        })
        view.addView(latestImage, LinearLayout.LayoutParams(MATCH_PARENT, activity.dp(180)).apply {
            topMargin = activity.dp(12)
        })
        view.addSpaced(latestText, top = 8)
        view.addSpaced(deviceText, top = 4)
        view.addSpaced(powerText, top = 4)
        view.addSpaced(
            activity.evenRow(
                pauseButton,
                activity.secondaryButton(activity.getString(R.string.button_images), onShowImages),
                activity.secondaryButton(activity.getString(R.string.button_show_log), onShowLog)
            )
        )
        view.addSpaced(
            activity.textButton(activity.getString(R.string.button_end_session), R.color.danger, onStop),
            top = 4
        )
    }

    fun refresh(config: SessionConfig) {
        val short = CaptureInterval.isShort(config.intervalMillis)
        statusText.updateText(SessionText.status(activity, config.status))
        val end = config.endCondition

        val paused = config.status == SessionStatus.PAUSED
        nextLabel.updateText(
            if (paused && config.pauseWarning) SessionText.result(activity, config.lastResult)
            else activity.getString(if (paused) R.string.active_paused_hint else R.string.label_next_capture)
        )
        countdownText.showIf(!paused)
        nextTimeText.showIf(!paused)
        val next = config.nextCaptureTimeMillis
        countdownText.updateText(
            if (config.status == SessionStatus.RUNNING || next == null) {
                SessionText.status(activity, SessionStatus.RUNNING)
            } else {
                Formats.countdown(activity, next - TimeUtils.nowMillis())
            }
        )
        nextTimeText.updateText(TimeUtils.formatDisplay(next, short))

        val total = end.estimate(config.startTimeMillis, config.intervalMillis, config.startTimeMillis)
        val details = when (end) {
            is EndCondition.Timed -> activity.getString(
                R.string.active_until, TimeUtils.formatDisplay(end.until, short || end.until % 60_000L != 0L)
            )
            is EndCondition.Count -> {
                val remaining = (end.photos - config.capturedCount).coerceAtLeast(0)
                val eta = if (!paused && next != null) SessionMath.lastSlot(next, config.intervalMillis, remaining) else null
                val left = activity.getString(R.string.remaining_count, remaining)
                if (eta == null) left else activity.getString(R.string.remaining_eta, left, TimeUtils.formatDisplay(eta, true))
            }
            EndCondition.Manual -> activity.getString(R.string.manual_notice)
        }
        untilText.updateText(details)
        countText.updateText(
            if (total == null) activity.getString(R.string.notification_captured_count, config.capturedCount)
            else activity.getString(R.string.active_count, config.capturedCount, total)
        )
        progress.showIf(total != null)
        if (total != null && total > 0L) progress.progress = (config.capturedCount * 1_000L / total).toInt()
        missedText.updateText(activity.getString(R.string.active_missed, config.missedCount))
        missedText.setTextColor(
            activity.getColor(if (config.missedCount > 0) R.color.warning else R.color.text_secondary)
        )

        refreshLatest(config, short)
        deviceText.updateText(
            activity.getString(
                R.string.active_device,
                BatteryUtils.batteryPercent(activity),
                activity.getString(if (BatteryUtils.isCharging(activity)) R.string.charging else R.string.not_charging),
                Formats.bytes(StorageUtils.freeSpaceBytes(storageManager.sessionDirectory(config)))
            )
        )
        powerText.showIf(
            !activity.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(activity.packageName)
        )
        pauseButton.showIf(!paused)
    }

    private fun refreshLatest(config: SessionConfig, short: Boolean) {
        val result = CaptureResult.entries.firstOrNull { it.name == config.lastResult }
        val missed = result?.isMissedCapture == true
        // Pause warnings already replace the countdown at the top of the panel.
        latestText.showIf(config.lastResult != null && !(config.status == SessionStatus.PAUSED && config.pauseWarning))
        val text = SessionText.resultWithHint(activity, config.lastResult)
        // Other results, such as pausing, did not happen at the last capture time.
        val attempted = result == CaptureResult.SUCCESS || (missed && result != CaptureResult.SKIPPED_LOW_BATTERY)
        latestText.updateText(
            if (attempted && config.lastCaptureTimeMillis != null) {
                val time = TimeUtils.formatDisplay(config.lastCaptureTimeMillis, short)
                activity.getString(R.string.active_latest, time, text)
            } else {
                text
            }
        )
        latestText.setTextColor(activity.getColor(if (missed) R.color.warning else R.color.text_primary))

        val key = "${config.sessionId}/${config.capturedCount}"
        val now = SystemClock.elapsedRealtime()
        if (config.capturedCount == 0) latestImage.showIf(false)
        // Second-level intervals would otherwise reload the picture on every tick.
        if (config.capturedCount == 0 || key == shownImageKey || now - imageRequestedAt < IMAGE_REFRESH_MILLIS) return
        shownImageKey = key
        imageRequestedAt = now
        val directory = storageManager.sessionDirectory(config)
        images.run(work = { storageManager.latestImageFile(directory) }) { file ->
            latestFile = file
            latestImage.showIf(file != null)
            if (file != null) {
                images.thumbnail(file, activity.dp(360)) { bitmap -> bitmap?.let(latestImage::setImageBitmap) }
            }
        }
    }

    companion object {
        private const val IMAGE_REFRESH_MILLIS = 5_000L
    }
}
