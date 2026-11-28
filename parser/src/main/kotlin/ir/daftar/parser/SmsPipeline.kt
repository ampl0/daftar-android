package ir.daftar.parser

import ir.daftar.core.model.Extraction
import ir.daftar.core.model.MessageType
import java.time.Instant

/** What the ingestion pipeline produces for one SMS. */
data class PipelineResult(
    /** The extraction to persist (or send to the review queue). */
    val extraction: Extraction,
    /** Text that may be stored: an OTP message keeps nothing. */
    val storedBody: String,
    /** Normalized text used for parsing (never shown as the original). */
    val normalizedBody: String,
    val dedupKey: String,
    val billKey: String?,
    val externalLinks: List<String>,
    val isOtp: Boolean,
)

/**
 * The ingestion pipeline from the spec:
 * receive → normalize → classify → extract → validate → dedup → (record) →
 * match → notify. Steps that touch the database live in the data layer; this
 * class owns everything that can be decided from the message itself.
 */
class SmsPipeline(
    private val extractor: SmsExtractor = RuleBasedExtractor(),
) {

    fun process(input: SmsInput, providerId: String? = null): PipelineResult {
        val normalized = TextNormalizer.normalizeSingleLine(input.body)
        val isOtp = OtpDetector.isOtp(normalized)
        val extraction = extractor.extract(input)
        val links = ExternalLinks.find(normalized)

        val storedBody = when {
            isOtp -> OtpDetector.placeholder()
            else -> OtpDetector.redact(normalized)
        }

        val dedupKey = Dedup.smsKey(providerId, input.address, input.receivedAt, normalized)
        val billKey = if (extraction.messageType == MessageType.BILL_ISSUED) {
            Dedup.billKey(
                billIdentity = extraction.billIdentity,
                type = extraction.billType,
                issuer = extraction.issuerLabel,
                subscriptionNo = extraction.subscriptionNo,
                dueDate = extraction.dueDate?.toString(),
                amountRial = extraction.amountRial,
            )
        } else {
            null
        }

        val finalExtraction = when {
            isOtp -> extraction.copy(
                messageType = MessageType.OTP,
                confidence = 0.99,
                needsReview = false,
                reviewReasons = emptyList(),
            )
            links.isNotEmpty() -> extraction.copy(
                hasExternalLink = true,
                reviewReasons = (extraction.reviewReasons + ir.daftar.core.model.ReviewFlags.EXTERNAL_LINK).distinct(),
            )
            else -> extraction
        }

        return PipelineResult(
            extraction = finalExtraction,
            storedBody = storedBody,
            normalizedBody = normalized,
            dedupKey = dedupKey,
            billKey = billKey,
            externalLinks = links,
            isOtp = isOtp,
        )
    }

    /**
     * Joins SMS that arrived in several parts (long messages are split by the
     * OS) and processes them as one message.
     */
    fun processMultipart(parts: List<SmsInput>, providerId: String? = null): PipelineResult? {
        if (parts.isEmpty()) return null
        if (parts.size == 1) return process(parts.first(), providerId)
        val first = parts.minByOrNull { it.receivedAt } ?: return null
        val last = parts.maxByOrNull { it.receivedAt } ?: first
        val joined = TextNormalizer.joinParts(parts.sortedBy { it.receivedAt }.map { it.body })
        return process(first.copy(body = joined, receivedAt = last.receivedAt), providerId)
    }

    companion object {
        fun nowProviderId(address: String, receivedAt: Instant): String =
            "$address@${receivedAt.toEpochMilli()}"
    }
}
