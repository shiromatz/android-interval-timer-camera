package com.example.longintervalcamera.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class DateTimeInputTest {
    @Test
    fun acceptsBothSeparatorsAndFullWidthDigits() {
        val expected = LocalDate.of(2026, 12, 8)
        for (text in listOf("2026/12/08", "2026-12-8", " 2026/12/8 ", "２０２６／１２／０８")) {
            assertEquals(text, expected, DateTimeInput.parseDate(text))
        }
        assertEquals(LocalTime.of(6, 5), DateTimeInput.parseTime("6:05"))
        assertEquals(LocalTime.of(14, 0), DateTimeInput.parseTime("１４：００"))
    }

    @Test
    fun rejectsDatesAndTimesThatDoNotExist() {
        for (text in listOf("", "2026/2/29", "2026/13/1", "12/18")) assertNull(text, DateTimeInput.parseDate(text))
        for (text in listOf("", "24:00", "6:60", "6:5")) assertNull(text, DateTimeInput.parseTime(text))
    }

    @Test
    fun readsBackWhatItFormats() {
        val date = LocalDate.of(2027, 1, 5)
        val time = LocalTime.of(6, 5)
        for (separator in listOf("/", "-")) {
            val typed = DateTimeInput.formatDate(date, separator)
            val expected = date.atTime(time).toInstant(ZoneOffset.UTC).toEpochMilli()
            assertEquals(expected, DateTimeInput.toMillis(typed, DateTimeInput.formatTime(time), ZoneOffset.UTC))
        }
    }
}
