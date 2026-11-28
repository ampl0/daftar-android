package ir.daftar.ai

import ir.daftar.parser.ExternalLinks

/**
 * Before anything could ever leave the device, the text is stripped of anything
 * identifying: account digits, bill/payment identities, phone numbers, names and
 * links. Only the wording and the amounts survive.
 */
object CloudMasker {

    private val accountPattern = Regex("(حساب|کارت|شماره\\s*حساب)\\s*:?\\s*[0-9*\\-]{2,20}")
    private val identityPattern = Regex("(شناسه\\s*(قبض|پرداخت)|شماره\\s*(اشتراک|پرونده|پیگیری|قرارداد)|کد\\s*پیگیری)\\s*:?\\s*[0-9]{4,25}")
    private val phonePattern = Regex("(\\+?98|0)?9[0-9]{9}")
    private val landlinePattern = Regex("0[0-9]{2,3}[- ]?[0-9]{7,8}")
    private val namePattern = Regex("(نام\\s*مشترک|مشترک|به\\s*نام)\\s*:?\\s*[^\\n/]{2,30}")
    private val cardPattern = Regex("[0-9]{4}[- ]?[0-9]{4}[- ]?[0-9]{4}[- ]?[0-9]{4}")

    fun mask(normalized: String): String {
        var out = normalized
        out = ExternalLinks.strip(out)
        out = cardPattern.replace(out, "****")
        out = accountPattern.replace(out) { m ->
            val label = m.groupValues[1]
            "$label ****"
        }
        out = identityPattern.replace(out) { m -> "${m.groupValues[1]} ****" }
        out = namePattern.replace(out) { m -> "${m.groupValues[1]} ***" }
        out = phonePattern.replace(out, "***")
        out = landlinePattern.replace(out, "***")
        return out
    }

    /** True when the masker found something worth hiding. */
    fun hadSensitiveData(normalized: String): Boolean = mask(normalized) != normalized
}
