package ir.daftar.core.model

import java.math.BigDecimal
import java.math.RoundingMode

enum class CurrencyUnit(val label: String) {
    RIAL("ریال"),
    TOMAN("تومان"),
}

/**
 * All stored amounts are Long rials. Formatting never uses floating point.
 */
object Money {

    const val RIALS_PER_TOMAN = 10L

    fun toman(rial: Long): Long = rial / RIALS_PER_TOMAN

    fun rial(toman: Long): Long = toman * RIALS_PER_TOMAN

    /** 1720000 -> "1,720,000" */
    fun group(value: Long): String {
        val negative = value < 0
        val digits = Math.abs(value).toString()
        val sb = StringBuilder()
        for ((i, ch) in digits.withIndex()) {
            if (i > 0 && (digits.length - i) % 3 == 0) sb.append(',')
            sb.append(ch)
        }
        return if (negative) "-$sb" else sb.toString()
    }

    fun formatPlain(rial: Long, unit: CurrencyUnit, persianDigits: Boolean = true): String {
        val value = if (unit == CurrencyUnit.TOMAN) toman(rial) else rial
        val grouped = group(value)
        return if (persianDigits) Digits.toPersian(grouped) else grouped
    }

    /** "۱٬۷۲۰٬۰۰۰ ریال" style (thousands separator is the Arabic thousands comma). */
    fun format(
        rial: Long,
        unit: CurrencyUnit = CurrencyUnit.RIAL,
        persianDigits: Boolean = true,
        withLabel: Boolean = true,
    ): String {
        val value = if (unit == CurrencyUnit.TOMAN) toman(rial) else rial
        var grouped = group(value)
        if (persianDigits) {
            grouped = Digits.toPersian(grouped).replace(",", "٬")
        }
        return if (withLabel) "$grouped ${unit.label}" else grouped
    }

    fun formatSigned(rial: Long, unit: CurrencyUnit = CurrencyUnit.RIAL, persianDigits: Boolean = true): String {
        val sign = if (rial > 0) "+" else if (rial < 0) "−" else ""
        return sign + format(Math.abs(rial), unit, persianDigits)
    }

    /** Very large numbers get a compact form used in charts and chips. */
    fun compact(rial: Long, unit: CurrencyUnit = CurrencyUnit.RIAL, persianDigits: Boolean = true): String {
        val value = if (unit == CurrencyUnit.TOMAN) toman(rial) else rial
        val abs = Math.abs(value)
        val text = when {
            abs >= 1_000_000_000L -> trim(BigDecimal(abs).divide(BigDecimal(1_000_000_000L), 1, RoundingMode.HALF_UP)) + " میلیارد"
            abs >= 1_000_000L -> trim(BigDecimal(abs).divide(BigDecimal(1_000_000L), 1, RoundingMode.HALF_UP)) + " میلیون"
            abs >= 1_000L -> trim(BigDecimal(abs).divide(BigDecimal(1_000L), 0, RoundingMode.HALF_UP)) + " هزار"
            else -> abs.toString()
        }
        val signed = if (value < 0) "−$text" else text
        return if (persianDigits) Digits.toPersian(signed) else signed
    }

    private fun trim(bd: BigDecimal): String {
        val s = bd.stripTrailingZeros().toPlainString()
        return s
    }

    /**
     * Parses a user-typed amount into rials of [unit]. Accepts Persian/Arabic digits,
     * thousands separators, "٬", "." and "," and a trailing "تومان"/"ریال".
     */
    fun parseUserInput(input: String, unit: CurrencyUnit): Long? {
        var s = Digits.normalize(input)
            .replace("\u066C", "")
            .replace("\u060C", "")
            .replace(",", "")
            .replace("٬", "")
            .replace("،", "")
            .replace("\u200C", "")
            .replace(" ", "")
            .replace("ریال", "")
            .replace("ريال", "")
            .replace("تومان", "")
            .replace("تومن", "")
        s = s.replace("٫", ".")
        if (s.isEmpty()) return null
        if (s.startsWith("-")) s = s.substring(1)
        if (s.contains('.')) {
            val parts = s.split('.')
            if (parts.size != 2 || parts[1].isEmpty()) {
                // "1.720.000" style grouping
                if (parts.all { it.isNotEmpty() } && parts.size > 2) {
                    s = parts.joinToString("")
                } else {
                    return null
                }
            } else {
                val whole = parts[0].takeIf { it.isNotEmpty() } ?: "0"
                val frac = parts[1].take(2).padEnd(2, '0')
                val wholeLong = whole.toLongOrNull() ?: return null
                val fracLong = frac.toLongOrNull() ?: return null
                val base = runCatching { Math.addExact(Math.multiplyExact(wholeLong, 100L), fracLong) }
                    .getOrNull() ?: return null
                val rialValue = if (unit == CurrencyUnit.TOMAN) {
                    runCatching { Math.multiplyExact(base, RIALS_PER_TOMAN) }.getOrNull() ?: return null
                } else {
                    base
                }
                return rialValue / 100
            }
        }
        val value = s.toLongOrNull() ?: return null
        return if (unit == CurrencyUnit.TOMAN) {
            runCatching { Math.multiplyExact(value, RIALS_PER_TOMAN) }.getOrNull()
        } else {
            value
        }
    }
}
