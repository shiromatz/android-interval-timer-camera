package com.example.longintervalcamera.camera

import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.takePicture
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.longintervalcamera.data.CaptureLocks
import com.example.longintervalcamera.data.CaptureResult
import com.example.longintervalcamera.storage.ImageCaptureTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import android.hardware.camera2.CaptureResult as Camera2Result

class CameraCaptureManager(private val context: Context) {
    private val debug = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    private var boundCamera: BoundCamera? = null
    val isBound: Boolean get() = boundCamera != null

    /** Start metering without requesting a photo or creating a file. Capture retries a failed bind. */
    @MainThread
    suspend fun prepare(jpegQuality: Int, locks: CaptureLocks?) {
        if (boundCamera != null) return
        try {
            bind(jpegQuality.coerceIn(1, 100), locks, testShot = false)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w("IntervalCapture", "Early camera setup failed, retrying at capture time", exception)
        }
    }

    private suspend fun bind(quality: Int, locks: CaptureLocks?, testShot: Boolean): BoundCamera {
        val provider = ProcessCameraProvider.awaitInstance(context)
        currentCoroutineContext().ensureActive()
        val camera = BoundCamera(provider, quality, locks, testShot)
        try {
            camera.bind()
        } catch (exception: Exception) {
            camera.close()
            throw exception
        }
        boundCamera = camera
        return camera
    }

    // [createTarget] runs after the camera warm-up so it can use the current time.
    // [onRequested] runs just before the photo is requested. Cancelling after that does not stop
    // the photo from being saved.
    // The service serializes requests and cancels the current one before releasing the camera.
    @MainThread
    suspend fun capture(
        createTarget: () -> ImageCaptureTarget,
        jpegQuality: Int,
        keepBound: Boolean = false,
        locks: CaptureLocks? = null,
        testShot: Boolean = false,
        onRequested: () -> Unit = {}
    ): CameraCaptureOutcome {
        val requestMs = SystemClock.elapsedRealtime()
        val quality = jpegQuality.coerceIn(1, 100)
        var camera = boundCamera
        var retain = false
        var target: ImageCaptureTarget? = null
        return try {
            // keepBound controls retention after the shot. A long interval can already be prepared.
            if (testShot || camera == null || camera.jpegQuality != quality || camera.locks != locks) {
                release()
                camera = bind(quality, locks, testShot)
            }
            val warmup = camera.awaitWarmup()
            currentCoroutineContext().ensureActive()
            val readyMs = SystemClock.elapsedRealtime()
            val output = createTarget()
            target = output
            val options = outputOptions(output)

            onRequested()
            var startedMs = 0L
            val saved = camera.imageCapture.takePicture(
                outputFileOptions = options,
                onCaptureStarted = { startedMs = SystemClock.elapsedRealtime() }
            )
            if (debug) {
                val savedMs = SystemClock.elapsedRealtime()
                Log.d("IntervalCapture", "requestMs=$requestMs readyMs=$readyMs startedMs=$startedMs savedMs=$savedMs warmup=$warmup")
            }
            withContext(Dispatchers.IO) { clearPending(output, saved.savedUri) }
            retain = keepBound
            CameraCaptureOutcome(CaptureResult.SUCCESS, output.file, saved.savedUri, availableLocks = camera.testValues(context))
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: ImageCaptureException) {
            CameraCaptureOutcome(
                result = if (exception.imageCaptureError == ImageCapture.ERROR_FILE_IO) {
                    CaptureResult.FAILED_SAVE
                } else {
                    CaptureResult.FAILED_CAPTURE
                },
                file = target?.file,
                errorType = exception::class.java.simpleName,
                errorMessage = exception.message ?: "Capture failed"
            )
        } catch (exception: Exception) {
            CameraCaptureOutcome(
                result = CaptureResult.FAILED_CAMERA_INIT,
                file = target?.file,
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

    private companion object {
        const val SETTLE_TIMEOUT_MILLIS = 5_000L
    }

    private class BoundCamera(
        private val provider: ProcessCameraProvider,
        val jpegQuality: Int,
        val locks: CaptureLocks?,
        testShot: Boolean
    ) : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
        private val tracker = SettleTracker()
        private var settleDeadline: Long? = null
        // Each test shot has its own binding and just one still request.
        private val still = if (testShot) CompletableDeferred<Pair<String, TotalCaptureResult>>() else null
        val imageCapture: ImageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setFlashMode(ImageCapture.FLASH_MODE_OFF)
            .setJpegQuality(jpegQuality)
            .also(::configure)
            .build()

        suspend fun testValues(context: Context): CaptureLocks? {
            val pending = still ?: return null
            // File delivery can race the Camera2 callback. A missing result must not lose the photo.
            val (id, result) = withTimeoutOrNull(1_000L) { pending.await() } ?: return null
            return withContext(Dispatchers.IO) {
                runCatching {
                    val manager = context.getSystemService(CameraManager::class.java)
                    ManualControls(manager.getCameraCharacteristics(id)).available(id, result)
                }.onFailure { Log.w("IntervalCapture", "Cannot read test shot controls", it) }.getOrNull()
            }
        }

        @OptIn(ExperimentalCamera2Interop::class)
        private fun configure(builder: ImageCapture.Builder) {
            val callback = object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    if (still != null && request[CaptureRequest.CONTROL_CAPTURE_INTENT] ==
                        CaptureRequest.CONTROL_CAPTURE_INTENT_STILL_CAPTURE
                    ) {
                        still.complete(session.device.id to result)
                    }
                    if (tracker.isFinished) return
                    tracker.onFrame(
                        aeMode = result[Camera2Result.CONTROL_AE_MODE],
                        aeState = result[Camera2Result.CONTROL_AE_STATE],
                        afMode = result[Camera2Result.CONTROL_AF_MODE],
                        afState = result[Camera2Result.CONTROL_AF_STATE],
                        awbMode = result[Camera2Result.CONTROL_AWB_MODE],
                        awbState = result[Camera2Result.CONTROL_AWB_STATE],
                        lensMoving = locks?.focusDistance != null &&
                            result[Camera2Result.LENS_STATE] == Camera2Result.LENS_STATE_MOVING
                    )
                }
            }
            val interop = Camera2Interop.Extender(builder).setSessionCaptureCallback(callback)
            if (locks != null) interop.applyLocks(locks)
        }

        @OptIn(ExperimentalCamera2Interop::class)
        fun bind() {
            val selector = if (locks == null) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.Builder()
                .requireLensFacing(CameraSelector.LENS_FACING_BACK)
                .addCameraFilter { cameras -> cameras.filter { Camera2CameraInfo.from(it).cameraId == locks.cameraId } }
                .build()
            lifecycle.currentState = Lifecycle.State.RESUMED
            provider.bindToLifecycle(this, selector, imageCapture)
            settleDeadline = SystemClock.elapsedRealtime() + SETTLE_TIMEOUT_MILLIS
        }

        suspend fun awaitWarmup(): String {
            val deadline = settleDeadline ?: return "REUSED"
            settleDeadline = null
            // Frames received during preparation count against the same five-second budget.
            return tracker.await((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)).name
        }

        fun close() {
            tracker.close()
            still?.cancel()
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
    val errorMessage: String? = null,
    val availableLocks: CaptureLocks? = null
)
