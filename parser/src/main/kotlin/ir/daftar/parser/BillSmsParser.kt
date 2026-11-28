package ir.daftar.parser

import ir.daftar.core.model.BillType
import ir.daftar.core.model.Extraction
import ir.daftar.core.model.Zones
import ir.daftar.core.model.ExtractionSource
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.ReviewFlags
import java.time.Instant
import java.time.ZoneId

/**
 * Parses issued utility bills (water / gas / electricity / telecom / municipality).
 *
 * Field wording differs by company and city, so each field is read by a set of
 * label variants. Electricity carries two amounts: the period amount and the
 * payable amount; the payable one is the debt base and the period amount is kept
 * separately.
 */
class BillSmsParser(private val zone: ZoneId = Zones.IRAN) {

    fun detectType(normalized: String): BillType? = when {
        normalized.contains("قبض آب") || normalized.contains("آب بها") || normalized.contains("آب‌بها") -> BillType.WATER
        normalized.contains("گاز") -> BillType.GAS
        normalized.contains("برق") -> BillType.ELECTRICITY
        normalized.contains("تلفن ثابت") || normalized.contains("قبض تلفن") -> BillType.TELECOM
        normalized.contains("عوارض") || normalized.contains("شهرداری") -> BillType.MUNICIPALITY
        else -> null
    }

    fun looksLikeIssuedBill(normalized: String): Boolean {
        val hasBillWord = normalized.contains("قبض") || normalized.contains("صورتحساب")
        val hasBillId = Regex("شناسه\\s*قبض").containsMatchIn(normalized)
        val hasPayable = normalized.contains("قابل پرداخت") || normalized.contains("مبلغ قبض") ||
            Regex("مهلت").containsMatchIn(normalized)
        return hasBillWord && (hasBillId || hasPayable)
    }

    fun parse(normalized: String, receivedAt: Instant): Extraction? {
        val type = detectType(normalized) ?: return null
        if (!looksLikeIssuedBill(normalized)) return null

        val payable = amountFor(
            normalized,
            "مبلغ قابل پرداخت", "قابل پرداخت", "مبلغ قبض", "مبلغ کل", "مبلغ بدهی", "مبلغ",
        )
        val periodAmount = amountFor(normalized, "مبلغ دوره", "مبلغ مصرف")
        val previousDebt = amountFor(normalized, "بدهی قبلی", "بدهی گذشته", "مانده بدهی")
        val dueDate = dateFor(normalized, "تا تاریخ", "مهلت پرداخت", "مهلت تا", "مهلت", "تاریخ سررسید")
        val billIdentity = Regex("شناسه\\s*قبض\\s*:?\\s*(\\d{6,25})").find(normalized)?.groupValues?.get(1)
        val paymentIdentity = Regex("شناسه\\s*پرداخت\\s*:?\\s*(\\d{6,25})").find(normalized)?.groupValues?.get(1)
        val subscriptionNo = Regex(
            "(?:شماره\\s*(?:اشتراک|پرونده|مشترک|قرارداد)|پرونده)\\s*:?\\s*(\\d{4,25})"
        ).find(normalized)?.groupValues?.get(1)
        val subscriberName = Regex("(?:مشترک|نام مشترک)\\s*:?\\s*([^\\n/]{3,40})")
            .find(normalized)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotEmpty() && !it.contains("...") && !it.startsWith(".") }

        val usageMatch = Regex(
            "(?:مصرف(?:\\s*دوره)?)\\s*:?\\s*([\\d.,]+)\\s*(kwh|کیلووات|کیلو وات|کیلووات ساعت|m3|متر\\s*مکعب|مترمکعب)?",
            RegexOption.IGNORE_CASE,
        ).find(normalized)
        val usage = usageMatch?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
        val usageUnit = usageMatch?.groupValues?.get(2)?.trim()?.ifEmpty { null }

        val periodMatch = Regex(
            "دوره(?:\\s*مصرف)?\\s*:?\\s*(14\\d{2}[/\\-]\\d{1,2}[/\\-]\\d{1,2})\\s*(?:تا|-)\\s*(14\\d{2}[/\\-]\\d{1,2}[/\\-]\\d{1,2})"
        ).find(normalized)
        val periodFrom = periodMatch?.groupValues?.get(1)?.let { JalaliDate.parse(it) }?.toLocalDate()
        val periodTo = periodMatch?.groupValues?.get(2)?.let { JalaliDate.parse(it) }?.toLocalDate()

        val amount = payable ?: if (type == BillType.ELECTRICITY) periodAmount else null
        val flags = mutableListOf<String>()
        if (amount == null) flags += ReviewFlags.AMOUNT_MISSING
        if (payable != null && periodAmount != null && payable != periodAmount) {
            // expected for electricity; not an issue, both are kept
        }

        var confidence = 0.55
        if (amount != null) confidence += 0.2
        if (billIdentity != null) confidence += 0.12
        if (dueDate != null) confidence += 0.08
        if (type != BillType.OTHER) confidence += 0.05
        confidence = confidence.coerceIn(0.05, 0.97)

        val issuer = Regex("(?:از\\s*سوی|شرکت)\\s*([^\\n/]{3,30})").find(normalized)?.groupValues?.get(1)?.trim()

        return Extraction(
            messageType = MessageType.BILL_ISSUED,
            confidence = confidence,
            source = ExtractionSource.RULE_TEMPLATE,
            amountRial = amount,
            occurredAt = receivedAt,
            billIdentity = billIdentity,
            paymentIdentity = paymentIdentity,
            dueDate = dueDate?.toLocalDate(),
            billType = type,
            subscriberName = subscriberName,
            subscriptionNo = subscriptionNo,
            usageAmount = usage,
            usageUnit = usageUnit,
            periodAmountRial = periodAmount,
            previousDebtRial = previousDebt ?: 0,
            periodFrom = periodFrom,
            periodTo = periodTo,
            issuerLabel = issuer,
            needsReview = flags.isNotEmpty() || confidence < 0.8,
            reviewReasons = flags,
            hasExternalLink = ExternalLinks.has(normalized),
        )
    }

    private fun amountFor(normalized: String, vararg labels: String): Long? {
        for (label in labels) {
            val regex = Regex(
                Regex.escape(label) + "\\s*:?\\s*([0-9][0-9,\\u066C.]*)\\s*(ریال|تومان|تومن)?"
            )
            val m = regex.find(normalized) ?: continue
            val value = Amounts.parse(m.groupValues[1]) ?: continue
            val unit = m.groupValues[2].ifBlank { null }
            return Amounts.toRial(value, unit)
        }
        return null
    }

    private fun dateFor(normalized: String, vararg labels: String): JalaliDate? {
        for (label in labels) {
            val regex = Regex(
                Regex.escape(label) + "\\s*:?\\s*(14\\d{2}[/\\-]\\d{1,2}[/\\-]\\d{1,2})"
            )
            val m = regex.find(normalized) ?: continue
            JalaliDate.parse(m.groupValues[1])?.let { return it }
        }
        return null
    }
}
