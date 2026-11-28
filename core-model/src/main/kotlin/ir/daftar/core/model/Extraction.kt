package ir.daftar.core.model

import java.time.Instant
import java.time.LocalDate

/** Where an extraction came from; shown in the UI so the user can trust or fix it. */
enum class ExtractionSource {
    RULE_TEMPLATE,
    LEARNED_TEMPLATE,
    ON_DEVICE_LLM,
    CLOUD_LLM,
    USER
}

/**
 * Structured result of parsing one SMS. This is the *only* shape the rest of the
 * app sees, whether it came from regex templates or from an LLM.
 */
data class Extraction(
    val messageType: MessageType,
    val confidence: Double = 0.0,
    val source: ExtractionSource = ExtractionSource.RULE_TEMPLATE,
    val amountRial: Long? = null,
    val direction: TxDirection? = null,
    val feeRial: Long? = null,
    /** Last digits of the account mentioned in the SMS. */
    val accountHint: String? = null,
    val balanceAfterRial: Long? = null,
    val occurredAt: Instant? = null,
    val billIdentity: String? = null,
    val paymentIdentity: String? = null,
    val paymentReference: String? = null,
    val dueDate: LocalDate? = null,
    val expiresAt: Instant? = null,
    val merchant: String? = null,
    val issuerLabel: String? = null,
    val bankName: String? = null,
    /** Raw transaction kind as printed: "خرید اینترنتی", "پایانه فروش", ... */
    val txKind: String? = null,
    val billType: BillType? = null,
    val subscriberName: String? = null,
    val subscriptionNo: String? = null,
    val usageAmount: Double? = null,
    val usageUnit: String? = null,
    val periodAmountRial: Long? = null,
    val previousDebtRial: Long? = null,
    val periodFrom: LocalDate? = null,
    val periodTo: LocalDate? = null,
    val packageName: String? = null,
    val volumeLabel: String? = null,
    val creditType: CreditType? = null,
    val creditExpiresAt: Instant? = null,
    val operatorLabel: String? = null,
    val needsReview: Boolean = false,
    val reviewReasons: List<String> = emptyList(),
    val templateId: String? = null,
    /** Normalized key/value pairs left over, for the "teach the app" UI. */
    val extraFields: Map<String, String> = emptyMap(),
    /** The SMS contained a URL; the UI must show it as an external link warning. */
    val hasExternalLink: Boolean = false,
) {
    val isUsable: Boolean get() = amountRial != null || messageType == MessageType.PACKAGE_EXPIRY
}

/** Reason codes surfaced in the review queue and in the UI. */
object ReviewFlags {
    const val AMOUNT_MISSING = "amount_missing"
    const val AMOUNT_AMBIGUOUS = "amount_ambiguous"
    const val BALANCE_CHAIN_BROKEN = "balance_chain_broken"
    const val FEE_UNKNOWN = "fee_unknown"
    const val LOW_CONFIDENCE = "low_confidence"
    const val UNKNOWN_TYPE = "unknown_type"
    const val POSSIBLE_PACKAGE_PURCHASE = "possible_package_purchase"
    const val DUPLICATE_SUSPECTED = "duplicate_suspected"
    const val OTP_REDACTED = "otp_redacted"
    const val EXTERNAL_LINK = "external_link"

    fun label(flag: String): String = when (flag) {
        AMOUNT_MISSING -> "مبلغ در پیام پیدا نشد"
        AMOUNT_AMBIGUOUS -> "چند مبلغ در پیام بود"
        BALANCE_CHAIN_BROKEN -> "احتمالاً یک پیامک جا افتاده"
        FEE_UNKNOWN -> "کارمزد جدا مشخص نیست"
        LOW_CONFIDENCE -> "اطمینان کم"
        UNKNOWN_TYPE -> "نوع پیام مشخص نیست"
        POSSIBLE_PACKAGE_PURCHASE -> "احتمالاً خرید بسته/شارژ"
        DUPLICATE_SUSPECTED -> "تکراری مشکوک"
        OTP_REDACTED -> "رمز یک‌بارمصرف حذف شد"
        EXTERNAL_LINK -> "لینک خارجی"
        else -> flag
    }
}
