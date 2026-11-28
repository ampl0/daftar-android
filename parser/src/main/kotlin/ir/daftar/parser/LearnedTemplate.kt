package ir.daftar.parser

import ir.daftar.core.model.BillType
import ir.daftar.core.model.Extraction
import ir.daftar.core.model.ExtractionSource
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.ReviewFlags
import ir.daftar.core.model.TemplateOrigin
import ir.daftar.core.model.TemplateRule
import ir.daftar.core.model.TxDirection
import java.time.Instant
import java.time.ZoneId

/**
 * Builds a template from a message the user corrected ("یاد بگیر"): the user
 * highlights the amount, the bill id and so on, and this turns those highlights
 * into named-group regexes anchored on the label that precedes each value.
 */
object TemplateLearner {

    private val FIELD_GROUPS = mapOf(
        "amount" to "amount",
        "balance" to "balance",
        "account" to "account",
        "due" to "due",
        "bill_id" to "billid",
        "billid" to "billid",
        "payment_id" to "payid",
        "payid" to "payid",
        "kind" to "kind",
        "merchant" to "merchant",
        "expires" to "expires",
    )

    fun buildRule(
        name: String,
        issuerLabel: String?,
        messageType: MessageType,
        sampleText: String,
        highlights: Map<String, String>,
        now: Instant = Instant.now(),
    ): TemplateRule? {
        val normalized = TextNormalizer.normalizeSingleLine(sampleText)
        val parts = mutableListOf<String>()

        for ((rawField, value) in highlights) {
            val field = FIELD_GROUPS[rawField] ?: continue
            val trimmed = value.trim()
            if (trimmed.isEmpty()) continue
            val index = normalized.indexOf(trimmed)
            if (index < 0) continue
            val label = labelBefore(normalized, index)
            val group = when (field) {
                "amount", "balance" -> "(?<$field>[0-9][0-9,\\u066C.]*)"
                "account" -> "(?<$field>[0-9]{2,8})"
                "due" -> "(?<$field>1[34][0-9]{2}[/\\-][0-9]{1,2}[/\\-][0-9]{1,2})"
                "billid", "payid" -> "(?<$field>[0-9]{4,25})"
                "expires" -> "(?<$field>1[34][0-9]{2}[/\\-][0-9]{1,2}[/\\-][0-9]{1,2}(?:\\s+[0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?)?)"
                "kind" -> "(?<$field>[^/\\n]{2,30}?)"
                "merchant" -> "(?<$field>[^/\\n]{2,40}?)"
                else -> "(?<$field>[^/\\n]+?)"
            }
            val prefix = if (label.isNotBlank()) Regex.escape(label) + "\\s*:?\\s*" else ""
            parts += prefix + group
        }

        if (parts.isEmpty()) return null

        val pattern = parts.joinToString(".{0,40}?")
        return TemplateRule(
            id = "tpl-user-${now.toEpochMilli()}",
            name = name.ifBlank { "قالب یادگرفته" },
            issuerLabel = issuerLabel,
            messageType = messageType,
            priority = 5,
            enabled = true,
            origin = TemplateOrigin.USER_LEARNED,
            bodyPattern = pattern,
            sampleText = normalized.take(300),
            createdAt = now,
            updatedAt = now,
        )
    }

    /** The trailing label word(s) before a value: "مبلغ" in "مبلغ 1,538,460". */
    internal fun labelBefore(text: String, valueIndex: Int, maxChars: Int = 24): String {
        val start = (valueIndex - maxChars).coerceAtLeast(0)
        val prefix = text.substring(start, valueIndex).trimEnd(':', ' ', '-', '/', '،', ',')
        val words = prefix.split(' ', '\n', '/').filter { it.isNotBlank() }
        if (words.isEmpty()) return ""
        val last = words.last()
        val cleaned = last.filter { it.isLetter() || it == '\u200C' }
        return cleaned.takeLast(16)
    }
}

/**
 * Applies a user-learned template. Named groups are the schema; anything missing
 * simply stays null, and no value is ever invented.
 */
object LearnedTemplateExtractor {

    fun apply(
        rule: TemplateRule,
        normalized: String,
        receivedAt: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Extraction? {
        if (!rule.enabled) return null
        val regex = runCatching { Regex(rule.bodyPattern, RegexOption.IGNORE_CASE) }.getOrNull() ?: return null
        val match = regex.find(normalized) ?: return null

        fun group(name: String): String? =
            runCatching { match.groups[name]?.value?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()

        val amount = group("amount")?.let { raw ->
            val negativeTail = normalized.contains(raw + "-")
            Amounts.parse(raw)?.let { value ->
                val withSign = if (negativeTail) -value else value
                Math.abs(withSign)
            }
        }
        val kind = group("kind")
        val direction = when {
            normalized.contains((group("amount") ?: "") + "+") -> TxDirection.INCOME
            normalized.contains((group("amount") ?: "") + "-") -> TxDirection.EXPENSE
            else -> TxKinds.directionOf(kind) ?: TxDirection.EXPENSE
        }
        val billIdentity = group("billid") ?: group("payid")
        val due = group("due")?.let { JalaliDate.parse(it) }?.toLocalDate()
        val expires = group("expires")?.let { text ->
            JalaliDate.parseDateTime(text, zone)?.let { (date, time) ->
                JalaliDate.fromDateTime(date, time, zone)
            }
        }
        val occurred = SmsDateInference.parse(normalized, receivedAt, zone)?.instant
            ?: SmsDateInference.parseFull(normalized, zone)?.instant
            ?: receivedAt

        val messageType = rule.messageType
        if (messageType == MessageType.BANK_TX && amount == null) return null
        if (messageType == MessageType.BILL_ISSUED && amount == null && billIdentity == null) return null

        return Extraction(
            messageType = messageType,
            confidence = 0.82,
            source = ExtractionSource.LEARNED_TEMPLATE,
            amountRial = amount,
            direction = if (messageType == MessageType.BANK_TX) direction else null,
            accountHint = group("account"),
            balanceAfterRial = group("balance")?.let { Amounts.parseSigned(it) },
            occurredAt = occurred,
            billIdentity = billIdentity,
            paymentIdentity = group("payid"),
            dueDate = due,
            expiresAt = expires,
            merchant = group("merchant"),
            issuerLabel = rule.issuerLabel,
            txKind = kind?.let { TxKinds.canonical(it) ?: it },
            billType = when {
                messageType != MessageType.BILL_ISSUED -> null
                normalized.contains("آب") -> BillType.WATER
                normalized.contains("گاز") -> BillType.GAS
                normalized.contains("برق") -> BillType.ELECTRICITY
                else -> BillType.OTHER
            },
            templateId = rule.id,
            needsReview = amount == null && messageType != MessageType.PACKAGE_EXPIRY,
            reviewReasons = if (amount == null && messageType != MessageType.PACKAGE_EXPIRY) {
                listOf(ReviewFlags.AMOUNT_MISSING)
            } else {
                emptyList()
            },
        )
    }
}
