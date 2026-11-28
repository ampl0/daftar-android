package ir.daftar.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import ir.daftar.core.model.AccountKind
import ir.daftar.core.model.AuditAction
import ir.daftar.core.model.BillStatus
import ir.daftar.core.model.BillType
import ir.daftar.core.model.CategoryKind
import ir.daftar.core.model.CounterpartyKind
import ir.daftar.core.model.CreditStatus
import ir.daftar.core.model.CreditType
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.ObligationKind
import ir.daftar.core.model.OccurrenceStatus
import ir.daftar.core.model.ReasonStatus
import ir.daftar.core.model.ReminderType
import ir.daftar.core.model.TemplateOrigin
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.TxSource

@Entity(tableName = "accounts", indices = [Index("digitsHint")])
data class AccountEntity(
    @PrimaryKey val id: String,
    val title: String,
    val kind: AccountKind,
    val digitsHint: String?,
    val issuerLabel: String?,
    val openingBalanceRial: Long,
    val lastKnownBalanceRial: Long?,
    val lastKnownBalanceAt: Long?,
    val archived: Boolean,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val kind: CategoryKind,
    val parentId: String?,
    val iconKey: String,
    val colorArgb: Long,
    val archived: Boolean,
    val sortOrder: Int,
    val budgetRial: Long,
)

@Entity(tableName = "counterparties")
data class CounterpartyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: CounterpartyKind,
    val note: String?,
    val archived: Boolean,
)

@Entity(
    tableName = "transactions",
    indices = [Index("occurredAt"), Index("accountId"), Index("categoryId"), Index("deletedAt"), Index("smsRawId")],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val amountRial: Long,
    val feeRial: Long,
    val direction: TxDirection,
    val occurredAt: Long,
    val accountId: String?,
    val toAccountId: String?,
    val categoryId: String?,
    val reason: String?,
    val reasonStatus: ReasonStatus,
    val source: TxSource,
    val confidence: Double,
    val smsRawId: String?,
    val billId: String?,
    val obligationId: String?,
    val creditId: String?,
    val recurringId: String?,
    val counterpartyId: String?,
    val merchant: String?,
    val note: String?,
    val tagsJson: String,
    val receiptUri: String?,
    val balanceAfterRial: Long?,
    val reviewFlagsJson: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
)

@Entity(tableName = "transaction_splits", indices = [Index("transactionId")])
data class TransactionSplitEntity(
    @PrimaryKey val id: String,
    val transactionId: String,
    val categoryId: String,
    val amountRial: Long,
    val note: String?,
)

@Entity(tableName = "bills", indices = [Index("billKey"), Index("status"), Index("dueDate")])
data class BillEntity(
    @PrimaryKey val id: String,
    val billKey: String,
    val type: BillType,
    val issuer: String?,
    val subscriberName: String?,
    val subscriptionNo: String?,
    val billIdentity: String?,
    val paymentIdentity: String?,
    val amountRial: Long,
    val periodAmountRial: Long?,
    val previousDebtRial: Long,
    val dueDate: String?,
    val issuedAt: Long?,
    val usageAmount: Double?,
    val usageUnit: String?,
    val periodFrom: String?,
    val periodTo: String?,
    val status: BillStatus,
    val paidAt: Long?,
    val paidAmountRial: Long?,
    val paidTransactionId: String?,
    val smsRawId: String?,
    val note: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "recurring_rules")
data class RecurringRuleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val direction: TxDirection,
    val amountRial: Long?,
    val amountToleranceRial: Long,
    val expectedDay: Int,
    val windowDays: Int,
    val accountId: String?,
    val categoryId: String?,
    val counterpartyId: String?,
    val active: Boolean,
    val createdAt: Long,
)

@Entity(tableName = "recurring_occurrences", indices = [Index("ruleId"), Index("periodKey")])
data class RecurringOccurrenceEntity(
    @PrimaryKey val id: String,
    val ruleId: String,
    val periodKey: String,
    val expectedDate: String,
    val status: OccurrenceStatus,
    val settledAt: Long?,
    val transactionId: String?,
    val daysLate: Int,
    val amountRial: Long?,
)

