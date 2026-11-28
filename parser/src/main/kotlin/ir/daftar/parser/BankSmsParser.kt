package ir.daftar.parser

import ir.daftar.core.model.Extraction
import ir.daftar.core.model.Zones
import ir.daftar.core.model.ExtractionSource
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.ReviewFlags
import ir.daftar.core.model.TxDirection
import java.time.Instant
import java.time.ZoneId

/**
 * Parses bank transaction SMS.
 *
 * Iranian bank messages are slash or newline separated `key:value` segments, e.g.
 * `[بانک] بانک ملی / خریداینترنتی:1,720,000- / حساب:93000 / مانده:116,145 / 0903-13:03`.
 * Segment order, spacing and dash placement vary between banks, so the parser
 * reads the structure rather than one fixed pattern.
 */
class BankSmsParser(private val zone: ZoneId = Zones.IRAN) {

    private val dateSegment = Regex("^\\d{2}\\d{2}\\s*[-/]\\s*\\d{1,2}:\\d{2}(:\\d{2})?$")
    /** "مبلغ 1,538,460" — a labelled amount without a colon. */
    private val looseField = Regex("^([^\\d:]{2,14}?)\\s*:?\\s+([0-9][0-9,\\u066C.]*)\\s*([-+]?)$")
    private val accountKeys = setOf("حساب", "شمارهحساب", "کارت", "شمارهکارت", "حسابمبدا", "کارتمبدا")
    private val balanceKeys = setOf("مانده", "موجودی", "ماندهحساب")
    private val ignoreKeys = setOf(
        "رمز", "رمزپویا", "رمزثابت", "cvv2", "تاریخ", "ساعت", "پیگیری", "کدپیگیری",
        "شمارهپیگیری", "شناسهپرداخت", "شناسهقبض", "مرجع", "شمارهمرجع", "ipg",
    )

