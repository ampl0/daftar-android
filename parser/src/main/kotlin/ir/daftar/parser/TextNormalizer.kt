package ir.daftar.parser

import ir.daftar.core.model.Digits

/**
 * Turns messy real-world SMS text into a canonical form the regexes can rely on:
 * Arabic ي/ك to Persian ی/ک, every digit set to Latin, ZWNJ and control chars
 * removed, whitespace and dashes unified.
 *
 * The original text is always kept by the caller; normalization is only used for
 * parsing and for display of parsed fields.
 */
object TextNormalizer {

    private val charMap: Map<Char, Char> = buildMap {
        // Arabic letter variants -> Persian
        put('\u064A', 'ی') // ي
        put('\u0649', 'ی') // ى
        put('\u0626', 'ی') // ئ
        put('\u0643', 'ک') // ك
        put('\u06AA', 'ک')
        put('\u0629', 'ه') // ة
        put('\u06C0', 'ه')
        put('\u06C1', 'ه')
        put('\u0623', 'ا') // أ
        put('\u0625', 'ا') // إ
        // آ (U+0622) is a distinct Persian letter and must NOT collapse into ا:
        // "قبض آب" would otherwise become "قبض اب" and never match.
        put('\u0671', 'ا')
        put('\u0624', 'و') // ؤ
        put('\u0640', ' ')  // tatweel
        // punctuation / separators
        put('\u060C', ',')  // ،
        put('\u061B', ';')
        put('\u061F', '?')
        put('\u066B', '.')  // ٫
        put('\u066C', ',')  // ٬ thousands separator
        put('\u2013', '-')
        put('\u2014', '-')
        put('\u2010', '-')
        put('\u2011', '-')
        put('\u2212', '-')  // minus sign
        put('\u00A0', ' ')
        put('\u200F', ' ')
        put('\u200E', ' ')
        put('\u202A', ' ')
        put('\u202B', ' ')
        put('\u202C', ' ')
        put('\u202D', ' ')
        put('\u202E', ' ')
        put('\uFEFF', ' ')
    }

    private val controlChars = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")

    fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            // digits: Persian & Arabic -> Latin
            val digit = Digits.toLatin(ch)
            if (digit != ch) {
                sb.append(digit)
                continue
            }
            if (ch == '\u200C' || ch == '\u200D') continue // ZWNJ / ZWJ
            sb.append(charMap[ch] ?: ch)
        }
        var text = controlChars.replace(sb.toString(), " ")
        text = text.replace("\r\n", "\n").replace('\r', '\n')
        // unify spaces (but keep line breaks: some issuers put fields on new lines)
        text = text.replace(Regex("[ \\t]+"), " ")
        text = text.replace(Regex(" *\\n *"), "\n")
        // Keep URLs verbatim: they contain slashes that must not become separators.
        val urls = ArrayList<String>()
        text = Regex("(?i)(https?://[^\\s]+|www\\.[^\\s]+)").replace(text) { m ->
            urls += m.value
            "\uE002${urls.size - 1}\uE003"
        }

        // remove spaces around separators so "حساب : 93000" == "حساب:93000"
        text = text.replace(Regex("\\s*:\\s*"), ":")

        // Jalali dates (1405/08/25) must survive separator normalization, so their
        // slashes are parked on a private-use marker until the end.
        text = Regex("(1[34]\\d{2})\\s*/\\s*(\\d{1,2})\\s*/\\s*(\\d{1,2})").replace(text) { m ->
            "${m.groupValues[1]}\uE000${m.groupValues[2]}\uE000${m.groupValues[3]}"
        }
        text = text.replace(Regex("\\s*/\\s*"), " / ")
        text = text.replace("\uE000", "/")
        text = text.replace(Regex("\\s*-\\s*(\\d)"), "-$1")

        for ((index, url) in urls.withIndex()) {
            text = text.replace("\uE002${index}\uE003", url)
        }
        return text.trim()
    }

    /** Same as [normalize] but flattens newlines into spaces (for one-line regexes). */
    fun normalizeSingleLine(raw: String): String = normalize(raw).replace('\n', ' ').replace(Regex(" {2,}"), " ")

    fun hasArabicVariant(text: String): Boolean =
        text.any { it == '\u064A' || it == '\u0643' }

    /** Collapses a multi-part SMS that the OS delivered in pieces. */
    fun joinParts(parts: List<String>): String = parts
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(separator = " ")
        .replace(Regex(" {2,}"), " ")
}
