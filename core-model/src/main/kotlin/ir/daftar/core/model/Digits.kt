package ir.daftar.core.model

/** Digit / character normalization shared by the parser and the UI. */
object Digits {

    private const val PERSIAN_ZERO = '\u06F0'   // ۰
    private const val PERSIAN_NINE = '\u06F9'    // ۹
    private const val ARABIC_ZERO = '\u0660'     // ٠
    private const val ARABIC_NINE = '\u0669'     // ٩

    fun toLatin(ch: Char): Char = when (ch) {
        in PERSIAN_ZERO..PERSIAN_NINE -> ('0' + (ch - PERSIAN_ZERO))
        in ARABIC_ZERO..ARABIC_NINE -> ('0' + (ch - ARABIC_ZERO))
        else -> ch
    }

    fun toPersian(ch: Char): Char = when (ch) {
        in '0'..'9' -> ('۰' + (ch - '0'))
        else -> ch
    }

    /** Converts every Persian/Arabic digit to its Latin equivalent. */
    fun normalize(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) sb.append(toLatin(ch))
        return sb.toString()
    }

    /** Converts Latin digits to Persian digits, leaving other characters alone. */
    fun toPersian(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) sb.append(toPersian(ch))
        return sb.toString()
    }

    /** Persian text plus Persian digits. */
    fun localize(text: String): String = toPersian(text)
}
