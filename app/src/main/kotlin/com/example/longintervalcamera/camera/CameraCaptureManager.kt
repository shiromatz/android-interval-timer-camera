package com.example.longintervalcamera.camera

import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.MainThread
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.takePicture
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.storage.ImageCaptureTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class CameraCaptureManager(private val context: Context) {
    private val debug = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    private var boundCamera: BoundCamera? = null

    // [onRequested] runs just before the photo is requested. Cancelling after that does not stop
    // the photo from being saved.
    // The service serializes requests and cancels the current one before releasing the camera.
    @MainThread
    suspend fun capture(
        target: ImageCaptureTarget,
        jpegQuality: Int,
        keepBound: Boolean = false,
        onRequested: () -> Unit = {}
    ): CameraCaptureOutcome {
        val requestMs = SystemClock.elapsedRealtime()
        val quality = jpegQuality.coerceIn(1, 100)
        var camera = boundCamera
        var retain = false
        return try {
            if (!keepBound || camera == null || camera.jpegQuality != quality) {
                release()
                camera = BoundCamera(ProcessCameraProvider.awaitInstance(context), quality)
                boundCamera = camera
                camera.bind()
            }

            onRequested()
            var startedMs = 0L
            val saved = camera.imageCapture.takePicture(
                outputFileOptions = outputOptions(target),
                onCaptureStarted = { startedMs = SystemClock.elapsedRealtime() }
            )
            if (debug && keepBound) {
                val savedMs = SystemClock.elapsedRealtime()
                Log.d("IntervalCapture", "requestMs=$requestMs startedMs=$startedMs savedMs=$savedMs")
            }
            withContext(Dispatchers.IO) { clearPending(target, saved.savedUri) }
            retain = keepBound
            CameraCaptureOutcome(CaptureResult.SUCCESS, target.file, saved.savedUri)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: ImageCaptureException) {
            CameraCaptureOutcome(
                result = if (exception.imageCaptureError == ImageCapture.ERROR_FILE_IO) {
                    CaptureResult.FAILED_SAVE
                } else {
                    CaptureResult.FAILED_CAPTURE
                },
                file = target.file,
                errorType = exception::class.java.simpleName,
                errorMessage = exception.message ?: "Capture failed"
            )
        } catch (exception: Exception) {
            CameraCaptureOutcome(
                result = CaptureResult.FAILED_CAMERA_INIT,
                file = target.file,
                errorType = exception::class.java.simpleName,
                errorMessage = exception.message ?: "Camera initialization failed"
            )
        } finally {
            // A cancellation may finish after another session has bound its own use case.
            if (!retain && boundCamera === camera) release()
        }
    }

    @MainThread
    fun release() {
        val camera = boundCamera ?: return
        boundCamera = null
        camera.close()
    }

    @MainThread
    fun shutdown() = release()

    private fun outputOptions(target: ImageCaptureTarget): ImageCapture.OutputFileOptions {
        return when (target) {
            is ImageCaptureTarget.FileTarget -> {
                target.file.parentFile?.mkdirs()
                ImageCapture.OutputFileOptions.Builder(target.file).build()
            }
            is ImageCaptureTarget.MediaStoreTarget -> ImageCapture.OutputFileOptions.Builder(
                context.contentResolver,
                target.collectionUri,
                target.contentValues
            ).build()
        }
    }

    private fun clearPending(target: ImageCaptureTarget, savedUri: Uri?) {
        if (target !is ImageCaptureTarget.MediaStoreTarget || savedUri == null) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_PENDING, 0)
        }
        runCatching { context.contentResolver.update(savedUri, values, null, null) }
    }

    private class BoundCamera(
        private val provider: ProcessCameraProvider,
        val jpegQuality: Int
    ) : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
        val imageCapture: ImageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setJpegQuality(jpegQuality)
            .build()

        fun bind() {
            lifecycle.currentState = Lifecycle.State.RESUMED
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, imageCapture)
        }

        fun close() {
            provider.unbind(imageCapture)
            lifecycle.currentState = Lifecycle.State.DESTROYED
        }
    }
}

data class CameraCaptureOutcome(
    val result: CaptureResult,
    val file: File?,
    val uri: Uri? = null,
    val errorType: String? = null,
    val errorMessage: String? = null
)
