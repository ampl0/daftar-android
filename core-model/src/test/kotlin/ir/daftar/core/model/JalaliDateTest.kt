package ir.daftar.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class JalaliDateTest {

    @Test
    fun `converts known anchor dates to Jalali`() {
        assertEquals(JalaliDate(1405, 1, 1), JalaliDate.fromLocalDate(LocalDate.of(2026, 3, 21)))
        assertEquals(JalaliDate(1403, 1, 1), JalaliDate.fromLocalDate(LocalDate.of(2024, 3, 20)))
        assertEquals(JalaliDate(1357, 11, 22), JalaliDate.fromLocalDate(LocalDate.of(1979, 2, 11)))
        assertEquals(JalaliDate(1378, 10, 11), JalaliDate.fromLocalDate(LocalDate.of(2000, 1, 1)))
        assertEquals(JalaliDate(1405, 9, 7), JalaliDate.fromLocalDate(LocalDate.of(2026, 11, 28)))
    }

    @Test
    fun `new year boundary is exact`() {
        // 1404 is the leap year: its Esfand has 30 days, so 1404/12/30 is the last day.
        val lastDay = JalaliDate(1404, 12, 30).toLocalDate()
        assertEquals(LocalDate.of(2026, 3, 20), lastDay)
        assertEquals(JalaliDate(1404, 12, 30), JalaliDate.fromLocalDate(lastDay))
        assertEquals(JalaliDate(1405, 1, 1), JalaliDate.fromLocalDate(lastDay.plusDays(1)))
    }

    @Test
    fun `1404 is leap and 1403 is not`() {
        assertTrue(JalaliDate.isLeapYear(1404))
        assertFalse(JalaliDate.isLeapYear(1403))
        assertEquals(30, JalaliDate.monthLength(1404, 12))
        assertEquals(29, JalaliDate.monthLength(1403, 12))
        assertEquals(31, JalaliDate.monthLength(1405, 1))
        assertEquals(30, JalaliDate.monthLength(1405, 8))
    }

    @Test
    fun `round trips every day of a decade`() {
        var date = LocalDate.of(2020, 1, 1)
        val end = LocalDate.of(2030, 12, 31)
        while (!date.isAfter(end)) {
            val jalali = JalaliDate.fromLocalDate(date)
            assertEquals("round trip failed for $date -> $jalali", date, jalali.toLocalDate())
            date = date.plusDays(1)
        }
    }

    @Test
    fun `parses loose formats`() {
        assertEquals(JalaliDate(1405, 6, 10), JalaliDate.parse("1405-06-10"))
        assertEquals(JalaliDate(1405, 6, 10), JalaliDate.parse("۱۴۰۵/۶/۱۰"))
        assertEquals(JalaliDate(1405, 8, 25), JalaliDate.parse("تا 1405/08/25 23:49:38"))
        assertNull(JalaliDate.parse("1405/13/01"))
        assertNull(JalaliDate.parse("1403/12/30")) // 1403 is not a leap year
        assertNull(JalaliDate.parse("hello"))
    }

    @Test
    fun `arithmetic across month and year edges`() {
        assertEquals(JalaliDate(1405, 1, 1), JalaliDate(1404, 12, 30).plusDays(1))
        assertEquals(JalaliDate(1405, 7, 1), JalaliDate(1405, 6, 31).plusDays(1))
        assertEquals(JalaliDate(1405, 10, 1), JalaliDate(1405, 9, 30).plusDays(1))
        assertEquals(1L, JalaliDate(1405, 9, 6).daysUntil(JalaliDate(1405, 9, 7)))
        assertEquals("1405-09", JalaliDate(1405, 9, 7).periodKey())
        assertEquals(366, JalaliDate(1404, 12, 30).dayOfYear())
    }

    @Test
    fun `formats with persian digits`() {
        assertEquals("۱۴۰۵/۰۹/۰۷", JalaliDate(1405, 9, 7).format())
        assertEquals("1405/09/07", JalaliDate(1405, 9, 7).format(persianDigits = false))
        assertEquals("آذر ۱۴۰۵", JalaliDate(1405, 9, 7).monthLabel())
    }

    @Test
    fun `plusMonths clamps to month length`() {
        assertEquals(JalaliDate(1405, 7, 30), JalaliDate(1405, 6, 31).plusMonths(1))
        assertEquals(JalaliDate(1405, 1, 29), JalaliDate(1403, 12, 29).plusMonths(13))
        assertEquals(JalaliDate(1404, 12, 30), JalaliDate(1404, 6, 31).plusMonths(6))
    }

    @Test
    fun `date time parsing keeps the clock`() {
        val (date, time) = JalaliDate.parseDateTime("1405/08/25 23:49:38")!!
        assertEquals(JalaliDate(1405, 8, 25), date)
        assertEquals(23, time.hour)
        assertEquals(49, time.minute)
        assertEquals(38, time.second)
    }
}
