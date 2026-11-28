package ir.daftar.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * A Jalali (Solar Hijri) calendar date.
 *
 * Conversion uses the arithmetic Persian calendar (2820-year cycle, the
 * Calendrical Calculations formulation) in integer R.D. day counts, so it has no
 * floating point error and round-trips exactly. 1404 is a leap year; 1403 is not.
 */
data class JalaliDate(val year: Int, val month: Int, val day: Int) : Comparable<JalaliDate> {

    init {
        require(month in 1..12) { "month out of range: $month" }
        require(day in 1..31) { "day out of range: $day" }
        require(year in 1200..1700) { "year out of range: $year" }
    }

    // ---------------------------------------------------------------- conversions

    /** R.D. (rata die) day number, where R.D. 1 == 0001-01-01 Gregorian. */
    fun toOrdinal(): Long = persianToOrdinal(year, month, day)

    fun toLocalDate(): LocalDate = LocalDate.ofEpochDay(toOrdinal() - GREGORIAN_EPOCH_RD)

    fun toEpochDay(): Long = toOrdinal() - GREGORIAN_EPOCH_RD

    fun plusDays(days: Long): JalaliDate = fromOrdinal(toOrdinal() + days)

    fun minusDays(days: Long): JalaliDate = plusDays(-days)

    fun plusMonths(months: Int): JalaliDate {
        val total = year * 12 + (month - 1) + months
        val newYear = Math.floorDiv(total, 12)
        val newMonth = Math.floorMod(total, 12) + 1
        return JalaliDate(newYear, newMonth, day.coerceAtMost(monthLength(newYear, newMonth)))
    }

    fun atStartOfDay(zone: ZoneId = ZoneId.systemDefault()): Instant =
        toLocalDate().atStartOfDay(zone).toInstant()

    fun weekdayIndex(): Int = when (toLocalDate().dayOfWeek) {
        java.time.DayOfWeek.SATURDAY -> 0
        java.time.DayOfWeek.SUNDAY -> 1
        java.time.DayOfWeek.MONDAY -> 2
        java.time.DayOfWeek.TUESDAY -> 3
        java.time.DayOfWeek.WEDNESDAY -> 4
        java.time.DayOfWeek.THURSDAY -> 5
        java.time.DayOfWeek.FRIDAY -> 6
    }

    /** 1-based day of the Jalali year. */
    fun dayOfYear(): Int {
        var acc = 0
        for (m in 1 until month) acc += monthLength(year, m)
        return acc + day
    }

    fun daysUntil(other: JalaliDate): Long = other.toOrdinal() - toOrdinal()

    fun format(persianDigits: Boolean = true): String {
        val raw = "%04d/%02d/%02d".format(year, month, day)
        return if (persianDigits) Digits.toPersian(raw) else raw
    }

    fun formatLong(persianDigits: Boolean = true): String {
        val raw = "${monthName(month)} $day، $year"
        return if (persianDigits) Digits.toPersian(raw) else raw
    }

    /** "مرداد ۱۴۰۵" */
    fun monthLabel(persianDigits: Boolean = true): String {
        val raw = "${monthName(month)} $year"
        return if (persianDigits) Digits.toPersian(raw) else raw
    }

    /** Stable, sortable period key: "1405-08". */
    fun periodKey(): String = "%04d-%02d".format(year, month)

