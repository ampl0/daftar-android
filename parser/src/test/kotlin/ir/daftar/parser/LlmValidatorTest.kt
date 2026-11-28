package ir.daftar.parser

import ir.daftar.core.model.MessageType
import ir.daftar.core.model.TxDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmValidatorTest {

    private val validator = LlmExtractionValidator()
    private val source = "[بانک] بانک ملی / خریداینترنتی:1,720,000- / حساب:93000 / مانده:116,145 / 0903-13:03"

    private fun json(amount: String = "1720000", merchant: String = "null", confidence: String = "0.9") = """
        {
          "type": "BANK_TX",
          "amount_rial": $amount,
          "direction": "EXPENSE",
          "account_hint": "93000",
          "balance_after": 116145,
          "datetime": "2026-11-24T13:03:00Z",
          "bill_id": null,
          "payment_id": null,
          "due_date": null,
          "merchant": $merchant,
          "confidence": $confidence
        }
    """.trimIndent()

    @Test
    fun `valid grounded json is accepted`() {
        val result = validator.validate(json(), source)
        assertTrue(result is LlmExtractionValidator.Result.Valid)
        val e = (result as LlmExtractionValidator.Result.Valid).extraction
        assertEquals(MessageType.BANK_TX, e.messageType)
        assertEquals(1_720_000L, e.amountRial)
        assertEquals(TxDirection.EXPENSE, e.direction)
        assertEquals(116_145L, e.balanceAfterRial)
    }

    @Test
    fun `invented amount is rejected`() {
        val result = validator.validate(json(amount = "9990000"), source)
        assertTrue(result is LlmExtractionValidator.Result.Invalid)
        assertTrue((result as LlmExtractionValidator.Result.Invalid).errors.contains("amount_not_in_source"))
    }

    @Test
    fun `invented merchant is rejected`() {
        val result = validator.validate(json(merchant = "\"کافه رستوران ونک\""), source)
        assertTrue((result as LlmExtractionValidator.Result.Invalid).errors.contains("merchant_not_in_source"))
    }

    @Test
    fun `missing keys are reported`() {
        val broken = """{"type":"BANK_TX","amount_rial":1000}"""
        val result = validator.validate(broken, source)
        assertTrue((result as LlmExtractionValidator.Result.Invalid).errors.any { it.startsWith("missing_key") })
    }

    @Test
    fun `unknown type and bad confidence are rejected`() {
        val badType = json().replace("BANK_TX", "SOMETHING_ELSE")
        assertTrue(validator.validate(badType, source) is LlmExtractionValidator.Result.Invalid)
        val badConfidence = validator.validate(json(confidence = "1.5"), source)
        assertTrue((badConfidence as LlmExtractionValidator.Result.Invalid).errors.contains("bad_confidence"))
    }

    @Test
    fun `null amount is allowed but never guessed`() {
        val result = validator.validate(json(amount = "null"), source)
        assertTrue(result is LlmExtractionValidator.Result.Valid)
        assertEquals(null, (result as LlmExtractionValidator.Result.Valid).extraction.amountRial)
    }
}
