package com.example.longintervalcamera.data

import com.example.longintervalcamera.util.CaptureInterval
import com.example.longintervalcamera.util.CapturePeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class SessionFormTest {
    private val now = LocalDateTime.of(2026, 12, 17, 14, 0, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val form = SessionForm(
        startLater = false, startDate = "2026/12/18", startTime = "6:00",
        interval = "1", intervalUnit = CaptureInterval.MINUTES,
        endMode = EndMode.DURATION, duration = "30", durationUnit = CapturePeriod.MINUTES,
        endDate = "2026/12/19", endTime = "14:00", count = "300",
        jpegQuality = "90", minBattery = "10", minFreeSpaceGb = "1", zone = ZoneOffset.UTC
    )

    @Test
    fun defaultsDescribeHalfAnHourFromNow() {
        assertNull(form.error(now))
        assertEquals(EndCondition.Timed(now + 1_800_000L, fromDuration = true), form.condition(now))
        assertEquals(31L, form.condition(now)!!.estimate(now, form.intervalMillis!!, now))
    }

    @Test
    fun acceptsDailyPhotosForAYear() {
        val year = form.copy(interval = "1", intervalUnit = CaptureInterval.DAYS,
            duration = "365", durationUnit = CapturePeriod.DAYS)
        assertNull(year.error(now))
        assertEquals(366L, year.condition(now)!!.estimate(now, year.intervalMillis!!, now))
    }

    @Test
    fun secondsStopAtFiftyNine() {
        val seconds = form.copy(interval = "59", intervalUnit = CaptureInterval.SECONDS)
        assertNull(seconds.error(now))
        assertEquals(FormError.INTERVAL_SECONDS, seconds.copy(interval = "60").error(now))
        assertEquals(FormError.INTERVAL, form.copy(interval = "0").error(now))
        assertEquals(FormError.INTERVAL, form.copy(interval = "").error(now))
    }

    @Test
    fun theCurrentMinuteStillCountsAsAStart() {
        val later = form.copy(startLater = true, startDate = "2026/12/17")
        assertNull(later.copy(startTime = "14:00").error(now))
        assertEquals(FormError.START_PAST, later.copy(startTime = "13:59").error(now))
        assertEquals(FormError.START_FORMAT, later.copy(startTime = "1").error(now))
    }

    @Test
    fun aDatedEndMustFollowTheStart() {
        val dated = form.copy(startLater = true, endMode = EndMode.DATE_TIME)
        assertNull(dated.error(now))
        assertEquals(FormError.END_ORDER, dated.copy(endDate = "2026/12/18", endTime = "6:00").error(now))
        assertEquals(FormError.END_FORMAT, dated.copy(endDate = "2026/2/30").error(now))
    }

    @Test
    fun reportsTheOtherFields() {
        assertEquals(FormError.DURATION, form.copy(duration = "0").error(now))
        assertEquals(FormError.DURATION, form.copy(duration = "999999999", durationUnit = CapturePeriod.DAYS).error(now))
        assertEquals(FormError.COUNT, form.copy(endMode = EndMode.COUNT, count = "").error(now))
        assertNull(form.copy(endMode = EndMode.MANUAL, duration = "", count = "").error(now))
        assertEquals(FormError.JPEG_QUALITY, form.copy(jpegQuality = "101").error(now))
        assertEquals(FormError.MIN_BATTERY, form.copy(minBattery = "").error(now))
        assertEquals(FormError.MIN_FREE_SPACE, form.copy(minFreeSpaceGb = ".").error(now))
    }
}
