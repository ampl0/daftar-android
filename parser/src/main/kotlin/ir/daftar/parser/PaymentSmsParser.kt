package ir.daftar.parser

import ir.daftar.core.model.BillType
import ir.daftar.core.model.CreditType
import ir.daftar.core.model.Extraction
import ir.daftar.core.model.Zones
import ir.daftar.core.model.ExtractionSource
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.ReviewFlags
import ir.daftar.core.model.TxDirection
import java.time.Instant
import java.time.ZoneId

/**
 * Bill payment confirmations, mobile-operator payments, package expiry notices
 * and credit grants.
 */
class PaymentSmsParser(private val zone: ZoneId = Zones.IRAN) {

    private val operators = listOf("همراه اول", "ایرانسل", "رایتل", "شاتل", "اسیاتک", "mci", "irancell", "rightel", "mtn")

    fun operatorLabel(normalized: String, address: String = ""): String? {
        val haystack = "$address $normalized".lowercase()
        return operators.firstOrNull { haystack.contains(it.lowercase()) }
            ?.let { canonicalOperator(it) }
    }

    private fun canonicalOperator(raw: String): String = when (raw.lowercase()) {
        "mci" -> "همراه اول"
        "irancell" -> "ایرانسل"
        "rightel", "mtn" -> "رایتل"
        else -> raw
    }

    fun looksLikeBillPayment(normalized: String): Boolean {
        val paidWord = normalized.contains("پرداخت") || normalized.contains("واریز")
        val success = normalized.contains("موفق") || normalized.contains("انجام شد") || normalized.contains("دریافت شد")
        val identity = Regex("به شناسه|شناسه قبض|شناسه پرداخت").containsMatchIn(normalized)
        return paidWord && success && identity
    }

    fun parseBillPayment(normalized: String, receivedAt: Instant, address: String = ""): Extraction? {
        if (!looksLikeBillPayment(normalized)) return null
        val identity = Regex("به شناسه\\s*:?\\s*(\\d{6,25})").find(normalized)?.groupValues?.get(1)
            ?: Regex("شناسه\\s*(?:قبض|پرداخت)\\s*:?\\s*(\\d{6,25})").find(normalized)?.groupValues?.get(1)
        val amountMatch = Regex("مبلغ\\s*:?\\s*([0-9][0-9,\\u066C.]*)\\s*(ریال|تومان|تومن)?").find(normalized)
        val amount = amountMatch?.let {
            Amounts.parse(it.groupValues[1])?.let { value ->
                Amounts.toRial(value, it.groupValues[2].ifBlank { null })
            }
        }
        if (amount == null && identity == null) return null

        val billType = when {
            normalized.contains("آب") -> BillType.WATER
            normalized.contains("گاز") -> BillType.GAS
            normalized.contains("برق") -> BillType.ELECTRICITY
            normalized.contains("تلفن") || normalized.contains("همراه") -> BillType.TELECOM
            else -> BillType.OTHER
        }
        val confidence = when {
            identity != null && amount != null -> 0.95
            amount != null -> 0.78
            else -> 0.55
        }
        return Extraction(
            messageType = MessageType.BILL_PAID,
            confidence = confidence,
            source = ExtractionSource.RULE_TEMPLATE,
            amountRial = amount,
            direction = TxDirection.EXPENSE,
            occurredAt = receivedAt,
            billIdentity = identity,
            paymentIdentity = identity,
            billType = billType,
            issuerLabel = Regex("از\\s*(?:سوی\\s*)?(شرکت\\s*[^\\n/]{2,30})").find(normalized)?.groupValues?.get(1)?.trim(),
            needsReview = identity == null || amount == null,
            reviewReasons = buildList {
                if (identity == null) add("bill_identity_missing")
                if (amount == null) add(ReviewFlags.AMOUNT_MISSING)
            },
            operatorLabel = operatorLabel(normalized, address),
        )
    }

    /** "پرداخت شما به مبلغ 1287000 ریال دریافت شد" — no bill identity. */
    fun parseTelecomPayment(normalized: String, receivedAt: Instant, address: String = ""): Extraction? {
        val marker = normalized.contains("پرداخت شما به مبلغ") ||
            (normalized.contains("پرداخت") && normalized.contains("دریافت شد") && normalized.contains("مبلغ"))
        if (!marker) return null
        val amountMatch = Regex("مبلغ\\s*:?\\s*([0-9][0-9,\\u066C.]*)\\s*(ریال|تومان|تومن)?").find(normalized)
        val amount = amountMatch?.let {
            Amounts.parse(it.groupValues[1])?.let { v -> Amounts.toRial(v, it.groupValues[2].ifBlank { null }) }
        } ?: return null
        val operator = operatorLabel(normalized, address)
        return Extraction(
            messageType = MessageType.TELECOM_PAYMENT,
            confidence = if (operator != null) 0.85 else 0.7,
            source = ExtractionSource.RULE_TEMPLATE,
            amountRial = amount,
            direction = TxDirection.EXPENSE,
            occurredAt = receivedAt,
            billType = BillType.TELECOM,
            operatorLabel = operator,
            needsReview = false,
            reviewReasons = if (operator == null) listOf("operator_unknown") else emptyList(),
        )
    }