    override fun compareTo(other: JalaliDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    override fun toString(): String = format(persianDigits = false)

    companion object {
        /** 0001-01-01 Gregorian expressed as R.D. is 1; 1970-01-01 is R.D. 719163. */
        private const val GREGORIAN_EPOCH_RD = 719_163L
        private const val PERSIAN_EPOCH_OFFSET = 226_895L

        val MONTH_NAMES = arrayOf(
            "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند",
        )
        val WEEKDAY_NAMES = arrayOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه")

        fun monthName(month: Int): String = MONTH_NAMES[(month - 1).coerceIn(0, 11)]

        private fun persianToOrdinal(jy: Int, jm: Int, jd: Int): Long {
            val epBase = jy - 474
            val epYear = 474 + Math.floorMod(epBase, 2820)
            val dayOfYearPart = if (jm <= 7) (jm - 1) * 31L else (jm - 1) * 30L + 6L
            val leapAdjust = Math.floorDiv(epYear * 682L - 110L, 2816L)
            return jd.toLong() + dayOfYearPart + leapAdjust +
                (epYear - 1L) * 365L +
                Math.floorDiv(epBase.toLong(), 2820L) * 1_029_983L +
                PERSIAN_EPOCH_OFFSET
        }

        private fun fromOrdinal(rd: Long): JalaliDate {
            val depoch = rd - persianToOrdinal(475, 1, 1)
            val cycle = Math.floorDiv(depoch, 1_029_983L)
            val cyear = Math.floorMod(depoch, 1_029_983L)
            val ycycle: Long = if (cyear == 1_029_982L) {
                2820L
            } else {
                val aux1 = cyear / 366L
                val aux2 = cyear % 366L
                Math.floorDiv(2134L * aux1 + 2816L * aux2 + 2815L, 1_028_522L) + aux1 + 1L
            }
            var year = ycycle + 2820L * cycle + 474L
            if (year <= 0L) year -= 1L
            val yday = rd - persianToOrdinal(year.toInt(), 1, 1) + 1L
            val month = if (yday <= 186L) (yday + 30L) / 31L else (yday - 6L + 29L) / 30L
            val day = rd - persianToOrdinal(year.toInt(), month.toInt(), 1) + 1L
            return JalaliDate(year.toInt(), month.toInt(), day.toInt())
        }

        fun fromLocalDate(date: LocalDate): JalaliDate = fromOrdinal(date.toEpochDay() + GREGORIAN_EPOCH_RD)

        fun fromEpochDay(epochDay: Long): JalaliDate = fromOrdinal(epochDay + GREGORIAN_EPOCH_RD)

        fun today(zone: ZoneId = ZoneId.systemDefault()): JalaliDate = fromLocalDate(LocalDate.now(zone))

        fun of(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): JalaliDate =
            fromLocalDate(instant.atZone(zone).toLocalDate())

        fun isLeapYear(jy: Int): Boolean =
            persianToOrdinal(jy + 1, 1, 1) - persianToOrdinal(jy, 1, 1) == 366L

        fun monthLength(jy: Int, jm: Int): Int = when {
            jm <= 6 -> 31
            jm <= 11 -> 30
            isLeapYear(jy) -> 30
            else -> 29
        }

        /**
         * Parses loose Jalali text: "1405-06-10", "1405/6/10", "۱۴۰۵/۰۶/۱۰".
         * Returns null when the components do not form a valid Jalali date.
         */
        fun parse(text: String): JalaliDate? {
            val normalized = Digits.normalize(text)
            val m = Regex("(\\d{4})\\s*[/\\-.]\\s*(\\d{1,2})\\s*[/\\-.]\\s*(\\d{1,2})").find(normalized)
                ?: return null
            val y = m.groupValues[1].toIntOrNull() ?: return null
            val mo = m.groupValues[2].toIntOrNull() ?: return null
            val d = m.groupValues[3].toIntOrNull() ?: return null
            if (y !in 1200..1700) return null
            if (mo !in 1..12) return null
            if (d !in 1..monthLength(y, mo)) return null
            return JalaliDate(y, mo, d)
        }

        /** Parses "تا 1405/08/25 23:49:38" into a Jalali date plus time of day. */
        fun parseDateTime(
            text: String,
            zone: ZoneId = ZoneId.systemDefault(),
        ): Pair<JalaliDate, LocalTime>? {
            val date = parse(text) ?: return null
            val normalized = Digits.normalize(text)
            val t = Regex("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?").find(normalized)
            val time = if (t != null) {
                val h = t.groupValues[1].toIntOrNull() ?: 0
                val mi = t.groupValues[2].toIntOrNull() ?: 0
                val s = t.groupValues[3].toIntOrNull() ?: 0
                if (h in 0..23 && mi in 0..59 && s in 0..59) LocalTime.of(h, mi, s) else LocalTime.MIDNIGHT
            } else {
                LocalTime.MIDNIGHT
            }
            return date to time
        }

        fun fromDateTime(date: JalaliDate, time: LocalTime, zone: ZoneId = ZoneId.systemDefault()): Instant =
            date.toLocalDate().atTime(time).atZone(zone).toInstant()
    }
}
