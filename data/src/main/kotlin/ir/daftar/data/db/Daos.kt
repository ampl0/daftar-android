package ir.daftar.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY sortOrder, title")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY sortOrder, title")
    suspend fun getAll(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun byId(id: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE digitsHint = :digits AND archived = 0")
    suspend fun byDigits(digits: String): List<AccountEntity>

    @Upsert
    suspend fun upsert(entity: AccountEntity)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE accounts SET lastKnownBalanceRial = :balance, lastKnownBalanceAt = :at, updatedAt = :at WHERE id = :id")
    suspend fun updateBalance(id: String, balance: Long, at: Long)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY kind, sortOrder, title")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY kind, sortOrder, title")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun byId(id: String): CategoryEntity?

    @Query("SELECT * FROM categories WHERE title = :title LIMIT 1")
    suspend fun byTitle(title: String): CategoryEntity?

    @Upsert
    suspend fun upsert(entity: CategoryEntity)

    @Query("UPDATE categories SET archived = 1 WHERE id = :id")
    suspend fun archive(id: String)

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int
}

@Dao
interface CounterpartyDao {
    @Query("SELECT * FROM counterparties WHERE archived = 0 ORDER BY name")
    fun observeAll(): Flow<List<CounterpartyEntity>>

    @Query("SELECT * FROM counterparties WHERE archived = 0 ORDER BY name")
    suspend fun getAll(): List<CounterpartyEntity>

