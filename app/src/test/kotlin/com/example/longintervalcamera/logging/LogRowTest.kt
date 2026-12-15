package com.example.longintervalcamera.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogRowTest {
    private fun line(result: String, error: String = "") =
        """"s1","2026-12-15T10:00:00+09:00","2026-12-15T10:00:01+09:00","$result","/p/a.jpg","80","123","$error","a, ""b""""""

    @Test
    fun readsQuotedColumns() {
        val row = requireNotNull(LogRow.parse(line("SUCCESS", "Type")))
        assertEquals("/p/a.jpg", row.filePath)
        assertEquals(123L, row.freeSpaceBytes)
        assertEquals("Type", row.errorType)
        assertEquals("a, \"b\"", row.errorMessage)
        assertNull(LogRow.parse("\"only\",\"three\",\"columns\""))
    }

    @Test
    fun listsNewestFirstWithoutTheHeader() {
        val csv = "session_id,scheduled_time\n${line("SUCCESS")}\n\n${line("FAILED_SAVE")}\n"
        assertEquals(listOf("FAILED_SAVE", "SUCCESS"), LogRow.parseNewestFirst(csv).map { it.result })
    }

    @Test
    fun onlyFailedAndSkippedCapturesCountAsMissed() {
        listOf("SKIPPED_LOW_BATTERY", "SKIPPED_LOW_STORAGE", "FAILED_CAMERA_INIT", "FAILED_CAPTURE", "FAILED_SAVE")
            .forEach { assertTrue(it, LogRow.parse(line(it))!!.isMissedCapture) }
        listOf("SUCCESS", "SESSION_COMPLETED", "SESSION_PAUSED", "SOMETHING_ELSE")
            .forEach { assertFalse(it, LogRow.parse(line(it))!!.isMissedCapture) }
    }
}
