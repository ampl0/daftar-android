package ir.daftar.ai

import ir.daftar.core.model.Extraction
import ir.daftar.core.model.ExtractionSource
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.ReviewFlags
import ir.daftar.core.model.Zones
import ir.daftar.data.repo.SettingsRepository
import ir.daftar.parser.LlmExtractionValidator
import ir.daftar.parser.RuleBasedExtractor
import ir.daftar.parser.SmsInput
import ir.daftar.parser.TextNormalizer
import java.time.ZoneId

/**
 * Rules → on-device model → (only with explicit consent) cloud → review queue.
 * The offline rule result is always the fallback, so the app keeps working with no
 * model at all.
 */
class LayeredExtractor(
    private val rules: RuleBasedExtractor,
    private val settings: SettingsRepository,
    private val onDevice: LlmRuntime? = null,
    private val cloud: LlmRuntime? = null,
    private val zone: ZoneId = Zones.IRAN,
) {

    private val validator = LlmExtractionValidator(zone)

    suspend fun extract(input: SmsInput): Extraction {
        val normalized = TextNormalizer.normalizeSingleLine(input.body)
        val ruleResult = rules.extract(input)

        val confident = ruleResult.confidence >= 0.75 &&
            (ruleResult.amountRial != null || ruleResult.messageType != MessageType.BANK_TX) &&
            !ruleResult.needsReview
        if (confident) return ruleResult

        val prefs = settings.current()

        if (prefs.onDeviceModelEnabled && onDevice != null && onDevice.isReady()) {
            val raw = onDevice.complete(LlmPrompt.build(normalized))
            val validated = raw?.let {
                validator.validate(it, normalized, ExtractionSource.ON_DEVICE_LLM)
            }
            if (validated is LlmExtractionValidator.Result.Valid) {
                return mergeWithRules(validated.extraction, ruleResult)
            }
        }

        val consentGiven = prefs.cloudAiConsentAt != null
        if (prefs.cloudAiEnabled && consentGiven && cloud != null) {
            val masked = CloudMasker.mask(normalized)
            val raw = cloud.complete(LlmPrompt.build(masked))
            val validated = raw?.let {
                validator.validate(it, masked, ExtractionSource.CLOUD_LLM)
            }
            if (validated is LlmExtractionValidator.Result.Valid) {
                return mergeWithRules(validated.extraction, ruleResult)
            }
        }

        return ruleResult.copy(
            needsReview = true,
            reviewReasons = (ruleResult.reviewReasons + ReviewFlags.LOW_CONFIDENCE).distinct(),
        )
    }

    /** Keep issuer/template hints the rules already found; the model fills the gaps. */
    private fun mergeWithRules(model: Extraction, rules: Extraction): Extraction = model.copy(
        issuerLabel = model.issuerLabel ?: rules.issuerLabel,
        bankName = model.bankName ?: rules.bankName,
        occurredAt = model.occurredAt ?: rules.occurredAt,
        hasExternalLink = rules.hasExternalLink,
        needsReview = model.needsReview || rules.hasExternalLink,
        reviewReasons = (model.reviewReasons + rules.reviewReasons).distinct(),
    )
}
