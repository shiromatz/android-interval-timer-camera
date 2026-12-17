package com.example.longintervalcamera.camera

import android.hardware.camera2.CameraMetadata
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettleTrackerTest {
    private val tracker = SettleTracker(requiredFrames = 3)

    private fun frame(
        ae: Int? = CameraMetadata.CONTROL_AE_STATE_CONVERGED,
        afMode: Int? = CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
        af: Int? = CameraMetadata.CONTROL_AF_STATE_PASSIVE_FOCUSED,
        awb: Int? = CameraMetadata.CONTROL_AWB_STATE_CONVERGED,
        aeMode: Int? = CameraMetadata.CONTROL_AE_MODE_ON,
        awbMode: Int? = CameraMetadata.CONTROL_AWB_MODE_AUTO
    ): Boolean {
        tracker.onFrame(aeMode, ae, afMode, af, awbMode, awb)
        return tracker.isFinished
    }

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
        repeat(5) { assertFalse(frame(afMode = null, af = CameraMetadata.CONTROL_AF_STATE_ACTIVE_SCAN)) }
        repeat(5) { assertFalse(frame(af = CameraMetadata.CONTROL_AF_STATE_INACTIVE)) }
        repeat(5) { assertFalse(frame(awb = CameraMetadata.CONTROL_AWB_STATE_SEARCHING)) }
        repeat(5) { assertFalse(frame(awb = CameraMetadata.CONTROL_AWB_STATE_INACTIVE)) }
        repeat(5) { assertFalse(frame(ae = CameraMetadata.CONTROL_AE_STATE_PRECAPTURE)) }
        repeat(5) { assertFalse(frame(ae = CameraMetadata.CONTROL_AE_STATE_INACTIVE)) }
    }

    @Test
    fun ignoresDisabledControlsAndFocusModesThatNeedATrigger() = runBlocking {
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { tracker.await(5_000) }
        for (mode in listOf(
            CameraMetadata.CONTROL_AF_MODE_EDOF,
            CameraMetadata.CONTROL_AF_MODE_AUTO,
            CameraMetadata.CONTROL_AF_MODE_MACRO
        )) {
            frame(
                aeMode = CameraMetadata.CONTROL_AE_MODE_OFF,
                ae = CameraMetadata.CONTROL_AE_STATE_INACTIVE,
                afMode = mode,
                af = CameraMetadata.CONTROL_AF_STATE_INACTIVE,
                awbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
                awb = CameraMetadata.CONTROL_AWB_STATE_INACTIVE
            )
        }
        assertTrue(tracker.isFinished)
        assertEquals(SettleTracker.Result.SETTLED, waiting.await())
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
    fun doesNotWaitForWhatTheDeviceLacks() = runBlocking {
        repeat(2) { assertFalse(frame(ae = null, afMode = null, af = null, awb = null)) }
        assertTrue(frame(ae = null, afMode = null, af = null, awb = null))
        assertEquals(SettleTracker.Result.UNREPORTED, tracker.await(100))
    }

    @Test
    fun supportsFixedFocusAndLockedControls() {
        repeat(3) {
            frame(
                ae = CameraMetadata.CONTROL_AE_STATE_LOCKED,
                afMode = CameraMetadata.CONTROL_AF_MODE_OFF,
                af = CameraMetadata.CONTROL_AF_STATE_INACTIVE,
                awb = CameraMetadata.CONTROL_AWB_STATE_LOCKED
            )
        }
        assertTrue(tracker.isFinished)
    }

    @Test
    fun timeoutIsFinalForThisBindingEvenIfFramesArriveLater() = runBlocking {
        frame(ae = CameraMetadata.CONTROL_AE_STATE_SEARCHING)
        assertEquals(SettleTracker.Result.TIMED_OUT, tracker.await(0))
        assertTrue(tracker.isFinished)
        repeat(3) { frame() }
        assertEquals(SettleTracker.Result.TIMED_OUT, tracker.await(100))
        val rebound = SettleTracker()
        assertFalse(rebound.isFinished)
        assertEquals(SettleTracker.Result.NO_FRAMES, rebound.await(0))
    }

    @Test
    fun closingWhileWaitingCancelsTheWait() = runBlocking {
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { tracker.await(5_000) }
        tracker.close()
        repeat(3) { frame() }
        waiting.join()
        assertTrue(waiting.isCancelled)
    }
}
