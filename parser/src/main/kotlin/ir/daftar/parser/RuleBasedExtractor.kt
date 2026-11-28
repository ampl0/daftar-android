package ir.daftar.parser

import ir.daftar.core.model.Extraction
import ir.daftar.core.model.Zones
import ir.daftar.core.model.ExtractionSource
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.ReviewFlags
import java.time.ZoneId

/**
 * The default extractor: templates first, then the typed parsers, then the review
 * queue. Deliberately deterministic and offline.
 */
class RuleBasedExtractor(
    val templates: TemplateRegistry = TemplateRegistry(TemplateRegistry.builtIns()),
    private val zone: ZoneId = Zones.IRAN,
    /** Optional on-device DNA learner; when present it learns families and aids extraction. */
    val dna: DnaClusterer? = null,
) : SmsExtractor {

    override val id: String = "rule-based"

    private val bank = BankSmsParser(zone)
    private val bills = BillSmsParser(zone)
    private val payments = PaymentSmsParser(zone)

    override fun extract(input: SmsInput): Extraction {
        val normalized = TextNormalizer.normalizeSingleLine(input.body)
        if (normalized.isEmpty()) {
            return Extraction(MessageType.UNKNOWN, 0.0, needsReview = true, reviewReasons = listOf(ReviewFlags.UNKNOWN_TYPE))
        }

        if (OtpDetector.isOtp(normalized)) {
            return Extraction(
                messageType = MessageType.OTP,
                confidence = 0.99,
                reviewReasons = listOf(ReviewFlags.OTP_REDACTED),
                needsReview = false,
            )
        }

        // 1) User-learned templates extract before anything else: the user taught us
        //    this exact wording, so it outranks the built-in guesses.
        templates.all()
            .filter { it.origin == ir.daftar.core.model.TemplateOrigin.USER_LEARNED }
            .forEach { rule ->
                LearnedTemplateExtractor.apply(rule, normalized, input.receivedAt, zone)?.let { return it }
            }

        // 2) Template layer: identify issuer and family, raise priority.
        val recognized = templates.recognize(normalized)
        val templateBoost = recognized?.rule?.let { 0.04 } ?: 0.0
        val issuerHint = recognized?.rule?.issuerLabel

        // 2) Typed parsers.
        val classified = SmsClassifier.classify(normalized)
        var extraction = when (classified.type) {
            MessageType.BANK_TX -> bank.parse(normalized, input.receivedAt)
            MessageType.BILL_ISSUED -> bills.parse(normalized, input.receivedAt)
            MessageType.BILL_PAID -> payments.parseBillPayment(normalized, input.receivedAt, input.address)
            MessageType.TELECOM_PAYMENT -> payments.parseTelecomPayment(normalized, input.receivedAt, input.address)
            MessageType.PACKAGE_EXPIRY -> payments.parsePackageExpiry(normalized, input.receivedAt, input.address)
            MessageType.CREDIT_GRANT -> payments.parseCredit(normalized, input.receivedAt, input.address)
            MessageType.PROMO -> Extraction(
                messageType = MessageType.PROMO,
                confidence = 0.75,
                reviewReasons = emptyList(),
                needsReview = false,
                occurredAt = input.receivedAt,
            )
            MessageType.OTP -> return Extraction(MessageType.OTP, 0.99, needsReview = false)
            MessageType.UNKNOWN -> null
        }

        // 3) Only an *unclassified* message may be retried with the other parsers.
        // A message already recognised as a package or a bill must never be re-read as a
        // bank transaction: that is how "8" from a date becomes a fake 8 rial purchase.
        if (extraction == null && classified.type == MessageType.UNKNOWN) {
            extraction = bank.parse(normalized, input.receivedAt)
                ?: bills.parse(normalized, input.receivedAt)
                ?: payments.parseBillPayment(normalized, input.receivedAt, input.address)
                ?: payments.parseTelecomPayment(normalized, input.receivedAt, input.address)
                ?: payments.parsePackageExpiry(normalized, input.receivedAt, input.address)
                ?: payments.parseCredit(normalized, input.receivedAt, input.address)
        }

        if (extraction == null) {
            // 3b) DNA tier: a family we have seen enough times, even from an unknown bank,
            //     can be extracted deterministically by its compiled skeleton.
            val dnaGuess = dna?.extract(normalized, input.receivedAt)
            if (dnaGuess != null) {
                dna?.observe(normalized, input.address, dnaGuess)
                return dnaGuess
            }
            val unknown = Extraction(
                messageType = if (classified.type == MessageType.UNKNOWN) MessageType.UNKNOWN else classified.type,
                confidence = classified.confidence.coerceAtMost(0.3),
                source = ExtractionSource.RULE_TEMPLATE,
                needsReview = true,
                reviewReasons = listOf(ReviewFlags.UNKNOWN_TYPE),
                occurredAt = input.receivedAt,
                hasExternalLink = ExternalLinks.has(normalized),
            )
            // Record what we saw so the family can be learned over time.
            dna?.observe(normalized, input.address, null)
            return unknown
        }
        // 4) Apply template boost / issuer label without touching money fields.
        var result = extraction
        if (templateBoost > 0 && result.messageType == recognized?.rule?.messageType) {
            result = result.copy(
                confidence = (result.confidence + templateBoost).coerceAtMost(0.99),
                templateId = recognized.rule.id,
                issuerLabel = result.issuerLabel ?: issuerHint,
            )
        }
        if (result.messageType == MessageType.BANK_TX && result.amountRial == null) {
            result = result.copy(
                needsReview = true,
                reviewReasons = (result.reviewReasons + ReviewFlags.AMOUNT_MISSING).distinct(),
            )
        }
        dna?.observe(normalized, input.address, result)
        return result
    }
}
