package ir.daftar.parser

import ir.daftar.core.model.MessageType

/** Detects one-time passwords and redacts secret codes before anything is stored. */
object OtpDetector {

    private val otpMarkers = listOf(
        "رمز یک بار مصرف", "رمز یکبار مصرف", "رمز یک‌بار مصرف", "رمز پویا", "رمز دوم",
        "رمز تایید", "رمز تاًیید", "کد تایید", "کد تاًیید", "کد فعالسازی", "کد فعال سازی",
        "کد ورود", "رمز ورود", "کد یکبار مصرف", "otp", "رمز اینترنتی", "رمز همراه",
        "کد امنیتی", "رمز موقت", "cvv2", "رمز ششم", "رمز پنجم",
    )

    private val secretCode = Regex(
        "(?i)(?:رمز|کد|code)\\s*[:\\-]?\\s*(?:پویا\\s*[:\\-]?\\s*)?(\\d{4,10})"
    )

    fun isOtp(normalized: String): Boolean {
        val lower = normalized.lowercase()
        if (otpMarkers.any { lower.contains(it) }) return true
        // A message that carries a balance/account structure is a transaction even when
        // it also prints a password field; it must be masked, not discarded as OTP.
        val looksLikeTransaction = normalized.contains("مانده") ||
            normalized.contains("حساب:") || normalized.contains("موجودی")
        if (looksLikeTransaction) return false
        // "رمز: 123456" on its own, with nothing else around it, is an OTP.
        return Regex("(?i)(?:رمز|کد)\\s*[:\\-]\\s*\\d{4,10}\\s*$").containsMatchIn(normalized)
    }

    /**
     * Replaces secret codes with bullets, keeping the rest of the message readable.
     * Applied to *every* stored message, not just OTP ones.
     */
    fun redact(normalized: String): String {
        var out = normalized
        out = secretCode.replace(out) { match ->
            val digits = match.groupValues[1]
            match.value.replace(digits, "•".repeat(digits.length.coerceAtMost(8)))
        }
        // Card CVV2 / second password attached to amounts
        out = Regex("(?i)(cvv2|رمز دوم)\\s*[:\\-]?\\s*\\d{3,6}").replace(out) { m ->
            m.value.dropLastWhile { it.isDigit() } + "••••"
        }
        return out
    }

    /** What we persist for an OTP message: no code, no context. */
    fun placeholder(): String = "[رمز یک‌بارمصرف حذف شد]"

    fun classify(normalized: String): MessageType? = if (isOtp(normalized)) MessageType.OTP else null
}

/** Finds URLs in messages so the UI can show an "external link" warning. */
object ExternalLinks {

    private val urlRegex = Regex(
        "(?i)\\b(https?://\\S+|www\\.\\S+|[a-z0-9][a-z0-9\\-]*\\.(?:ir|com|net|org|io|me|info|co)\\b(?:/\\S*)?)"
    )

    fun find(normalized: String): List<String> =
        urlRegex.findAll(normalized).map { it.value.trimEnd('.', ',', ')', ']') }.distinct().toList()

    fun has(normalized: String): Boolean = find(normalized).isNotEmpty()

    /** Removes URLs, for LLM requests that must not carry tracking links. */
    fun strip(normalized: String): String = urlRegex.replace(normalized, " ")
}