    @Upsert
    suspend fun upsert(entity: CounterpartyEntity)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL ORDER BY occurredAt DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND occurredAt BETWEEN :from AND :to ORDER BY occurredAt DESC")
    fun observeRange(from: Long, to: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL ORDER BY occurredAt DESC")
    suspend fun getAll(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun byId(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND reasonStatus = 'NEEDS_REASON' ORDER BY occurredAt DESC")
    fun observeNeedsReason(): Flow<List<TransactionEntity>>

    @Query("SELECT COUNT(*) FROM transactions WHERE deletedAt IS NULL AND reasonStatus = 'NEEDS_REASON'")
    fun observeNeedsReasonCount(): Flow<Int>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND accountId = :accountId ORDER BY occurredAt DESC LIMIT :limit")
    suspend fun recentForAccount(accountId: String, limit: Int = 20): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND accountId = :accountId ORDER BY occurredAt ASC")
    suspend fun allForAccount(accountId: String): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND occurredAt >= :since ORDER BY occurredAt DESC")
    suspend fun since(since: Long): List<TransactionEntity>

    @Upsert
    suspend fun upsert(entity: TransactionEntity)

    @Query("UPDATE transactions SET deletedAt = :at, updatedAt = :at WHERE id = :id")
    suspend fun softDelete(id: String, at: Long)

    @Query("UPDATE transactions SET deletedAt = NULL, updatedAt = :at WHERE id = :id")
    suspend fun restore(id: String, at: Long)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Dao
interface SplitDao {
    @Query("SELECT * FROM transaction_splits WHERE transactionId = :transactionId")
    suspend fun forTransaction(transactionId: String): List<TransactionSplitEntity>

    @Upsert
    suspend fun upsertAll(entities: List<TransactionSplitEntity>)
}

@Dao
interface BillDao {
    @Query("SELECT * FROM bills ORDER BY (dueDate IS NULL), dueDate ASC")
    fun observeAll(): Flow<List<BillEntity>>

    @Query("SELECT * FROM bills ORDER BY (dueDate IS NULL), dueDate ASC")
    suspend fun getAll(): List<BillEntity>

    @Query("SELECT * FROM bills WHERE billKey = :key LIMIT 1")
    suspend fun byKey(key: String): BillEntity?

    @Query("SELECT * FROM bills WHERE id = :id")
    suspend fun byId(id: String): BillEntity?

    @Query("SELECT * FROM bills WHERE status != 'PAID' ORDER BY (dueDate IS NULL), dueDate ASC")
    suspend fun openBills(): List<BillEntity>

    @Upsert
    suspend fun upsert(entity: BillEntity)

    @Query("DELETE FROM bills WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM bills")
    suspend fun count(): Int
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM recurring_rules ORDER BY title")
    fun observeRules(): Flow<List<RecurringRuleEntity>>

    @Query("SELECT * FROM recurring_rules WHERE active = 1")
    suspend fun activeRules(): List<RecurringRuleEntity>

    @Upsert
    suspend fun upsertRule(entity: RecurringRuleEntity)

    @Query("DELETE FROM recurring_rules WHERE id = :id")
    suspend fun deleteRule(id: String)

    @Query("SELECT * FROM recurring_occurrences WHERE ruleId = :ruleId")
    suspend fun occurrencesForRule(ruleId: String): List<RecurringOccurrenceEntity>

    @Query("SELECT * FROM recurring_occurrences")
    fun observeOccurrences(): Flow<List<RecurringOccurrenceEntity>>

    @Query("SELECT * FROM recurring_occurrences")
    suspend fun getAllOccurrences(): List<RecurringOccurrenceEntity>

    @Query("SELECT * FROM recurring_occurrences WHERE id = :id")
    suspend fun occurrenceById(id: String): RecurringOccurrenceEntity?

    @Upsert
    suspend fun upsertOccurrences(entities: List<RecurringOccurrenceEntity>)

    @Query("SELECT * FROM obligations ORDER BY settled, dueDate")
    fun observeObligations(): Flow<List<ObligationEntity>>

    @Upsert
    suspend fun upsertObligation(entity: ObligationEntity)

    @Query("DELETE FROM obligations WHERE id = :id")
    suspend fun deleteObligation(id: String)

    @Query("SELECT * FROM obligations WHERE settled = 0")
    suspend fun openObligations(): List<ObligationEntity>

    @Query("SELECT * FROM credits ORDER BY status, expiresAt")
    fun observeCredits(): Flow<List<CreditEntity>>

    @Query("SELECT * FROM credits WHERE status = 'ACTIVE'")
    suspend fun activeCredits(): List<CreditEntity>

    @Upsert
    suspend fun upsertCredit(entity: CreditEntity)

    @Query("DELETE FROM credits WHERE id = :id")
    suspend fun deleteCredit(id: String)

    @Query("SELECT * FROM credits WHERE id = :id")
    suspend fun creditById(id: String): CreditEntity?

    @Query("SELECT * FROM reminders WHERE done = 0 ORDER BY triggerAt")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE done = 0 AND triggerAt <= :until")
    suspend fun dueReminders(until: Long): List<ReminderEntity>

    @Upsert
    suspend fun upsertReminder(entity: ReminderEntity)

    @Query("UPDATE reminders SET done = 1 WHERE id = :id")
    suspend fun markReminderDone(id: String)

    @Query("SELECT * FROM packages ORDER BY expiresAt")
    fun observePackages(): Flow<List<PackageEntity>>

    @Upsert
    suspend fun upsertPackage(entity: PackageEntity)

    @Query("SELECT * FROM packages WHERE smsRawId = :smsId LIMIT 1")
    suspend fun packageBySms(smsId: String): PackageEntity?

    @Query("SELECT * FROM entry_templates ORDER BY useCount DESC")
    fun observeEntryTemplates(): Flow<List<EntryTemplateEntity>>

    @Upsert
    suspend fun upsertEntryTemplate(entity: EntryTemplateEntity)
}

@Dao
interface SmsDao {
    @Query("SELECT * FROM sms_raw ORDER BY receivedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<SmsRawEntity>>

    @Query("SELECT * FROM sms_raw WHERE id = :id")
    suspend fun byId(id: String): SmsRawEntity?

    @Query("SELECT * FROM sms_raw WHERE dedupKey = :key LIMIT 1")
    suspend fun byDedupKey(key: String): SmsRawEntity?

    @Query("SELECT COUNT(*) FROM sms_raw")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: SmsRawEntity): Long

    @Query("UPDATE sms_raw SET processed = 1 WHERE id = :id")
    suspend fun markProcessed(id: String)

    @Query("UPDATE sms_raw SET body = '', bodyPurged = 1 WHERE receivedAt < :before")
    suspend fun purgeBodies(before: Long)

    @Query("DELETE FROM sms_raw")
    suspend fun deleteAll()

    @Query("SELECT * FROM parse_results WHERE needsReview = 1 ORDER BY createdAt DESC")
    fun observeReviewQueue(): Flow<List<ParseResultEntity>>

    @Query(
        """
        SELECT p.*, s.body AS smsBody, s.address AS smsAddress, s.receivedAt AS smsReceivedAt
        FROM parse_results p
        LEFT JOIN sms_raw s ON s.id = p.smsRawId
        WHERE p.needsReview = 1
        ORDER BY p.createdAt DESC
        """
    )
    fun observeReviewQueueWithSms(): Flow<List<ReviewItemProjection>>

    @Query("SELECT * FROM parse_results WHERE smsRawId = :smsId LIMIT 1")
    suspend fun parseForSms(smsId: String): ParseResultEntity?

    @Upsert
    suspend fun upsertParse(entity: ParseResultEntity)

    @Query("UPDATE parse_results SET needsReview = 0, reviewedAt = :at WHERE id = :id")
    suspend fun markReviewed(id: String, at: Long)

    @Query("SELECT * FROM sms_sources ORDER BY messageCount DESC")
    fun observeSources(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sms_sources")
    suspend fun getAllSources(): List<SourceEntity>

    @Query("SELECT * FROM sms_sources WHERE address = :address")
    suspend fun source(address: String): SourceEntity?

    @Query("SELECT * FROM sms_sources WHERE enabled = 1")
    suspend fun enabledSources(): List<SourceEntity>

    @Upsert
    suspend fun upsertSource(entity: SourceEntity)

    @Query("SELECT * FROM template_rules WHERE enabled = 1 ORDER BY priority")
    suspend fun enabledTemplates(): List<TemplateRuleEntity>

    @Query("SELECT * FROM template_rules ORDER BY priority")
    fun observeTemplates(): Flow<List<TemplateRuleEntity>>

    @Upsert
    suspend fun upsertTemplate(entity: TemplateRuleEntity)

    @Query("UPDATE template_rules SET hitCount = hitCount + 1 WHERE id = :id")
    suspend fun bumpTemplateHit(id: String)

    @Query("SELECT * FROM learned_rules WHERE enabled = 1 ORDER BY createdAt DESC")
    suspend fun enabledLearnedRules(): List<LearnedRuleEntity>

    @Query("SELECT * FROM learned_rules ORDER BY createdAt DESC")
    fun observeLearnedRules(): Flow<List<LearnedRuleEntity>>

    @Upsert
    suspend fun upsertLearnedRule(entity: LearnedRuleEntity)

    @Query("UPDATE learned_rules SET hits = hits + 1 WHERE id = :id")
    suspend fun bumpLearnedHit(id: String)
}

@Dao
interface AuditDao {
    @Query("SELECT * FROM audit_log ORDER BY at DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<AuditLogEntity>>

    @Insert
    suspend fun insert(entity: AuditLogEntity)

    @Query("DELETE FROM audit_log")
    suspend fun deleteAll()
}
