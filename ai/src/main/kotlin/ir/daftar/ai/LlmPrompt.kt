package ir.daftar.ai

/** The fixed JSON contract every LLM adapter must answer with. */
object LlmPrompt {

    val schema: String = """
        {
          "type": "BANK_TX | BILL_ISSUED | BILL_PAID | TELECOM_PAYMENT | PACKAGE_EXPIRY | CREDIT_GRANT | PROMO | OTP | UNKNOWN",
          "amount_rial": "integer or null",
          "direction": "INCOME | EXPENSE | TRANSFER | DEBT_IN | DEBT_OUT | FEE or null",
          "account_hint": "last account digits or null",
          "balance_after": "integer or null",
          "datetime": "ISO-8601 or null",
          "bill_id": "digits or null",
          "payment_id": "digits or null",
          "due_date": "YYYY-MM-DD (Jalali allowed as YYYY/MM/DD) or null",
          "merchant": "string that appears in the text, or null",
          "confidence": "number between 0 and 1"
        }
    """.trimIndent()

    fun build(smsText: String): String = """
        |You extract structured fields from an Iranian bank/utility SMS.
        |Reply with JSON only, matching this schema exactly:
        |$schema
        |
        |Hard rules:
        |- Never invent a number. If the amount or balance is not literally in the text, use null.
        |- Merchant must be a substring of the text.
        |- Amounts in the SMS are rials unless "تومان" is written; convert tomans to rials (x10).
        |- Persian and Arabic digits are already normalized to Latin digits.
        |
        |SMS:
        |$smsText
    """.trimMargin()
}
