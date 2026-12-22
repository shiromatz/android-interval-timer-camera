package com.example.longintervalcamera.data

enum class ScreenMode {
    DIM, TIMING, BATTERY;

    companion object {
        fun restore(name: String?, blackout: Boolean): ScreenMode =
            entries.firstOrNull { it.name == name } ?: if (blackout) DIM else BATTERY
    }
}

data class SessionConfig(
    val sessionId: String,
    val startTimeMillis: Long,
    val endCondition: EndCondition,
    val intervalMillis: Long,
    val saveDirectory: String,
    val jpegQuality: Int,
    val minBatteryPercent: Int,
    val minFreeSpaceBytes: Long,
    val screenMode: ScreenMode,
    val status: SessionStatus,
    val nextCaptureTimeMillis: Long?,
    val capturedCount: Int,
    val lastCaptureTimeMillis: Long?,
    val lastResult: String?,
    val runningStartedTimeMillis: Long? = null,
    val consecutiveCameraFailures: Int = 0,
    /** Attempts that produced no photo: skipped for low battery, or failed. */
    val missedCount: Int = 0,
    val consecutiveFailures: Int = 0,
    val failuresSince: Long? = null,
    val pendingFinalShot: Boolean = false,
    val captureLocks: CaptureLocks? = null
) {
    val blackoutModeEnabled: Boolean get() = screenMode == ScreenMode.DIM
    val targetReached: Boolean get() = endCondition.reached(capturedCount)
    val lastShot: Boolean get() = endCondition is EndCondition.Count && capturedCount == endCondition.photos - 1

    fun afterAttempt(result: CaptureResult, actual: Long, now: Long): SessionConfig {
        // A battery skip is not a device failure and does not change the last shot.
        if (result == CaptureResult.SKIPPED_LOW_BATTERY) {
            return copy(
                runningStartedTimeMillis = null, lastResult = result.name,
                missedCount = missedCount + 1
            )
        }
        val saved = result == CaptureResult.SUCCESS
        val failing = !saved && endCondition !is EndCondition.Timed
        return copy(
            capturedCount = if (saved) capturedCount + 1 else capturedCount,
            lastCaptureTimeMillis = actual,
            lastResult = result.name,
            runningStartedTimeMillis = null,
            consecutiveCameraFailures = if (result == CaptureResult.FAILED_CAMERA_INIT) consecutiveCameraFailures + 1 else 0,
            missedCount = if (result.isMissedCapture) missedCount + 1 else missedCount,
            consecutiveFailures = if (failing) consecutiveFailures + 1 else 0,
            failuresSince = if (failing) failuresSince ?: now else null,
            pendingFinalShot = false
        )
    }

    fun needsFailurePause(now: Long): Boolean = endCondition !is EndCondition.Timed &&
        consecutiveFailures >= 10 && failuresSince != null && now - failuresSince >= 60_000L

    val pauseWarning: Boolean get() = lastResult == RESULT_FAILURE_PAUSE || lastResult == RESULT_UNCERTAIN

    fun paused(reason: String) = copy(
        status = SessionStatus.PAUSED, runningStartedTimeMillis = null,
        lastResult = reason, pendingFinalShot = false
    )

    companion object {
        const val RESULT_RESUMED = "RESUMED"
        const val RESULT_FAILURE_PAUSE = "REPEATED_FAILURES"
        const val RESULT_UNCERTAIN = "FINAL_SHOT_UNCONFIRMED"
    }
}