@Entity(tableName = "obligations")
data class ObligationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val kind: ObligationKind,
    val counterpartyId: String?,
    val personName: String?,
    val totalRial: Long,
    val paidRial: Long,
    val dueDate: String?,
    val installmentCount: Int,
    val reminderDaysBefore: Int,
    val settled: Boolean,
    val note: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "credits", indices = [Index("status")])
data class CreditEntity(
    @PrimaryKey val id: String,
    val type: CreditType,
    val title: String,
    val initialRial: Long,
    val remainingRial: Long,
    val expiresAt: Long?,
    val expiresJalali: String?,
    val source: TxSource,
    val status: CreditStatus,
    val smsRawId: String?,
    val note: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "reminders", indices = [Index("triggerAt"), Index("done")])
data class ReminderEntity(
    @PrimaryKey val id: String,
    val type: ReminderType,
    val title: String,
    val body: String?,
    val triggerAt: Long,
    val relatedId: String?,
    val payloadJson: String?,
    val done: Boolean,
    val snoozedUntil: Long?,
    val createdAt: Long,
)

@Entity(tableName = "packages", indices = [Index("expiresAt")])
data class PackageEntity(
    @PrimaryKey val id: String,
    val operatorLabel: String?,
    val packageName: String,
    val volumeLabel: String?,
    val bonusLabel: String?,
    val expiresAt: Long?,
    val renewAskedAt: Long?,
    val renewed: Boolean?,
    val smsRawId: String?,
    val createdAt: Long,
)

@Entity(tableName = "sms_raw", indices = [Index(value = ["dedupKey"], unique = true), Index("address")])
data class SmsRawEntity(
    @PrimaryKey val id: String,
    val address: String,
    val body: String,
    val receivedAt: Long,
    val subscriptionId: Int?,
    val senderLabel: String?,
    val dedupKey: String,
    val processed: Boolean,
    val ignored: Boolean,
    val bodyPurged: Boolean,
    val createdAt: Long,
)

@Entity(tableName = "parse_results", indices = [Index("smsRawId"), Index("needsReview")])
data class ParseResultEntity(
    @PrimaryKey val id: String,
    val smsRawId: String,
    val messageType: MessageType,
    val confidence: Double,
    val extractionJson: String,
    val needsReview: Boolean,
    val reviewReasonsJson: String,
    val reviewedAt: Long?,
    val templateId: String?,
    val createdAt: Long,
)

/**
 * A review item joined with its raw SMS so the review screen can always show the
 * original message text — even when the SMS is older than the "recent" window the
 * UI otherwise loads. `smsBody` is null only if the raw row was pruned.
 */
data class ReviewItemProjection(
    @Embedded val parse: ParseResultEntity,
    val smsBody: String?,
    val smsAddress: String?,
    val smsReceivedAt: Long?,
)


@Entity(tableName = "sms_sources")
data class SourceEntity(
    @PrimaryKey val address: String,
    val label: String?,
    val issuerLabel: String?,
    val enabled: Boolean,
    val messageCount: Int,
    val lastSeenAt: Long?,
    val suggestedType: MessageType?,
    val suggestionConfidence: Double,
    val userDecided: Boolean,
)

@Entity(tableName = "template_rules")
data class TemplateRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val issuerLabel: String?,
    val messageType: MessageType,
    val priority: Int,
    val enabled: Boolean,
    val origin: TemplateOrigin,
    val bodyPattern: String,
    val fieldGroupsJson: String,
    val sampleText: String?,
    val hitCount: Int,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "learned_rules")
data class LearnedRuleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val kind: String,
    val matchValue: String,
    val minAmountRial: Long?,
    val maxAmountRial: Long?,
    val categoryId: String?,
    val counterpartyId: String?,
    val reasonTemplate: String?,
    val hits: Int,
    val enabled: Boolean,
    val createdAt: Long,
)

@Entity(tableName = "audit_log", indices = [Index("entity"), Index("at")])
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val at: Long,
    val entity: String,
    val entityId: String,
    val action: AuditAction,
    val detail: String,
)

@Entity(tableName = "entry_templates")
data class EntryTemplateEntity(
    @PrimaryKey val id: String,
    val title: String,
    val amountRial: Long?,
    val categoryId: String?,
    val direction: TxDirection,
    val accountId: String?,
    val reason: String?,
    val useCount: Int,
)
