package com.example.longintervalcamera.data

import org.json.JSONArray
import org.json.JSONObject

/** Only the values chosen from one test photo travel with a session. Null means automatic. */
data class CaptureLocks(
    val cameraId: String,
    val exposure: Exposure?,
    val focusDistance: Float?,
    val whiteBalance: WhiteBalance?
) {
    data class Exposure(
        val timeNs: Long,
        val iso: Int,
        val frameNs: Long,
        val boost: Int?,
        val aperture: Float?
    )

    // Lists give a restored session value equality, including the nine rational matrix entries.
    data class WhiteBalance(val gains: List<Float>, val transform: List<Int>) {
        init {
            require(gains.size == 4 && gains.all { it.isFinite() && it > 0 })
            require(transform.size == 18 && (1 until 18 step 2).all { transform[it] != 0 })
        }
    }

    fun select(lockExposure: Boolean, lockFocus: Boolean, lockWhiteBalance: Boolean): CaptureLocks? =
        copy(
            exposure = exposure.takeIf { lockExposure },
            focusDistance = focusDistance.takeIf { lockFocus },
            whiteBalance = whiteBalance.takeIf { lockWhiteBalance }
        ).takeIf { it.exposure != null || it.focusDistance != null || it.whiteBalance != null }

    fun encode(): String = JSONObject().apply {
        put("camera", cameraId)
        exposure?.let {
            put("timeNs", it.timeNs)
            put("iso", it.iso)
            put("frameNs", it.frameNs)
            put("boost", it.boost)
            put("aperture", it.aperture)
        }
        put("focus", focusDistance)
        whiteBalance?.let {
            put("gains", JSONArray(it.gains))
            put("transform", JSONArray(it.transform))
        }
    }.toString()

    companion object {
        fun decode(value: String?): CaptureLocks? {
            if (value == null) return null
            return runCatching {
                with(JSONObject(value)) {
                    CaptureLocks(
                        cameraId = getString("camera"),
                        exposure = if (has("timeNs")) Exposure(
                            getLong("timeNs"), getInt("iso"), getLong("frameNs"),
                            if (has("boost")) getInt("boost") else null,
                            if (has("aperture")) getDouble("aperture").toFloat() else null
                        ) else null,
                        focusDistance = if (has("focus")) getDouble("focus").toFloat() else null,
                        whiteBalance = optJSONArray("gains")?.let { gains ->
                            val transform = getJSONArray("transform")
                            WhiteBalance(
                                List(gains.length()) { gains.getDouble(it).toFloat() },
                                List(transform.length()) { transform.getInt(it) }
                            )
                        }
                    )
                }
            }.getOrNull()
        }
    }
}
