package ir.daftar.data.repo

import ir.daftar.core.model.LearnedRule
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.ParseResultRecord
import ir.daftar.core.model.ReviewItem
import ir.daftar.core.model.SmsRaw
import ir.daftar.core.model.SmsSourceSetting
import ir.daftar.core.model.TemplateRule
import ir.daftar.core.model.TxDirection
import ir.daftar.data.db.DaftarDatabase
import ir.daftar.data.db.toEntity
import ir.daftar.data.db.toModel
import ir.daftar.parser.TemplateRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SmsRepository(private val db: DaftarDatabase) {

    val recentSms: Flow<List<SmsRaw>> = db.smsDao().observeRecent(200).map { it.map { s -> s.toModel() } }
    val sources: Flow<List<SmsSourceSetting>> = db.smsDao().observeSources().map { it.map { s -> s.toModel() } }
    val reviewQueue: Flow<List<ParseResultRecord>> =
        db.smsDao().observeReviewQueue().map { it.map { r -> r.toModel() } }
    /** Review items joined with their raw SMS so the text is always available. */
    val reviewItems: Flow<List<ReviewItem>> =
        db.smsDao().observeReviewQueueWithSms().map { it.map { r -> r.toModel() } }
    val templates: Flow<List<TemplateRule>> = db.smsDao().observeTemplates().map { it.map { t -> t.toModel() } }
    val learnedRules: Flow<List<LearnedRule>> =
        db.smsDao().observeLearnedRules().map { it.map { r -> r.toModel() } }

    suspend fun storeSms(sms: SmsRaw, dedupKey: String): Boolean {
        val inserted = db.smsDao().insert(sms.toEntity(dedupKey))
        return inserted != -1L
    }

    suspend fun byDedupKey(key: String): SmsRaw? = db.smsDao().byDedupKey(key)?.toModel()

    suspend fun smsById(id: String): SmsRaw? = db.smsDao().byId(id)?.toModel()

    suspend fun isSenderEnabled(address: String): Boolean =
        db.smsDao().source(address)?.enabled == true

    suspend fun ensureSource(
        address: String,
        label: String? = null,
        messageCount: Int = 0,
        suggestedType: MessageType? = null,
        suggestionConfidence: Double = 0.0,
        lastSeenAt: Long? = null,
    ) {
        val existing = db.smsDao().source(address)
        if (existing == null) {
            db.smsDao().upsertSource(
                SmsSourceSetting(
                    address = address,
                    label = label,
                    enabled = false,
                    messageCount = messageCount,
                    suggestedType = suggestedType,
                    suggestionConfidence = suggestionConfidence,
                    lastSeenAt = lastSeenAt?.let { java.time.Instant.ofEpochMilli(it) },
                ).toEntity()
            )
        } else {
            db.smsDao().upsertSource(
                existing.copy(
                    // The coordinator reports one newly seen message per call, so this
                    // must add up. Using max() here froze every source at "1 پیامک".
                    messageCount = existing.messageCount + messageCount.coerceAtLeast(0),
                    label = existing.label ?: label,
                    lastSeenAt = lastSeenAt ?: existing.lastSeenAt,
                    suggestedType = existing.suggestedType ?: suggestedType,
                    suggestionConfidence = Math.max(existing.suggestionConfidence, suggestionConfidence),
                )
            )
        }
    }

    suspend fun setSenderEnabled(address: String, enabled: Boolean, label: String? = null, issuer: String? = null) {
        val existing = db.smsDao().source(address)
        val base = existing ?: SmsSourceSetting(address = address).toEntity()
        db.smsDao().upsertSource(
            base.copy(
                enabled = enabled,
                label = label ?: base.label,
                issuerLabel = issuer ?: base.issuerLabel,
                userDecided = true,
            )
        )
    }

    suspend fun allSources(): List<SmsSourceSetting> = db.smsDao().getAllSources().map { it.toModel() }
    suspend fun enabledSources(): List<SmsSourceSetting> = db.smsDao().enabledSources().map { it.toModel() }

    suspend fun saveParseResult(record: ParseResultRecord) = db.smsDao().upsertParse(record.toEntity())

    suspend fun parseForSms(smsId: String): ParseResultRecord? = db.smsDao().parseForSms(smsId)?.toModel()

    suspend fun markReviewed(parseId: String) =
        db.smsDao().markReviewed(parseId, System.currentTimeMillis())

    suspend fun saveTemplate(template: TemplateRule) = db.smsDao().upsertTemplate(template.toEntity())

    suspend fun bumpTemplate(id: String) = db.smsDao().bumpTemplateHit(id)

    suspend fun saveLearnedRule(rule: LearnedRule) = db.smsDao().upsertLearnedRule(rule.toEntity())

    suspend fun allLearnedRules(): List<LearnedRule> = db.smsDao().enabledLearnedRules().map { it.toModel() }

    suspend fun allTemplates(): List<TemplateRule> = db.smsDao().enabledTemplates().map { it.toModel() }

    /** Built-in templates plus everything the user taught the app. */
    suspend fun templateRegistry(): TemplateRegistry {
        val userTemplates = runCatching { allTemplates() }.getOrDefault(emptyList())
        return TemplateRegistry(TemplateRegistry.builtIns() + userTemplates)
    }

    suspend fun learnedRulesAsSuggestions(): List<LearnedRule> =
        allLearnedRules().filter { it.enabled }

    suspend fun rawCount(): Int = db.smsDao().count()
}
