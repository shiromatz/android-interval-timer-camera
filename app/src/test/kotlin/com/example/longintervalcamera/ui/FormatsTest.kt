package com.example.longintervalcamera.ui

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

class FormatsTest {
    private val locale = Locale.getDefault()

    @Before
    fun useFixedLocale() = Locale.setDefault(Locale.US)

    @After
    fun restoreLocale() = Locale.setDefault(locale)

    @Test
    fun keepsEnoughDigitsForTheSizeOfOnePhoto() {
        assertEquals("1.35 MB", Formats.bytes(1_350_000L))
        assertEquals("2 MB", Formats.bytes(2_000_000L))
        assertEquals("54 MB", Formats.bytes(54_000_000L))
        assertEquals("2.43 GB", Formats.bytes(1_350_000L * 1_801L))
        assertEquals("124 KB", Formats.bytes(124_000L))
    }
}
