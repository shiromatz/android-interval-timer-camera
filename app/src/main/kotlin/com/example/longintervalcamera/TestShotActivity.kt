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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.longintervalcamera.camera.CameraCaptureManager
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.storage.ImageCaptureTarget
import com.example.longintervalcamera.ui.AppTheme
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

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppTheme.attach(this, newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        camera = CameraCaptureManager(this)
        setContentView(buildContent())
        take()
    }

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
        return column().apply {
            addView(column().apply {
                setPadding(dp(16), dp(12), dp(16), dp(8))
                addView(heading(getString(R.string.test_shot_title)))
                addView(status)
            })
            addView(photo, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(column().apply {
                setPadding(dp(16), dp(8), dp(16), dp(8))
                addView(evenRow(retakeButton, primaryButton(getString(R.string.test_shot_done), ::finish)))
            })
            padForSystemBars()
        }
    }

    private fun take() {
        retakeButton.isEnabled = false
        status.text = getString(R.string.test_shot_taking)
        scope.launch {
            val file = withContext(Dispatchers.IO) { File.createTempFile("test_shot", ".jpg", cacheDir) }
            try {
                val quality = intent.getIntExtra(EXTRA_QUALITY, DEFAULT_QUALITY)
                val result = withTimeoutOrNull(TIMEOUT_MILLIS) {
                    camera.capture({ ImageCaptureTarget.FileTarget(file) }, quality).result
                } ?: CaptureResult.FAILED_CAPTURE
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
                    photo.setImageBitmap(bitmap)
                    status.text = getString(R.string.test_shot_size, Formats.bytes(file.length()))
                    setResult(RESULT_OK, Intent().putExtra(EXTRA_BYTES, file.length()))
                }
                retakeButton.isEnabled = true
            } finally {
                file.delete()
            }
        }
    }

    companion object {
        const val EXTRA_BYTES = "bytes"
        private const val EXTRA_QUALITY = "quality"
        private const val DEFAULT_QUALITY = 90
        private const val TIMEOUT_MILLIS = 30_000L

        fun intent(context: Context, jpegQuality: Int?): Intent =
            Intent(context, TestShotActivity::class.java).putExtra(EXTRA_QUALITY, jpegQuality ?: DEFAULT_QUALITY)
    }
}
