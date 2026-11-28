package ir.daftar.core.model

import java.time.Instant

/** A money container owned by the user (bank account, cash box, wallet, credit line). */
data class Account(
    val id: String,
    val title: String,
    val kind: AccountKind = AccountKind.BANK,
    /** Last 4-5 digits of the card/account, as they appear in SMS ("93000", "55003"). */
    val digitsHint: String? = null,
    /** Free-text issuer label chosen by the user ("ملی", "صادرات"). Never hardcoded. */
    val issuerLabel: String? = null,
    val openingBalanceRial: Long = 0,
    val lastKnownBalanceRial: Long? = null,
    val lastKnownBalanceAt: Instant? = null,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
)

/**
 * One movement of money. Amounts are always Long rials; [feeRial] is stored
 * separately so "انتقال+کارمزد" can be inspected and reported apart from the
 * principal.
 */
data class Transaction(
    val id: String,
    val amountRial: Long,
    val feeRial: Long = 0,
    val direction: TxDirection,
    val occurredAt: Instant,
    val accountId: String? = null,
    /** Destination account for TRANSFER rows between the user's own accounts. */
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val reason: String? = null,
    val reasonStatus: ReasonStatus = ReasonStatus.NEEDS_REASON,
    val source: TxSource = TxSource.SMS,
    val confidence: Double = 1.0,
    val smsRawId: String? = null,
    val billId: String? = null,
    val obligationId: String? = null,
    val creditId: String? = null,
    val recurringId: String? = null,
    val counterpartyId: String? = null,
    val merchant: String? = null,
    val note: String? = null,
    val tags: List<String> = emptyList(),
    val receiptUri: String? = null,
    /** Balance reported by the bank after this transaction, when the SMS carried it. */
    val balanceAfterRial: Long? = null,
    /** Machine-readable reasons a human should look at this row. */
    val reviewFlags: List<String> = emptyList(),
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
    val deletedAt: Instant? = null,
) {
    /** Total money that actually left the account (principal + fee). */
    val totalOutRial: Long get() = if (direction.isSpending) amountRial + feeRial else amountRial

    val isNeutralForReports: Boolean get() = direction == TxDirection.TRANSFER
}

/** Splitting one receipt into several categories (e.g. grocery = food + hygiene). */
data class TransactionSplit(
    val id: String,
    val transactionId: String,
    val categoryId: String,
    val amountRial: Long,
    val note: String? = null,
)

data class Category(
    val id: String,
    val title: String,
    val kind: CategoryKind = CategoryKind.EXPENSE,
    val parentId: String? = null,
    val iconKey: String = "tag",
    val colorArgb: Long = 0xFF6B8E7B,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
    /** Monthly budget ceiling in rials, 0 = none. */
    val budgetRial: Long = 0,
)

data class Counterparty(
    val id: String,
    val name: String,
    val kind: CounterpartyKind = CounterpartyKind.PERSON,
    val note: String? = null,
    val archived: Boolean = false,
)

/** Raw SMS text, kept only for enabled senders and optionally purged after N days. */
data class SmsRaw(
    val id: String,
    val address: String,
    val body: String,
    val receivedAt: Instant,
    val subscriptionId: Int? = null,
    /** Sender label the user attached ("بانک ملی", "برق تهران"). */
    val senderLabel: String? = null,
    val processed: Boolean = false,
    val ignored: Boolean = false,
    val createdAt: Instant = Instant.EPOCH,
)

/** A configured sender: only senders enabled here are parsed or stored. */
data class SmsSourceSetting(
    val address: String,
    val label: String? = null,
    val issuerLabel: String? = null,
    val enabled: Boolean = false,
    val messageCount: Int = 0,
    val lastSeenAt: Instant? = null,
    /** Set when the app guessed this sender is a bank/bill/operator sender. */
    val suggestedType: MessageType? = null,
    val suggestionConfidence: Double = 0.0,
    val userDecided: Boolean = false,
)

/** Parser output for one SMS, stored for auditing and re-processing. */
data class ParseResultRecord(
    val id: String,
    val smsRawId: String,
    val messageType: MessageType,
    val confidence: Double,
    val extractionJson: String,
    val needsReview: Boolean = false,
    val reviewReasons: List<String> = emptyList(),
    val reviewedAt: Instant? = null,
    val templateId: String? = null,
    val createdAt: Instant = Instant.EPOCH,
)

/**
 * A review-queue entry together with the original SMS text, so the review screen
 * can always show the message that produced it.
 */
data class ReviewItem(
    val parseId: String,
    val smsRawId: String,
    val messageType: MessageType,
    val confidence: Double,
    val reviewReasons: List<String>,
    val extractionJson: String,
    val smsBody: String?,
    val smsAddress: String?,
    val smsReceivedAt: Instant?,
    val createdAt: Instant = Instant.EPOCH,
)

/** A regex template for one issuer; editable inside the app. */
data class TemplateRule(
    val id: String,
    val name: String,
    val issuerLabel: String? = null,
    val messageType: MessageType,
    val priority: Int = 100,
    val enabled: Boolean = true,
    val origin: TemplateOrigin = TemplateOrigin.BUILT_IN,
    /** Java regex matched against the normalized SMS body. */
    val bodyPattern: String,
    /** Named group -> field name; group names become extraction fields. */
    val fieldGroups: Map<String, String> = emptyMap(),
    val sampleText: String? = null,
    val hitCount: Int = 0,
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
)

/** A rule learned from a user correction. */
data class LearnedRule(
    val id: String,
    val title: String,
    /** merchant_exact | merchant_contains | amount_range | amount_range_time | category_override */
    val kind: String,
    val matchValue: String,
    /** Lower/upper bounds for amount based rules (rials). */
    val minAmountRial: Long? = null,
    val maxAmountRial: Long? = null,
    val categoryId: String? = null,
    val counterpartyId: String? = null,
    val reasonTemplate: String? = null,
    val hits: Int = 0,
    val enabled: Boolean = true,
    val createdAt: Instant = Instant.EPOCH,
)

data class AuditLogEntry(
    val id: String,
    val at: Instant,
    val entity: String,
    val entityId: String,
    val action: AuditAction,
    val detail: String,
)

/** Single-row user preferences table, mirrored into DataStore for fast reads. */
data class AppPreferences(
    val onboardingDone: Boolean = false,
    val currency: CurrencyUnit = CurrencyUnit.RIAL,
    val persianDigits: Boolean = true,
    val calendar: String = "jalali",
    val darkTheme: String = "system",              // system | light | dark
    val advancedMode: Boolean = false,
    val hideAmounts: Boolean = false,
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val pinHash: String? = null,
    val rawSmsRetentionDays: Int = 0,              // 0 = keep
    val autoSenderDetection: Boolean = true,
    val cloudAiEnabled: Boolean = false,
    val cloudAiConsentAt: Instant? = null,
    val onDeviceModelEnabled: Boolean = false,
    val onDeviceModelName: String = "",
    val quietHoursEnabled: Boolean = false,
    val quietStartMinute: Int = 23 * 60,
    val quietEndMinute: Int = 7 * 60,
    val reasonReminderAfterHours: Int = 24,
    val dailyDigestAfterHours: Int = 72,
    val notificationChannelsJson: String = "{}",
    val lastBackupAt: Instant? = null,
    val nudgeStreakDays: Int = 0,
    val lastZeroNeedsReasonAt: Instant? = null,
)
