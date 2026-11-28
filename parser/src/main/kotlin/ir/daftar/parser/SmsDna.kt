package ir.daftar.parser

/**
 * Structural "DNA" of an SMS: a coarse fingerprint that ignores the *meaning* of
 * the text and keeps only the shape of its characters. Banks reuse one wording
 * per transaction family, so two messages of the same family have the same DNA
 * regardless of the amount, date or account.
 *
 * Symbols:
 *   آ  a Persian letter        مبلغ      -> آآآ
 *   D  a digit                 2,500,000 -> DDDDDDD (separators are P)
 *   E  a Latin letter          Snapp     -> EEEEE
 *   P  anything else (space, punctuation, Latin/first-symbol run boundary)
 *
 * This is intentionally tiny and lossless-enough for clustering; it is the basis
 * for [DnaClusterer], which learns a template for a message family it has never
 * seen before — without any labelled data.
 */
object SmsDna {

    /**
     * Collapses long runs so that "1720000" and "250000" (different lengths) still
     * share a fingerprint: every run of digits becomes a single `D`, every run of
     * the same letter kind a single symbol. The `P` symbols between runs stay, so
     * the field skeleton is preserved.
     */
    fun extract(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        var last: Char? = null
        while (i < text.length) {
            val ch = text[i]
            var sym: Char
            if (ch.isDigit()) {
                // Consume the whole number token, including grouped separators, so
                // "1,720,000" and "999" both become a single D. This is what makes the
                // fingerprint independent of the amount's magnitude.
                sym = 'D'
                i++
                while (i < text.length) {
                    val c = text[i]
                    if (c.isDigit()) { i++; continue }
                    val nextIsDigit = i + 1 < text.length && text[i + 1].isDigit()
                    if ((c == ',' || c == '.' || c == '\u066C' || c == '\u066B') && nextIsDigit) { i++; continue }
                    break
                }
            } else {
                sym = when {
                    ch in 'آ'..'ی' || ch in 'ء'..'غ' || ch in '\u200C'..'\u200F' -> 'آ'
                    ch in 'a'..'z' || ch in 'A'..'Z' -> 'E'
                    else -> 'P'
                }
                i++
            }
            if (sym == last) continue // collapse runs
            out.append(sym)
            last = sym
        }
        return out.toString().trim('P')
    }

    /**
     * Similarity of two fingerprints in 0..1, from the longest common subsequence
     * normalised by the longer length. LCS (not edit distance) tolerates extra or
     * missing words between two versions of the same wording, which is exactly the
     * variation banks introduce between message variants.
     */
    fun similarity(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val m = a.length
        val n = b.length
        // rolling LCS (two rows) — O(n) memory, matters when many samples are compared.
        var prev = IntArray(n + 1)
        var cur = IntArray(n + 1)
        for (i in 1..m) {
            for (j in 1..n) {
                cur[j] = if (a[i - 1] == b[j - 1]) prev[j - 1] + 1 else maxOf(prev[j], cur[j - 1])
            }
            val swap = prev; prev = cur; cur = swap
            java.util.Arrays.fill(cur, 0)
        }
        return prev[n].toDouble() / maxOf(m, n).toDouble()
    }
}
