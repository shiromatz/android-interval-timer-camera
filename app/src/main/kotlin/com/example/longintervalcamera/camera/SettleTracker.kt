package com.example.longintervalcamera.camera

import android.hardware.camera2.CameraMetadata

/**
 * Decides from consecutive frames whether exposure, focus, and white balance have settled.
 * Right after the camera opens they start from fixed values, so an immediate photo is too dark.
 */
class SettleTracker(private val requiredFrames: Int = 5) {
    private var settledFrames = 0

    /** Takes the camera's state for one frame. Null means that the device does not report it. */
    fun onFrame(aeState: Int?, afMode: Int?, afState: Int?, awbState: Int?): Boolean {
        val settled = exposureSettled(aeState) && focusSettled(afMode, afState) && whiteBalanceSettled(awbState)
        // A single settled frame can be left over from before the first measurement.
        settledFrames = if (settled) settledFrames + 1 else 0
        return settledFrames >= requiredFrames
    }

    private fun exposureSettled(state: Int?) = when (state) {
        CameraMetadata.CONTROL_AE_STATE_INACTIVE,
        CameraMetadata.CONTROL_AE_STATE_SEARCHING,
        CameraMetadata.CONTROL_AE_STATE_PRECAPTURE -> false
        else -> true
    }

    private fun focusSettled(mode: Int?, state: Int?): Boolean {
        if (mode == null || mode == CameraMetadata.CONTROL_AF_MODE_OFF) return true
        return when (state) {
            CameraMetadata.CONTROL_AF_STATE_INACTIVE,
            CameraMetadata.CONTROL_AF_STATE_PASSIVE_SCAN,
            CameraMetadata.CONTROL_AF_STATE_ACTIVE_SCAN -> false
            else -> true
        }
    }

    private fun whiteBalanceSettled(state: Int?) = when (state) {
        CameraMetadata.CONTROL_AWB_STATE_INACTIVE,
        CameraMetadata.CONTROL_AWB_STATE_SEARCHING -> false
        else -> true
    }
}
