package ir.daftar.parser

import ir.daftar.core.model.JalaliDate
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** One SMS as handed to the parser. */
data class SmsInput(
    val id: String,
    val address: String,
    val body: String,
    val receivedAt: Instant,
    val subscriptionId: Int? = null,
    val senderLabel: String? = null,
)

/**
 * Bank SMS carry only "MMDD" plus a time ("0903-13:03") and no year. The year is
 * inferred from when the SMS was received: assume the current Jalali year, and
 * step back a year when that would place the message in the future.
 */
object SmsDateInference {

    private val mmdd = Regex("(?<![\\d/])(\\d{2})(\\d{2})\\s*[-/]\\s*(\\d{1,2}):(\\d{2})(?::(\\d{2}))?")

    data class ParsedDate(val jalali: JalaliDate, val time: LocalTime, val instant: Instant)

    fun parse(
        normalized: String,
        receivedAt: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ParsedDate? {
        val m = mmdd.find(normalized) ?: return null
        val month = m.groupValues[1].toIntOrNull() ?: return null
        val day = m.groupValues[2].toIntOrNull() ?: return null
        val hour = m.groupValues[3].toIntOrNull() ?: return null
        val minute = m.groupValues[4].toIntOrNull() ?: return null
        val second = m.groupValues[5].toIntOrNull() ?: 0
        if (month !in 1..12 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null

        val receivedJalali = JalaliDate.of(receivedAt, zone)
        val receivedDate = receivedJalali.toLocalDate()

        // Try the year the message arrived in; if that day does not exist that year
        // (e.g. 1230 in a non-leap year) or would be in the future, step back one year.
        var candidate = tryDate(receivedJalali.year, month, day)
        if (candidate == null || candidate.toLocalDate().isAfter(receivedDate.plusDays(1))) {
            candidate = tryDate(receivedJalali.year - 1, month, day) ?: return null
        }
        if (candidate.toLocalDate().isAfter(receivedDate.plusDays(1))) return null

        val localDateTime = candidate.toLocalDate().atTime(LocalTime.of(hour, minute, second))
        return ParsedDate(candidate, LocalTime.of(hour, minute, second), localDateTime.atZone(zone).toInstant())
    }

    private fun tryDate(year: Int, month: Int, day: Int): JalaliDate? {
        if (day !in 1..JalaliDate.monthLength(year, month)) return null
        return JalaliDate(year, month, day)
    }

    /** Full Jalali date written in the message, e.g. "1405/08/25 23:49:38". */
    fun parseFull(text: String, zone: ZoneId = ZoneId.systemDefault()): ParsedDate? {
        val m = Regex("(14\\d{2})\\s*[/\\-.]\\s*(\\d{1,2})\\s*[/\\-.]\\s*(\\d{1,2})(?:\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?")
            .find(text) ?: return null
        val year = m.groupValues[1].toInt()
        val month = m.groupValues[2].toInt()
        val day = m.groupValues[3].toInt()
        val hour = m.groupValues[4].toIntOrNull() ?: 0
        val minute = m.groupValues[5].toIntOrNull() ?: 0
        val second = m.groupValues[6].toIntOrNull() ?: 0
        if (month !in 1..12 || day !in 1..JalaliDate.monthLength(year, month)) return null
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
        val jalali = JalaliDate(year, month, day)
        val localDateTime = jalali.toLocalDate().atTime(LocalTime.of(hour, minute, second))
        return ParsedDate(jalali, LocalTime.of(hour, minute, second), localDateTime.atZone(zone).toInstant())
    }

    /** Gregorian date written as "2026-08-25" (rare, but some issuers do it). */
    fun parseGregorian(text: String, zone: ZoneId = ZoneId.systemDefault()): ParsedDate? {
        val m = Regex("(20\\d{2})-(\\d{2})-(\\d{2})").find(text) ?: return null
        val date = runCatching {
            LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }.getOrNull() ?: return null
        val jalali = JalaliDate.fromLocalDate(date)
        return ParsedDate(jalali, LocalTime.MIDNIGHT, date.atStartOfDay(zone).toInstant())
    }
}
