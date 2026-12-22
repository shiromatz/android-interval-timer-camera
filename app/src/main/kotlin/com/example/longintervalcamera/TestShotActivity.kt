package com.example.longintervalcamera

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.longintervalcamera.camera.CameraCaptureManager
import com.example.longintervalcamera.data.CaptureLocks
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.storage.ImageCaptureTarget
import com.example.longintervalcamera.ui.AppTheme
import com.example.longintervalcamera.ui.Fonts
import com.example.longintervalcamera.ui.Formats
import com.example.longintervalcamera.ui.ImageLoader
import com.example.longintervalcamera.ui.SessionText
import com.example.longintervalcamera.ui.column
import com.example.longintervalcamera.ui.dp
import com.example.longintervalcamera.ui.evenRow
import com.example.longintervalcamera.ui.heading
import com.example.longintervalcamera.ui.padForSystemBars
import com.example.longintervalcamera.ui.primaryButton
import com.example.longintervalcamera.ui.secondaryButton
import com.example.longintervalcamera.ui.showIf
import com.example.longintervalcamera.ui.text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Takes one throwaway photo through the same camera code as a session, so the framing, focus, and file size can be
 * checked first. The camera is released after each shot.
 */
class TestShotActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var camera: CameraCaptureManager
    private lateinit var photo: ImageView
    private lateinit var status: TextView
    private lateinit var retakeButton: Button
    private lateinit var doneButton: Button
    private lateinit var controls: LinearLayout
    private lateinit var exposure: CheckBox
    private lateinit var focus: CheckBox
    private lateinit var whiteBalance: CheckBox
    private var current: TestPhoto? = null

    private data class TestPhoto(
        val bitmap: Bitmap,
        val bytes: Long,
        val available: CaptureLocks?,
        val selected: CaptureLocks? = null
    )

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppTheme.attach(this, newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        camera = CameraCaptureManager(this)
        setContentView(buildContent())
        val previous = lastNonConfigurationInstance as? TestPhoto
        if (previous != null) showPhoto(previous) else take()
    }

    override fun onRetainNonConfigurationInstance(): Any? = current?.copy(selected = selection())

    override fun onDestroy() {
        scope.cancel()
        camera.shutdown()
        super.onDestroy()
    }

    private fun buildContent(): View {
        photo = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.test_shot_title)
        }
        status = text(color = R.color.text_secondary)
        retakeButton = secondaryButton(getString(R.string.test_shot_retake), ::take)
        doneButton = primaryButton(getString(R.string.test_shot_done)) {
            current?.let {
                setResult(RESULT_OK, Intent().putExtra(EXTRA_BYTES, it.bytes).putExtra(EXTRA_LOCKS, selection()?.encode()))
            }
            finish()
        }
        exposure = lockOption()
        focus = lockOption()
        whiteBalance = lockOption()
        controls = column().apply {
            setPadding(dp(16), dp(12), dp(16), 0)
            addView(heading(getString(R.string.test_shot_keep), 16f))
            addView(exposure)
            addView(focus)
            addView(whiteBalance)
        }
        return column().apply {
            addView(ScrollView(context).apply {
                isFillViewport = true
                addView(column().apply {
                    addView(column().apply {
                        setPadding(dp(16), dp(12), dp(16), dp(8))
                        addView(heading(getString(R.string.test_shot_title)))
                        addView(status)
                    })
                    addView(photo, LinearLayout.LayoutParams(MATCH_PARENT, dp(200), 1f))
                    addView(controls)
                })
            }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(column().apply {
                setPadding(dp(16), dp(8), dp(16), dp(8))
                addView(evenRow(retakeButton, doneButton))
            })
            padForSystemBars()
        }
    }

    private fun lockOption() = CheckBox(this).apply {
        minHeight = dp(48)
        textSize = 16f
        typeface = Fonts.medium(context)
    }

    private fun CheckBox.showOption(label: Int, available: Boolean, selected: Boolean) {
        text = if (available) getString(label) else getString(R.string.test_shot_unavailable, getString(label))
        isEnabled = available
        isChecked = available && selected
        setTextColor(getColor(if (available) R.color.text_primary else R.color.text_secondary))
    }

    private fun selection() = current?.available?.select(exposure.isChecked, focus.isChecked, whiteBalance.isChecked)

    private fun showPhoto(result: TestPhoto) {
        current = result
        photo.setImageBitmap(result.bitmap)
        status.text = getString(R.string.test_shot_size, Formats.bytes(result.bytes))
        val available = result.available
        val selected = result.selected
        exposure.showOption(R.string.lock_exposure, available?.exposure != null, selected?.exposure != null)
        focus.showOption(R.string.lock_focus, available?.focusDistance != null, selected?.focusDistance != null)
        whiteBalance.showOption(R.string.lock_white_balance, available?.whiteBalance != null, selected?.whiteBalance != null)
        controls.showIf(true)
        // Back still returns the size estimate. Only Done replaces the session's choices.
        setResult(RESULT_OK, Intent().putExtra(EXTRA_BYTES, result.bytes))
    }

    private fun take() {
        setResult(RESULT_CANCELED)
        current = null
        photo.setImageDrawable(null)
        controls.showIf(false)
        retakeButton.isEnabled = false
        doneButton.isEnabled = false
        status.text = getString(R.string.test_shot_taking)
        scope.launch {
            val file = withContext(Dispatchers.IO) { File.createTempFile("test_shot", ".jpg", cacheDir) }
            try {
                val quality = intent.getIntExtra(EXTRA_QUALITY, DEFAULT_QUALITY)
                val outcome = withTimeoutOrNull(TIMEOUT_MILLIS) {
                    camera.capture({ ImageCaptureTarget.FileTarget(file) }, quality, testShot = true)
                }
                val result = outcome?.result ?: CaptureResult.FAILED_CAPTURE
                val maxPx = maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
                val bitmap: Bitmap? = if (result == CaptureResult.SUCCESS) {
                    withContext(Dispatchers.IO) { ImageLoader.decode(file, maxPx) }
                } else {
                    null
                }
                if (bitmap == null) {
                    val shown = if (result == CaptureResult.SUCCESS) CaptureResult.FAILED_CAPTURE else result
                    status.text = SessionText.resultWithHint(this@TestShotActivity, shown.name)
                } else {
                    showPhoto(TestPhoto(bitmap, file.length(), outcome?.availableLocks))
                }
                retakeButton.isEnabled = true
                doneButton.isEnabled = true
            } finally {
                file.delete()
            }
        }
    }

    companion object {
        const val EXTRA_BYTES = "bytes"
        const val EXTRA_LOCKS = "locks"
        private const val EXTRA_QUALITY = "quality"
        private const val DEFAULT_QUALITY = 90
        private const val TIMEOUT_MILLIS = 30_000L

        fun intent(context: Context, jpegQuality: Int?): Intent =
            Intent(context, TestShotActivity::class.java).putExtra(EXTRA_QUALITY, jpegQuality ?: DEFAULT_QUALITY)
    }
}
