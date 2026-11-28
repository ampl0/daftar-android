package ir.daftar.parser

import ir.daftar.core.model.Extraction
import ir.daftar.core.model.Zones
import ir.daftar.core.model.ExtractionSource
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.ReviewFlags
import ir.daftar.core.model.TxDirection
import java.time.Instant
import java.time.ZoneId
import java.util.TreeSet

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
                    bankName == null && index == 0 -> bankName = firstBankToken(segment)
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

    private fun splitSegments(normalized: String): List<String> {
        // Real bank SMS arrive with three different layouts:
        //   1) "/" separated:   "بانک / خرید:1,720,000- / حساب:93000 / مانده:116,145"
        //   2) newline separated: each field on its own line (this is the most common
        //      shape in Iranian bank SMS, e.g. Bank Melli)
        //   3) space separated: the pipeline calls this parser with a *single-line*
        //      normalization, where those newlines have already become spaces.
        // We must handle all three. Split on NEWLINES and " / " first, then split any
        // resulting oversized segment on field boundaries (a known key or the MMDD date).
        val byLine = normalized
            .replace(" / ", "\n")
            .split('\n')
            .map { it.trim().trim('-').trim() }
            .filter { it.isNotEmpty() }

        val out = ArrayList<String>()
        for (line in byLine) {
            val at = boundaryIndices(line)
            if (at.isEmpty()) {
                out += line
                continue
            }
            var start = 0
            for (idx in at) {
                if (idx > start) {
                    val piece = line.substring(start, idx).trim().trim('-').trim()
                    if (piece.isNotEmpty()) out += piece
                }
                start = idx
            }
            val tail = line.substring(start).trim().trim('-').trim()
            if (tail.isNotEmpty()) out += tail
        }
        return out
    }

    /**
     * Indices where a new field begins inside a space-joined bank line, i.e. at the
     * first character of a known key token ("حساب", "مانده", "خریداینترنتی",
     * "پایانه فروش") or of the trailing "MMDD HH:mm" stamp. Used only when the line
     * has no line breaks (the single-line normalization).
     */
    private fun boundaryIndices(line: String): List<Int> {
        val indices = TreeSet<Int>()
        // The date stamp: "0903-13:03" or "0903 13:03".
        Regex("(?<![\\d/])(\\d{2})(\\d{2})\\s*[-/]\\s*(\\d{1,2}):(\\d{2})").findAll(line).forEach { m ->
            val month = m.groupValues[1].toIntOrNull() ?: 0
            val day = m.groupValues[2].toIntOrNull() ?: 0
            if (month in 1..12 && day in 1..31) indices += m.range.first
        }
        // Known keys. Match the token right before a colon, then rewind to the start
        // of that token (its first non-space character) to get the field boundary.
        Regex("([^\\s:/]{2,20})\\s*:").findAll(line).forEach { m ->
            val colonAt = m.range.last
            var start = colonAt - 1
            while (start >= 0 && line[start] != ' ' && line[start] != '\n') start--
            start++
            val token = line.substring(start, colonAt).replace(" ", "").trim('-')
            if (token in accountKeys || token in balanceKeys || token in ignoreKeys ||
                TxKinds.isKnown(token) || token == "کارمزد" || token == "کارمزدانتقال"
            ) {
                indices += start
            }
        }
        // Labels that introduce a value WITHOUT a colon: "مبلغ 1,538,460", "رمز 4646464".
        // These appear in the terse Melli purchase SMS which has no colons at all.
        Regex("(?<![^\\s])(مبلغ|رمز پویا|رمز ثابت|رمز|مانده|موجودی|کارمزد)\\s+([0-9][0-9,\\u066C.]*)")
            .findAll(line).forEach { m -> indices += m.range.first }
        indices -= 0
        return indices.toList()
    }

    private fun cleanNumber(value: String): String =
        value.trim().removeSuffix("-").removeSuffix("+").trim()

    private fun digitsOf(value: String): String? {
        val runs = Regex("\\d{2,12}").findAll(value).map { it.value }.toList()
        return runs.lastOrNull()?.takeLast(6)
    }

    private fun compact(value: String?): String =
        (value ?: "").replace(" ", "").replace("\u200C", "")

    /**
     * The first segment is usually the bank name, but when the layout is terse the
     * parser's boundary splitting can leave a long leading fragment (e.g.
     * "بانک ملی خرید فروش مستقیم بسته-از طر"). Keep a clean, short issuer label:
     * truncate at the first transaction-kind word and cap the length.
     */
    private fun firstBankToken(segment: String): String {
        val cleaned = segment.trim().trim('-').trim()
        // Cut at the first known kind word so the label ends at the bank name.
        val kindHit = cleaned.split(" ").indexOfFirst { TxKinds.isKnown(it) }
        val cut = if (kindHit > 0) cleaned.split(" ").take(kindHit).joinToString(" ") else cleaned
        return cut.take(40).trim()
    }
}
