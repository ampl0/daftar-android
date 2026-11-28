package ir.daftar.parser

import ir.daftar.core.model.Digits
import ir.daftar.core.model.Extraction
import ir.daftar.core.model.Zones
import ir.daftar.core.model.ExtractionSource
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.ReviewFlags
import ir.daftar.core.model.TxDirection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Validates the fixed JSON schema an LLM must answer with, and refuses anything
 * that is not grounded in the source text. An LLM may never invent an amount,
 * a balance or a merchant: those values must be present in the SMS.
 */
class LlmExtractionValidator(
    private val zone: ZoneId = Zones.IRAN,
    private val minConfidence: Double = 0.7,
) {

    sealed interface Result {
        data class Valid(val extraction: Extraction) : Result
        data class Invalid(val errors: List<String>) : Result
    }

    private val requiredKeys = listOf(
        "type", "amount_rial", "direction", "account_hint", "balance_after",
        "datetime", "bill_id", "payment_id", "due_date", "merchant", "confidence",
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun validate(
        raw: String,
        sourceText: String? = null,
        source: ExtractionSource = ExtractionSource.ON_DEVICE_LLM,
    ): Result {
        val errors = mutableListOf<String>()
        val obj = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject
            ?: return Result.Invalid(listOf("not_a_json_object"))

        for (key in requiredKeys) {
            if (!obj.containsKey(key)) errors += "missing_key:$key"
        }
        if (errors.isNotEmpty()) return Result.Invalid(errors)

        val typeRaw = obj.stringOrNull("type")
        val type = typeRaw?.let { value ->
            MessageType.entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
        }
        if (type == null) errors += "bad_type:${typeRaw ?: "null"}"

        val sourceDigits = sourceText?.let { Digits.normalize(it).filter { ch -> ch.isDigit() } }

        val amount = obj.longOrNull("amount_rial")
        if (obj["amount_rial"]?.let { it !is JsonPrimitive || it.isString && it.content !in listOf("null", "") } == true) {
            if (amount == null) errors += "bad_amount"
        }
        if (amount != null) {
            if (amount < 0) errors += "negative_amount"
            if (sourceDigits != null && !sourceDigits.contains(amount.toString())) {
                errors += "amount_not_in_source"
            }
        }

        val balance = obj.longOrNull("balance_after")
        if (balance != null && sourceDigits != null && !sourceDigits.contains(balance.toString())) {
            errors += "balance_not_in_source"
        }

        val directionRaw = obj.stringOrNull("direction")
        val direction = directionRaw?.let { value ->
            TxDirection.entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
        }
        if (directionRaw != null && direction == null) errors += "bad_direction:$directionRaw"

        val confidence = obj.doubleOrNull("confidence")
        if (confidence == null || confidence !in 0.0..1.0) errors += "bad_confidence"

        val occurredAt = obj.stringOrNull("datetime")?.let { parseInstant(it) }
        if (obj.stringOrNull("datetime") != null && occurredAt == null) errors += "bad_datetime"

        val dueDate = obj.stringOrNull("due_date")?.let { parseDate(it) }
        if (obj.stringOrNull("due_date") != null && dueDate == null) errors += "bad_due_date"

        val merchant = obj.stringOrNull("merchant")
        if (merchant != null) {
            if (merchant.length > 60) errors += "merchant_too_long"
            if (sourceText != null && !Digits.normalize(sourceText).contains(Digits.normalize(merchant))) {
                errors += "merchant_not_in_source"
            }
        }

        val accountHint = obj.stringOrNull("account_hint")
        if (accountHint != null && (accountHint.length !in 2..10 || !accountHint.all { it.isDigit() })) {
            errors += "bad_account_hint"
        }
        val billId = obj.stringOrNull("bill_id")
        if (billId != null && (billId.length !in 4..25 || !billId.all { it.isDigit() })) errors += "bad_bill_id"
        val paymentId = obj.stringOrNull("payment_id")
        if (paymentId != null && (paymentId.length !in 4..25 || !paymentId.all { it.isDigit() })) {
            errors += "bad_payment_id"
        }

        if (errors.isNotEmpty() || type == null) return Result.Invalid(errors.distinct())

        val conf = confidence ?: 0.0
        return Result.Valid(
            Extraction(
                messageType = type,
                confidence = conf,
                source = source,
                amountRial = amount,
                direction = direction,
                accountHint = accountHint,
                balanceAfterRial = balance,
                occurredAt = occurredAt ?: Instant.now(),
                billIdentity = billId,
                paymentIdentity = paymentId,
                dueDate = dueDate,
                merchant = merchant,
                needsReview = conf < minConfidence || amount == null && type == MessageType.BANK_TX,
                reviewReasons = buildList {
                    if (amount == null && type == MessageType.BANK_TX) add(ReviewFlags.AMOUNT_MISSING)
                    if (conf < minConfidence) add(ReviewFlags.LOW_CONFIDENCE)
                },
            )
        )
    }

    private fun parseInstant(text: String): Instant? {
        runCatching { return Instant.parse(text) }
        val parsed = JalaliDate.parseDateTime(text, zone) ?: return null
        return JalaliDate.fromDateTime(parsed.first, parsed.second, zone)
    }

    private fun parseDate(text: String): LocalDate? {
        runCatching { return LocalDate.parse(text) }
        return JalaliDate.parse(text)?.toLocalDate()
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val element = this[key] as? JsonPrimitive ?: return null
        if (element.content == "null" || element.content.isEmpty()) return null
        return element.content
    }

    private fun JsonObject.longOrNull(key: String): Long? {
        val element = this[key] as? JsonPrimitive ?: return null
        if (element.isString) {
            val digits = Digits.normalize(element.content).filter { it.isDigit() }
            return digits.toLongOrNull()
        }
        return element.longOrNull ?: element.doubleOrNull?.takeIf { it % 1.0 == 0.0 }?.toLong()
    }

    private fun JsonObject.doubleOrNull(key: String): Double? {
        val element = this[key] as? JsonPrimitive ?: return null
        if (element.isString) return element.content.toDoubleOrNull()
        return element.doubleOrNull
    }
}
