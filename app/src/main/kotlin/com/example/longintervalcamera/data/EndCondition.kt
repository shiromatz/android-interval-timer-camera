package com.example.longintervalcamera.data

import com.example.longintervalcamera.util.SessionMath

/** Persist names, never the positions of the controls in the form. */
enum class EndMode { DURATION, DATE_TIME, COUNT, MANUAL }

sealed class EndCondition(val mode: EndMode) {
    data class Timed(val until: Long, val fromDuration: Boolean) :
        EndCondition(if (fromDuration) EndMode.DURATION else EndMode.DATE_TIME)

    data class Count(val photos: Int) : EndCondition(EndMode.COUNT) {
        init { require(photos > 0) }
    }

    data object Manual : EndCondition(EndMode.MANUAL)

    fun reached(saved: Int): Boolean = this is Count && saved >= photos

    fun excludes(slot: Long): Boolean = this is Timed && slot > until

    fun estimate(start: Long, interval: Long, now: Long): Long? = when (this) {
        is Timed -> SessionMath.estimateRemainingCaptures(start, until, interval, now)
        is Count -> photos.toLong()
        Manual -> null
    }

    companion object {
        fun restore(mode: String?, start: Long, end: Long?, count: Int?): EndCondition? = when (mode) {
            // Before end modes, even presets were stored as absolute timestamps.
            null, EndMode.DURATION.name, EndMode.DATE_TIME.name ->
                end?.takeIf { it >= start && it > 0 }?.let {
                    Timed(it, mode == EndMode.DURATION.name || (mode == null && it > start && (it - start) % 1000L == 0L))
                }
            EndMode.COUNT.name -> count?.takeIf { it > 0 }?.let { Count(it) }
            EndMode.MANUAL.name -> Manual
            else -> null
        }
    }
}
