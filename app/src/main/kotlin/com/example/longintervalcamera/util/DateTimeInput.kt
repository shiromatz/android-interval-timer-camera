package com.example.longintervalcamera.util

import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/** Reads typed dates and times. Accepts 2026/12/18 and 2026-12-18, and full-width digits. */
object DateTimeInput {
    private val datePattern = Regex("""(\d{4})[/\-.](\d{1,2})[/\-.](\d{1,2})""")
    private val timePattern = Regex("""(\d{1,2}):(\d{2})""")

    fun parseDate(text: String): LocalDate? {
        val (year, month, day) = datePattern.matchEntire(normalize(text))?.destructured ?: return null
        return try {
            LocalDate.of(year.toInt(), month.toInt(), day.toInt())
        } catch (_: DateTimeException) {
            null
        }
    }

    fun parseTime(text: String): LocalTime? {
        val (hour, minute) = timePattern.matchEntire(normalize(text))?.destructured ?: return null
        return try {
            LocalTime.of(hour.toInt(), minute.toInt())
        } catch (_: DateTimeException) {
            null
        }
    }

    fun toMillis(date: String, time: String, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val day = parseDate(date) ?: return null
        val clock = parseTime(time) ?: return null
        return day.atTime(clock).atZone(zone).toInstant().toEpochMilli()
    }

    // Fields are always written with ASCII digits, so that the parser reads back what the app wrote.
    fun formatDate(date: LocalDate, separator: String): String = listOf(
        String.format(Locale.ROOT, "%04d", date.year),
        String.format(Locale.ROOT, "%02d", date.monthValue),
        String.format(Locale.ROOT, "%02d", date.dayOfMonth)
    ).joinToString(separator)

    fun formatTime(time: LocalTime): String = String.format(Locale.ROOT, "%d:%02d", time.hour, time.minute)

    // NFKC turns full-width digits into ASCII; other scripts' digits, such as Arabic-Indic, need mapping by hand.
    private fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC)
        .map { if (Character.isDigit(it)) '0' + Character.digit(it, 10) else it }
        .joinToString("")
        .trim()
}
