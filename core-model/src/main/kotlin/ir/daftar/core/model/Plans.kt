package ir.daftar.core.model

import java.time.Instant
import java.time.LocalDate

/** A utility bill (water / gas / electricity / telecom / municipality). */
data class Bill(
    val id: String,
    val type: BillType,
    /** Company / city label, e.g. "برق تهران". */
    val issuer: String? = null,
    val subscriberName: String? = null,
    /** شماره اشتراک / پرونده */
    val subscriptionNo: String? = null,
    /** شناسه قبض — the unique key used to match later payments. */
    val billIdentity: String? = null,
    /** شناسه پرداخت */
    val paymentIdentity: String? = null,
    /** Amount that actually has to be paid (برق: مبلغ قابل پرداخت). */
    val amountRial: Long,
    /** For electricity: the period amount separate from the payable amount. */
    val periodAmountRial: Long? = null,
    val previousDebtRial: Long = 0,
    val dueDate: LocalDate? = null,
    val issuedAt: Instant? = null,
    val usageAmount: Double? = null,
    val usageUnit: String? = null,
    val periodFrom: LocalDate? = null,
    val periodTo: LocalDate? = null,
    val status: BillStatus = BillStatus.UNPAID,
    val paidAt: Instant? = null,
    val paidAmountRial: Long? = null,
    val paidTransactionId: String? = null,
    val smsRawId: String? = null,
    val note: String? = null,
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
) {
    val remainingRial: Long get() = (amountRial - (paidAmountRial ?: 0L)).coerceAtLeast(0L)
}

/** User-defined recurring expectation: salary, rent, instalment, ... */
data class RecurringRule(
    val id: String,
    val title: String,
    val direction: TxDirection,
    val amountRial: Long? = null,
    val amountToleranceRial: Long = 200_000,
    /** 1..31 Jalali day of month the money is expected. */
    val expectedDay: Int = 1,
    val windowDays: Int = 3,
    val accountId: String? = null,
    val categoryId: String? = null,
    val counterpartyId: String? = null,
    val active: Boolean = true,
    val createdAt: Instant = Instant.EPOCH,
)

/** One month of a recurring rule: expected -> received/paid, or late/missed. */
data class RecurringOccurrence(
    val id: String,
    val ruleId: String,
    /** "1405-08" */
    val periodKey: String,
    val expectedDate: LocalDate,
    val status: OccurrenceStatus = OccurrenceStatus.EXPECTED,
    val settledAt: Instant? = null,
    val transactionId: String? = null,
    val daysLate: Int = 0,
    val amountRial: Long? = null,
)

/** A debt, a receivable, or an instalment plan. */
data class Obligation(
    val id: String,
    val title: String,
    val kind: ObligationKind,
    val counterpartyId: String? = null,
    val personName: String? = null,
    val totalRial: Long,
    val paidRial: Long = 0,
    val dueDate: LocalDate? = null,
    val installmentCount: Int = 1,
    val reminderDaysBefore: Int = 3,
    val settled: Boolean = false,
    val note: String? = null,
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
) {
    val remainingRial: Long get() = (totalRial - paidRial).coerceAtLeast(0)
}

/** A credit with an expiry: کالابرگ، یارانه، شارژ هدیه. */
data class Credit(
    val id: String,
    val type: CreditType,
    val title: String,
    val initialRial: Long,
    val remainingRial: Long,
    val expiresAt: Instant? = null,
    val expiresJalali: JalaliDate? = null,
    val source: TxSource = TxSource.MANUAL,
    val status: CreditStatus = CreditStatus.ACTIVE,
    val smsRawId: String? = null,
    val note: String? = null,
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
)

data class Reminder(
    val id: String,
    val type: ReminderType,
    val title: String,
    val body: String? = null,
    val triggerAt: Instant,
    val relatedId: String? = null,
    val payloadJson: String? = null,
    val done: Boolean = false,
    val snoozedUntil: Instant? = null,
    val createdAt: Instant = Instant.EPOCH,
)

/** A saved manual-entry shortcut (template) for the 3-second entry flow. */
data class EntryTemplate(
    val id: String,
    val title: String,
    val amountRial: Long? = null,
    val categoryId: String? = null,
    val direction: TxDirection = TxDirection.EXPENSE,
    val accountId: String? = null,
    val reason: String? = null,
    val useCount: Int = 0,
)

/** A package/bundle whose expiry we track (internet packages, gift charge). */
data class PackageEntitlement(
    val id: String,
    val operatorLabel: String? = null,
    val packageName: String,
    val volumeLabel: String? = null,
    val bonusLabel: String? = null,
    val expiresAt: Instant? = null,
    val renewAskedAt: Instant? = null,
    val renewed: Boolean? = null,
    val smsRawId: String? = null,
    val createdAt: Instant = Instant.EPOCH,
)
