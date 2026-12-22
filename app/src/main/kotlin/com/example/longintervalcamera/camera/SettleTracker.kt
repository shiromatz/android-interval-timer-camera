package com.example.longintervalcamera.camera

import android.hardware.camera2.CameraMetadata
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** One camera binding gets one warm-up, even if the device never reports a settled frame. */
internal class SettleTracker(private val requiredFrames: Int = 5) {
    enum class Result { SETTLED, UNREPORTED, TIMED_OUT, NO_FRAMES }

    private val result = CompletableDeferred<Result>()
    val isFinished: Boolean get() = result.isCompleted
    private var receivedFrame = false
    private var settledFrames = 0

    suspend fun await(timeoutMillis: Long): Result {
        withTimeoutOrNull(timeoutMillis) { result.await() }?.let { return it }
        // Only the first completion wins if the last frame races the timeout.
        synchronized(this) {
            result.complete(if (receivedFrame) Result.TIMED_OUT else Result.NO_FRAMES)
        }
        return result.await()
    }

    fun close() = result.cancel()

    /** Missing states are optional. Still allow several frames for initial metering. */
    @Synchronized
    fun onFrame(
        aeMode: Int?, aeState: Int?, afMode: Int?, afState: Int?, awbMode: Int?, awbState: Int?,
        lensMoving: Boolean = false
    ) {
        if (isFinished) return
        receivedFrame = true
        val settled = !lensMoving &&
            (aeMode == CameraMetadata.CONTROL_AE_MODE_OFF || exposureSettled(aeState)) &&
            focusSettled(afMode, afState) &&
            (awbMode != null && awbMode != CameraMetadata.CONTROL_AWB_MODE_AUTO || whiteBalanceSettled(awbState))
        settledFrames = if (settled) settledFrames + 1 else 0
        if (settledFrames >= requiredFrames) {
            val unreported = aeState == null && afState == null && awbState == null
            result.complete(if (unreported) Result.UNREPORTED else Result.SETTLED)
        }
    }

    private fun exposureSettled(state: Int?) = when (state) {
        null,
        CameraMetadata.CONTROL_AE_STATE_CONVERGED,
        CameraMetadata.CONTROL_AE_STATE_LOCKED,
        CameraMetadata.CONTROL_AE_STATE_FLASH_REQUIRED -> true
        else -> false
    }

    private fun focusSettled(mode: Int?, state: Int?): Boolean {
        if (mode == CameraMetadata.CONTROL_AF_MODE_OFF || mode == CameraMetadata.CONTROL_AF_MODE_EDOF) return true
        return when (state) {
            null,
            CameraMetadata.CONTROL_AF_STATE_PASSIVE_FOCUSED,
            CameraMetadata.CONTROL_AF_STATE_PASSIVE_UNFOCUSED,
            CameraMetadata.CONTROL_AF_STATE_FOCUSED_LOCKED,
            CameraMetadata.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED -> true
            // Single-shot AF stays inactive until a trigger. Continuous AF can start on its own.
            CameraMetadata.CONTROL_AF_STATE_INACTIVE ->
                mode == CameraMetadata.CONTROL_AF_MODE_AUTO || mode == CameraMetadata.CONTROL_AF_MODE_MACRO
            else -> false
        }
    }

    private fun whiteBalanceSettled(state: Int?) = when (state) {
        null,
        CameraMetadata.CONTROL_AWB_STATE_CONVERGED,
        CameraMetadata.CONTROL_AWB_STATE_LOCKED -> true
        else -> false
    }
}
