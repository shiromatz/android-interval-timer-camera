package com.example.longintervalcamera.camera

import android.hardware.camera2.CameraMetadata
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettleTrackerTest {
    private val tracker = SettleTracker(requiredFrames = 3)

    private fun frame(
        ae: Int? = CameraMetadata.CONTROL_AE_STATE_CONVERGED,
        afMode: Int? = CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
        af: Int? = CameraMetadata.CONTROL_AF_STATE_PASSIVE_FOCUSED,
        awb: Int? = CameraMetadata.CONTROL_AWB_STATE_CONVERGED
    ) = tracker.onFrame(ae, afMode, af, awb)

    @Test
    fun needsSeveralSettledFramesInARow() {
        assertFalse(frame())
        assertFalse(frame())
        assertFalse(frame(ae = CameraMetadata.CONTROL_AE_STATE_SEARCHING))
        assertFalse(frame())
        assertFalse(frame())
        assertTrue(frame())
    }

    @Test
    fun waitsForFocusAndWhiteBalance() {
        repeat(5) { assertFalse(frame(af = CameraMetadata.CONTROL_AF_STATE_PASSIVE_SCAN)) }
        repeat(5) { assertFalse(frame(awb = CameraMetadata.CONTROL_AWB_STATE_SEARCHING)) }
    }

    @Test
    fun acceptsDarkScenesAndScenesWithoutFocus() {
        repeat(2) {
            frame(
                ae = CameraMetadata.CONTROL_AE_STATE_FLASH_REQUIRED,
                af = CameraMetadata.CONTROL_AF_STATE_PASSIVE_UNFOCUSED
            )
        }
        assertTrue(frame())
    }

    @Test
    fun doesNotWaitForWhatTheDeviceLacks() {
        repeat(2) { frame(ae = null, afMode = CameraMetadata.CONTROL_AF_MODE_OFF, af = 0, awb = null) }
        assertTrue(frame(ae = null, afMode = null, af = null, awb = null))
    }
}