    fun parse(normalized: String, receivedAt: Instant): Extraction? {
        val segments = splitSegments(normalized)
        if (segments.isEmpty()) return null

        var bankName: String? = null
        var description: String? = null
        var kind: String? = null
        var amountRaw: String? = null
        var account: String? = null
        var balance: Long? = null
        var explicitFee: Long? = null
        val extras = linkedMapOf<String, String>()
        var tag: String? = null

        for ((index, rawSegment) in segments.withIndex()) {
            var segment = rawSegment
            val tagMatch = Regex("^\\[([^\\]]+)]\\s*(.*)$").find(segment)
            if (tagMatch != null) {
                tag = tagMatch.groupValues[1].trim()
                segment = tagMatch.groupValues[2].trim()
                if (segment.isEmpty()) continue
            }
            if (dateSegment.matches(segment)) continue

            val colon = segment.indexOf(':')
            if (colon > 0) {
                val key = segment.substring(0, colon).trim()
                val value = segment.substring(colon + 1).trim()
                val compactKey = key.replace(" ", "").replace("\u200C", "")
                when {
                    compactKey in accountKeys -> account = digitsOf(value)
                    compactKey in balanceKeys -> balance = Amounts.parseSigned(value)
                    // Only a standalone "کارمزد" field is a fee component; "انتقال+کارمزد" is
                    // the transaction amount and must not be treated as a fee.
                    (compactKey == "کارمزد" || compactKey == "کارمزدانتقال") ->
                        explicitFee = Amounts.parse(cleanNumber(value))
                    compactKey in ignoreKeys -> extras[key] = value
                    amountRaw == null && Amounts.parse(cleanNumber(value)) != null -> {
                        amountRaw = value
                        if (kind == null || !TxKinds.isKnown(kind)) kind = key
                    }
                    else -> extras[key] = value
                }
            } else {
                val loose = looseField.find(segment)
                val parsedAmount = Amounts.parse(segment)
                when {
                    loose != null -> {
                        val key = loose.groupValues[1].trim()
                        val value = loose.groupValues[2].trim()
                        if (amountRaw == null) {
                            amountRaw = value + loose.groupValues[3]
                            if (kind == null || !TxKinds.isKnown(kind)) kind = key
                        } else {
                            extras[key] = value
                        }
                    }
                    parsedAmount != null && amountRaw == null -> amountRaw = segment
                    bankName == null && index == 0 -> bankName = segment
                    TxKinds.isKnown(segment) && kind == null -> kind = segment
                    description == null -> description = segment
                    else -> extras["segment_${extras.size}"] = segment
                }
            }
        }

        val amountText = amountRaw ?: return null
        var sign: Char? = null
        var numberPart = amountText.trim()
        if (numberPart.endsWith("-")) {
            sign = '-'
            numberPart = numberPart.dropLast(1).trim()
        } else if (numberPart.endsWith("+")) {
            sign = '+'
            numberPart = numberPart.dropLast(1).trim()
        }
        val amount = Amounts.parse(cleanNumber(numberPart)) ?: return null
        if (amount <= 0) return null

        val direction = when (sign) {
            '-' -> TxDirection.EXPENSE
            '+' -> TxDirection.INCOME
            else -> TxKinds.directionOf(kind) ?: TxDirection.EXPENSE
        }

        val txKind = TxKinds.canonical(kind) ?: kind
        val flags = mutableListOf<String>()
        val truncated = normalized.contains("...") || normalized.contains("…")

        val feeMentioned = compact(kind).contains("کارمزد")
        val fee = when {
            explicitFee != null -> explicitFee
            feeMentioned -> null
            else -> 0L
        }
        if (feeMentioned && explicitFee == null) flags += ReviewFlags.FEE_UNKNOWN

        if (compact(kind).contains("بسته") || normalized.contains("بسته") && compact(kind) == "خرید") {
            flags += ReviewFlags.POSSIBLE_PACKAGE_PURCHASE
        }
        if (truncated) flags += ReviewFlags.LOW_CONFIDENCE

        val occurredAt = SmsDateInference.parse(normalized, receivedAt, zone)?.instant ?: receivedAt

        var confidence = 0.45
        if (amount > 0) confidence += 0.25
        if (account != null) confidence += 0.12
        if (balance != null) confidence += 0.10
        if (SmsDateInference.parse(normalized, receivedAt, zone) != null) confidence += 0.08
        if (TxKinds.isKnown(kind)) confidence += 0.08
        if (truncated) confidence -= 0.25
        if (flags.contains(ReviewFlags.FEE_UNKNOWN)) confidence -= 0.15
        confidence = confidence.coerceIn(0.05, 0.98)

        val needsReview = flags.isNotEmpty() || confidence < 0.75

        val billIdentity = Regex("شناسه\\s*قبض\\s*:?\\s*(\\d{6,20})").find(normalized)?.groupValues?.get(1)
        val paymentIdentity = Regex("شناسه\\s*پرداخت\\s*:?\\s*(\\d{6,20})").find(normalized)?.groupValues?.get(1)

        val merchantCandidate = description
            ?.takeIf { it.isNotBlank() && !it.contains("...") && it.length in 3..40 }

        return Extraction(
            messageType = MessageType.BANK_TX,
            confidence = confidence,
            source = ExtractionSource.RULE_TEMPLATE,
            amountRial = amount,
            direction = direction,
            feeRial = fee,
            accountHint = account,
            balanceAfterRial = balance,
            occurredAt = occurredAt,
            billIdentity = billIdentity,
            paymentIdentity = paymentIdentity,
            merchant = merchantCandidate,
            issuerLabel = bankName ?: tag,
            bankName = bankName,
            txKind = txKind,
            needsReview = needsReview,
            reviewReasons = flags.distinct(),
            hasExternalLink = ExternalLinks.has(normalized),
            extraFields = extras.filterKeys { it != "segment" },
        )
    }

    private fun splitSegments(normalized: String): List<String> =
        normalized.replace(" / ", "\n")
            .split('\n')
            .map { it.trim().trim('-').trim() }
            .filter { it.isNotEmpty() }

    private fun cleanNumber(value: String): String =
        value.trim().removeSuffix("-").removeSuffix("+").trim()

    private fun digitsOf(value: String): String? {
        val runs = Regex("\\d{2,12}").findAll(value).map { it.value }.toList()
        return runs.lastOrNull()?.takeLast(6)
    }

    private fun compact(value: String?): String =
        (value ?: "").replace(" ", "").replace("\u200C", "")
}
