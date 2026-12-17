package app.keepsake.gallery.utils

/**
 * Project: Keepsake
 * File: DateUtilsTest
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */


import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.Date

class DateUtilsTest {

    // built in the default time zone, which DateUtils also formats in, so the expected strings hold on any machine
    private val date: Date = Calendar.getInstance().apply {
        clear()
        set(2009, Calendar.FEBRUARY, 14, 2, 31, 30)
    }.time

    @Test
    fun testFormatShortDate() {
        val formattedDate = DateUtils.formatShortDate(date)
        assertEquals("14/02/09", formattedDate)
    }

    @Test
    fun testFormatLongDate() {
        val formattedDate = DateUtils.formatLongDate(date)
        assertEquals("14/02/2009", formattedDate)
    }

    @Test
    fun testFormatLongDateWithTime() {
        val formattedDateTime = DateUtils.formatLongDateWithTime(date)
        assertEquals("14/02/2009 02:31", formattedDateTime)
    }
}
