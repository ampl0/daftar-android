package ir.daftar.parser

import ir.daftar.core.model.Digits

/** Amount token parsing that never uses floating point. */
object Amounts {

    private val grouped = Regex("^\\d{1,3}([,\u066C.]\\d{3})+$")
    private val plain = Regex("^\\d+$")

    /**
     * Parses a token such as "1,720,000", "۲۰۲۳۱۵۴", "1.720.000" into a Long.
     * Returns null for anything that is not a clean non-negative integer amount.
     */
    fun parse(token: String): Long? {
        var t = Digits.normalize(token)
            .replace(" ", "")
            .replace("\u200C", "")
            .replace("\u066C", ",")
            .trim()
        if (t.isEmpty()) return null
        if (t.startsWith("+")) t = t.substring(1)
        if (t.startsWith("-")) t = t.substring(1)
        if (grouped.matches(t)) {
            t = t.replace(",", "").replace(".", "")
        } else if (!plain.matches(t)) {
            return null
        }
        return t.toLongOrNull()
    }

    /** Balance-style parsing that keeps a leading minus (overdrawn accounts). */
    fun parseSigned(token: String): Long? {
        val t = Digits.normalize(token).trim()
        val negative = t.startsWith("-")
        val value = parse(t) ?: return null
        return if (negative) -value else value
    }

    /**
     * Every number in the text with its position, skipping obvious identifiers
     * (long digit runs are still returned; callers filter by context label).
     */
    fun findAll(text: String): List<AmountToken> {
        val result = mutableListOf<AmountToken>()
        for (m in TOKEN.findAll(text)) {
            val raw = m.value
            val value = parse(raw) ?: continue
            result += AmountToken(value, m.range.first, m.range.last, raw)
        }
        return result
    }

    data class AmountToken(val valueRial: Long, val start: Int, val end: Int, val raw: String)

    /** Unit implied right after an amount ("تومان"), used to convert to rials. */
    fun unitAfter(text: String, endIndex: Int): String? {
        val tail = text.drop(endIndex + 1).take(12)
        return when {
            tail.contains("تومان") || tail.contains("تومن") -> "تومان"
            tail.contains("ریال") || tail.contains("ريال") -> "ریال"
            else -> null
        }
    }

    fun toRial(value: Long, unit: String?): Long =
        if (unit != null && (unit == "تومان" || unit == "تومن")) value * 10 else value

    /** The single most plausible amount in a short text, if exactly one exists. */
    fun singleAmount(text: String): Long? {
        val tokens = findAll(text)
        val filtered = tokens.filter { it.raw.length <= 15 }
        return if (filtered.size == 1) {
            toRial(filtered[0].valueRial, unitAfter(text, filtered[0].end))
        } else {
            null
        }
    }

    // A number: grouped with separators, or a plain run of 1..15 digits.
    private val TOKEN = Regex("(?<![\\d])(\\d{1,3}(?:[,\u066C]\\d{3})+|\\d{1,15})(?![\\d])")
}
