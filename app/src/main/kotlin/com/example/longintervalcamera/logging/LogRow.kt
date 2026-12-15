package com.example.longintervalcamera.logging

import com.example.longintervalcamera.data.CaptureResult

/** One line of capture_log.csv, in the column order written by [CaptureLogger]. */
data class LogRow(
    val scheduledTime: String,
    val actualTime: String,
    val result: String,
    val filePath: String,
    val batteryPercent: String,
    val freeSpaceBytes: Long?,
    val errorType: String,
    val errorMessage: String
) {
    val isMissedCapture: Boolean
        get() = CaptureResult.entries.firstOrNull { it.name == result }?.isMissedCapture == true

    companion object {
        private const val COLUMN_COUNT = 9

        /** Returns the rows newest first, without the header or damaged lines. */
        fun parseNewestFirst(csv: String): List<LogRow> = csv.lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("session_id,") }
            .mapNotNull(::parse)
            .toList()
            .asReversed()

        fun parse(line: String): LogRow? {
            val columns = splitCsv(line)
            if (columns.size < COLUMN_COUNT) return null
            return LogRow(
                scheduledTime = columns[1],
                actualTime = columns[2],
                result = columns[3],
                filePath = columns[4],
                batteryPercent = columns[5],
                freeSpaceBytes = columns[6].toLongOrNull(),
                errorType = columns[7],
                errorMessage = columns[8]
            )
        }

        private fun splitCsv(line: String): List<String> {
            val values = mutableListOf<String>()
            val current = StringBuilder()
            var index = 0
            var inQuotes = false
            while (index < line.length) {
                val char = line[index]
                when {
                    char == '"' && inQuotes && index + 1 < line.length && line[index + 1] == '"' -> {
                        current.append('"')
                        index++
                    }
                    char == '"' -> inQuotes = !inQuotes
                    char == ',' && !inQuotes -> {
                        values.add(current.toString())
                        current.clear()
                    }
                    else -> current.append(char)
                }
                index++
            }
            values.add(current.toString())
            return values
        }
    }
}
