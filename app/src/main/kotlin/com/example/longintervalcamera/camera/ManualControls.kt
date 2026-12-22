package com.example.longintervalcamera.camera

import android.hardware.camera2.CameraCharacteristics as Characteristics
import android.hardware.camera2.CaptureRequest as Request
import android.hardware.camera2.CaptureResult as Result
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.RggbChannelVector
import android.os.Build
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.ImageCapture
import com.example.longintervalcamera.data.CaptureLocks

/** A lock must be reproducible after closing the camera. AE/AWB lock flags alone cannot do that. */
internal class ManualControls(private val info: Characteristics) {
    private val keys = info.availableCaptureRequestKeys
    private val capabilities = info[Characteristics.REQUEST_AVAILABLE_CAPABILITIES] ?: intArrayOf()

    fun available(cameraId: String, result: Result) = CaptureLocks(
        cameraId, exposure(result), focusDistance(result), whiteBalance(result)
    )

    private fun exposure(result: Result): CaptureLocks.Exposure? {
        if (Characteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR !in capabilities ||
            !supports(Characteristics.CONTROL_AE_AVAILABLE_MODES, Request.CONTROL_AE_MODE_OFF) ||
            Request.CONTROL_AE_MODE !in keys || Request.SENSOR_EXPOSURE_TIME !in keys ||
            Request.SENSOR_SENSITIVITY !in keys || Request.SENSOR_FRAME_DURATION !in keys ||
            result[Result.FLASH_STATE] == Result.FLASH_STATE_FIRED
        ) return null
        val time = result[Result.SENSOR_EXPOSURE_TIME] ?: return null
        val iso = result[Result.SENSOR_SENSITIVITY] ?: return null
        val maxFrame = info[Characteristics.SENSOR_INFO_MAX_FRAME_DURATION] ?: return null
        if (info[Characteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE]?.contains(time) != true ||
            info[Characteristics.SENSOR_INFO_SENSITIVITY_RANGE]?.contains(iso) != true || time > maxFrame
        ) return null
        val frame = (result[Result.SENSOR_FRAME_DURATION] ?: time).coerceIn(time, maxFrame)
        val boost = result[Result.CONTROL_POST_RAW_SENSITIVITY_BOOST]?.takeIf {
            Request.CONTROL_POST_RAW_SENSITIVITY_BOOST in keys &&
                info[Characteristics.CONTROL_POST_RAW_SENSITIVITY_BOOST_RANGE]?.contains(it) == true
        }
        val aperture = result[Result.LENS_APERTURE]?.takeIf { value ->
            Request.LENS_APERTURE in keys && info[Characteristics.LENS_INFO_AVAILABLE_APERTURES]?.any { it == value } == true
        }
        return CaptureLocks.Exposure(time, iso, frame, boost, aperture)
    }

    private fun focusDistance(result: Result): Float? {
        val nearest = info[Characteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE] ?: return null
        if (nearest <= 0f || Request.LENS_FOCUS_DISTANCE !in keys || Request.CONTROL_AF_MODE !in keys ||
            !supports(Characteristics.CONTROL_AF_AVAILABLE_MODES, Request.CONTROL_AF_MODE_OFF) ||
            result[Result.LENS_STATE] == Result.LENS_STATE_MOVING
        ) return null
        // Zero diopters is a valid distance (infinity) on an adjustable lens.
        return result[Result.LENS_FOCUS_DISTANCE]?.takeIf { it in 0f..nearest }
    }

    private fun whiteBalance(result: Result): CaptureLocks.WhiteBalance? {
        if (Characteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING !in capabilities ||
            !supports(Characteristics.CONTROL_AWB_AVAILABLE_MODES, Request.CONTROL_AWB_MODE_OFF) ||
            Request.CONTROL_AWB_MODE !in keys || Request.COLOR_CORRECTION_MODE !in keys ||
            Request.COLOR_CORRECTION_GAINS !in keys || Request.COLOR_CORRECTION_TRANSFORM !in keys
        ) return null
        if (Build.VERSION.SDK_INT >= 36 &&
            !supports(Characteristics.COLOR_CORRECTION_AVAILABLE_MODES, Request.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
        ) return null
        val gains = result[Result.COLOR_CORRECTION_GAINS] ?: return null
        val matrix = result[Result.COLOR_CORRECTION_TRANSFORM] ?: return null
        return runCatching {
            val elements = IntArray(18)
            matrix.copyElements(elements, 0)
            CaptureLocks.WhiteBalance(List(4) { gains.getComponent(it) }, elements.toList())
        }.getOrNull()
    }

    private fun supports(key: Characteristics.Key<IntArray>, mode: Int) = info[key]?.contains(mode) == true
}

@OptIn(ExperimentalCamera2Interop::class)
internal fun Camera2Interop.Extender<ImageCapture>.applyLocks(locks: CaptureLocks) {
    locks.exposure?.let {
        setCaptureRequestOption(Request.CONTROL_AE_MODE, Request.CONTROL_AE_MODE_OFF)
        setCaptureRequestOption(Request.SENSOR_EXPOSURE_TIME, it.timeNs)
        setCaptureRequestOption(Request.SENSOR_SENSITIVITY, it.iso)
        setCaptureRequestOption(Request.SENSOR_FRAME_DURATION, it.frameNs)
        it.boost?.let { value -> setCaptureRequestOption(Request.CONTROL_POST_RAW_SENSITIVITY_BOOST, value) }
        it.aperture?.let { value -> setCaptureRequestOption(Request.LENS_APERTURE, value) }
    }
    locks.focusDistance?.let {
        setCaptureRequestOption(Request.CONTROL_AF_MODE, Request.CONTROL_AF_MODE_OFF)
        setCaptureRequestOption(Request.LENS_FOCUS_DISTANCE, it)
    }
    locks.whiteBalance?.let {
        setCaptureRequestOption(Request.CONTROL_AWB_MODE, Request.CONTROL_AWB_MODE_OFF)
        setCaptureRequestOption(Request.COLOR_CORRECTION_MODE, Request.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
        val gains = it.gains
        setCaptureRequestOption(Request.COLOR_CORRECTION_GAINS, RggbChannelVector(gains[0], gains[1], gains[2], gains[3]))
        setCaptureRequestOption(Request.COLOR_CORRECTION_TRANSFORM, ColorSpaceTransform(it.transform.toIntArray()))
    }
}
