package ir.daftar.parser

import ir.daftar.core.model.MessageType

/**
 * Decides what kind of message this is. Bank messages win over bill messages when
 * the SMS also carries account/balance fields, because the same SMS both moves
 * money and settles a bill — the extraction then keeps the bill identity so the
 * data layer can link the two.
 */
object SmsClassifier {

    data class Result(val type: MessageType, val confidence: Double, val reason: String)

    private val promoMarkers = listOf(
        "تخفیف", "فروش ویژه", "حراج", "کد تخفیف", "کدOFF", "لینک زیر", "ثبت‌نام در", "قرعه‌کشی",
        "جشنواره", "% تخفیف", "درصد تخفیف", "کدMDK", "دیجی‌کالا", "دیجیکالا", "باسلام",
    )

    fun classify(normalized: String): Result {
        if (OtpDetector.isOtp(normalized)) return Result(MessageType.OTP, 0.99, "otp")

        val payments = PaymentSmsParser()
        val bills = BillSmsParser()

        if (looksLikeBankTransaction(normalized)) {
            return Result(MessageType.BANK_TX, 0.92, "bank-structure")
        }
        if (payments.looksLikeBillPayment(normalized)) {
            return Result(MessageType.BILL_PAID, 0.93, "bill-payment")
        }
        if (bills.looksLikeIssuedBill(normalized) && bills.detectType(normalized) != null) {
            return Result(MessageType.BILL_ISSUED, 0.9, "bill-issued")
        }
        if (payments.looksLikePackage(normalized)) {
            return Result(MessageType.PACKAGE_EXPIRY, 0.88, "package")
        }
        if (payments.looksLikeCredit(normalized)) {
            return Result(MessageType.CREDIT_GRANT, 0.8, "credit")
        }
        if (normalized.contains("پرداخت شما به مبلغ") || normalized.contains("پرداخت موفق")) {
            return Result(MessageType.TELECOM_PAYMENT, 0.7, "telecom-payment")
        }
        if (promoMarkers.any { normalized.contains(it) }) {
            return Result(MessageType.PROMO, 0.75, "promo")
        }
        // A bank-ish message with an amount but no structural markers is still worth
        // sending to the bank parser, which decides whether it can extract anything.
        if (hasAmount(normalized) && (normalized.contains("بانک") || normalized.contains("کارت"))) {
            return Result(MessageType.BANK_TX, 0.5, "bank-weak")
        }
        return Result(MessageType.UNKNOWN, 0.2, "unknown")
    }

    fun looksLikeBankTransaction(normalized: String): Boolean {
        if (!hasAmount(normalized)) return false
        val compact = normalized.replace(" ", "")
        val markers = listOf(
            "مانده", "حساب:", "برداشت", "واریز", "خریداینترنتی", "پایانهفروش",
            "انتقال", "کارمزد", "موجودی", "خرید",
        )
        val score = markers.count { compact.contains(it) }
        val hasSlashStructure = normalized.contains(" / ")
        val hasKindWithAmount = Regex(
            "(خرید|برداشت|واریز|پایانه فروش|انتقال|کارمزد)\\s*:?\\s*[0-9][0-9,]*\\s*[-+]?"
        ).containsMatchIn(normalized)
        return when {
            // A balance field plus any second marker is the strongest, layout-agnostic
            // signal: real bank SMS always report the resulting balance.
            compact.contains("مانده") && score >= 2 -> true
            score >= 2 -> true
            score >= 1 && hasSlashStructure -> true
            score >= 1 && hasKindWithAmount -> true
            else -> false
        }
    }

    private fun hasAmount(normalized: String): Boolean =
        Amounts.findAll(normalized).any { it.valueRial >= 100 }
}