    fun looksLikePackage(normalized: String): Boolean =
        (normalized.contains("مهلت استفاده") ||
            (normalized.contains("بسته") && (normalized.contains("تا ") || normalized.contains("انقضا")))) &&
            Regex("گیگابایت|مگابایت|گیگ|مگ|روز").containsMatchIn(normalized)

    fun parsePackageExpiry(normalized: String, receivedAt: Instant, address: String = ""): Extraction? {
        if (!looksLikePackage(normalized)) return null
        val expiryText = Regex(
            "(?:مهلت استفاده|معتبر|انقضا)[^\\n]*?تا\\s*(14\\d{2}[/\\-]\\d{1,2}[/\\-]\\d{1,2}(?:\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)?)"
        ).find(normalized)?.groupValues?.get(1)
            ?: Regex("(14\\d{2}[/\\-]\\d{1,2}[/\\-]\\d{1,2}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)").find(normalized)?.groupValues?.get(1)
        val expiry = expiryText?.let { JalaliDate.parseDateTime(it, zone) }
        val expiresAt = expiry?.let { (date, time) -> JalaliDate.fromDateTime(date, time, zone) }
            ?: return null

        val volume = Regex("(\\d+(?:[.,]\\d+)?)\\s*(گیگابایت|گیگ|مگابایت|مگ|ترابایت)").find(normalized)?.value
        val bonus = Regex("هدیه\\s*:?\\s*([^\\n/]{2,25})").find(normalized)?.groupValues?.get(1)?.trim()
        val head = normalized.substringAfter("مهلت استفاده از", "")
            .substringBefore(" تا ")
            .substringBefore("...")
            .trim()
        val name = head
            .replace(volume ?: "", "")
            .trim()
            .trim('-', '.', '…', ' ', ',')
            .ifBlank { "بسته اینترنت" }

        return Extraction(
            messageType = MessageType.PACKAGE_EXPIRY,
            confidence = if (volume != null) 0.9 else 0.75,
            source = ExtractionSource.RULE_TEMPLATE,
            occurredAt = receivedAt,
            expiresAt = expiresAt,
            packageName = name.take(40),
            volumeLabel = volume,
            creditType = null,
            operatorLabel = operatorLabel(normalized, address),
            needsReview = false,
        )
    }

    fun looksLikeCredit(normalized: String): Boolean {
        val creditWord = normalized.contains("کالابرگ") || normalized.contains("یارانه") ||
            normalized.contains("شارژ هدیه") || normalized.contains("اعتبار هدیه")
        return creditWord && (normalized.contains("مبلغ") || Regex("[0-9,]{4,}").containsMatchIn(normalized))
    }

    fun parseCredit(normalized: String, receivedAt: Instant, address: String = ""): Extraction? {
        if (!looksLikeCredit(normalized)) return null
        val type = when {
            normalized.contains("کالابرگ") -> CreditType.KALABARG
            normalized.contains("یارانه") -> CreditType.SUBSIDY
            normalized.contains("شارژ هدیه") -> CreditType.BONUS_CHARGE
            else -> CreditType.OTHER
        }
        val amountMatch = Regex("(?:مبلغ|به مبلغ|اعتبار)\\s*:?\\s*([0-9][0-9,\\u066C.]*)\\s*(ریال|تومان|تومن)?").find(normalized)
        val amount = amountMatch?.let {
            Amounts.parse(it.groupValues[1])?.let { v -> Amounts.toRial(v, it.groupValues[2].ifBlank { null }) }
        }
        val expiryText = Regex("(?:تا تاریخ|تا|انقضا)\\s*:?\\s*(14\\d{2}[/\\-]\\d{1,2}[/\\-]\\d{1,2})").find(normalized)?.groupValues?.get(1)
        val expiryDate = expiryText?.let { JalaliDate.parse(it) }
        val expiresAt = expiryDate?.let { JalaliDate.fromDateTime(it, java.time.LocalTime.MAX, zone) }
        if (amount == null && expiresAt == null) return null
        return Extraction(
            messageType = MessageType.CREDIT_GRANT,
            confidence = if (amount != null && expiresAt != null) 0.85 else 0.65,
            source = ExtractionSource.RULE_TEMPLATE,
            amountRial = amount,
            occurredAt = receivedAt,
            creditType = type,
            creditExpiresAt = expiresAt,
            issuerLabel = Regex("(کالابرگ|یارانه|شارژ هدیه)").find(normalized)?.value,
            needsReview = amount == null,
            reviewReasons = if (amount == null) listOf(ReviewFlags.AMOUNT_MISSING) else emptyList(),
            operatorLabel = operatorLabel(normalized, address),
        )
    }
}
