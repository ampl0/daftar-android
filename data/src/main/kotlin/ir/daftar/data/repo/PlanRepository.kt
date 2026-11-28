package ir.daftar.data.repo

import ir.daftar.core.model.AuditAction
import ir.daftar.core.model.Bill
import ir.daftar.core.model.BillStatus
import ir.daftar.core.model.Credit
import ir.daftar.core.model.CreditStatus
import ir.daftar.core.model.EntryTemplate
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.Obligation
import ir.daftar.core.model.OccurrenceStatus
import ir.daftar.core.model.PackageEntitlement
import ir.daftar.core.model.RecurringOccurrence
import ir.daftar.core.model.RecurringRule
import ir.daftar.core.model.Reminder
import ir.daftar.core.model.ReminderType
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.TxSource
import ir.daftar.core.model.Zones
import ir.daftar.data.db.DaftarDatabase
import ir.daftar.data.db.SeedData
import ir.daftar.data.db.toEntity
import ir.daftar.data.db.toModel
import ir.daftar.rules.RecurringEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId

class PlanRepository(
    private val db: DaftarDatabase,
    private val ledger: LedgerRepository,
    private val zone: ZoneId = Zones.IRAN,
) {

    private val recurring = RecurringEngine(zone)

    val bills: Flow<List<Bill>> = db.billDao().observeAll().map { list -> list.map { it.toModel() } }
    val rules: Flow<List<RecurringRule>> = db.planDao().observeRules().map { list -> list.map { it.toModel() } }
    val occurrences: Flow<List<RecurringOccurrence>> =
        db.planDao().observeOccurrences().map { list -> list.map { it.toModel() } }
    val obligations: Flow<List<Obligation>> =
        db.planDao().observeObligations().map { list -> list.map { it.toModel() } }
    val credits: Flow<List<Credit>> = db.planDao().observeCredits().map { list -> list.map { it.toModel() } }
    val reminders: Flow<List<Reminder>> = db.planDao().observeReminders().map { list -> list.map { it.toModel() } }
    val packages: Flow<List<PackageEntitlement>> =
        db.planDao().observePackages().map { list -> list.map { it.toModel() } }
    val entryTemplates: Flow<List<EntryTemplate>> =
        db.planDao().observeEntryTemplates().map { list -> list.map { it.toModel() } }

    suspend fun allBills(): List<Bill> = db.billDao().getAll().map { it.toModel() }
    suspend fun allCredits(): List<Credit> = db.planDao().activeCredits().map { it.toModel() }
    suspend fun allObligations(): List<Obligation> = db.planDao().openObligations().map { it.toModel() }
    suspend fun allRules(): List<RecurringRule> = db.planDao().activeRules().map { it.toModel() }
    suspend fun allOccurrences(): List<RecurringOccurrence> =
        db.planDao().getAllOccurrences().map { it.toModel() }

    suspend fun saveBill(bill: Bill, key: String) {
        val existing = db.billDao().byKey(key)
        val merged = if (existing != null && existing.id != bill.id) {
            bill.copy(id = existing.id, paidAmountRial = existing.paidAmountRial ?: bill.paidAmountRial)
        } else {
            bill
        }
        db.billDao().upsert(merged.toEntity(key))
        ledger.audit("bill", merged.id, AuditAction.UPDATE, key)
    }

    suspend fun billByKey(key: String): Bill? = db.billDao().byKey(key)?.toModel()

    suspend fun deleteBill(billId: String) {
        db.billDao().delete(billId)
        ledger.audit("bill", billId, AuditAction.DELETE, "")
    }

    suspend fun billById(id: String): Bill? = db.billDao().byId(id)?.toModel()

    suspend fun markBillPaid(
        billId: String,
        paidAt: Instant,
        amountRial: Long?,
        transactionId: String?,
    ) {
        val current = db.billDao().byId(billId)?.toModel() ?: return
        val updated = current.copy(
            status = BillStatus.PAID,
            paidAt = paidAt,
            paidAmountRial = amountRial ?: current.amountRial,
            paidTransactionId = transactionId ?: current.paidTransactionId,
            updatedAt = Instant.now(),
        )
        db.billDao().upsert(updated.toEntity(billKeyOf(current)))
        ledger.audit("bill", billId, AuditAction.UPDATE, "paid")
    }

    suspend fun addBillPayment(
        billId: String,
        paidAt: Instant,
        amountRial: Long?,
        transactionId: String?,
    ) = markBillPaid(billId, paidAt, amountRial, transactionId)

    /** Marks bills overdue once their due date has passed. */
    suspend fun refreshBillStatuses(today: JalaliDate = JalaliDate.today(zone)) {
        val todayIso = today.toLocalDate().toString()
        for (bill in db.billDao().getAll()) {
            if (bill.status == BillStatus.PAID) continue
            val due = bill.dueDate ?: continue
            if (due < todayIso) {
                db.billDao().upsert(bill.copy(status = BillStatus.OVERDUE, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    fun billKeyOf(bill: Bill): String = ir.daftar.parser.Dedup.billKey(
        billIdentity = bill.billIdentity,
        type = bill.type,
        issuer = bill.issuer,
        subscriptionNo = bill.subscriptionNo,
        dueDate = bill.dueDate?.toString(),
        amountRial = bill.amountRial,
    )

    suspend fun saveRule(rule: RecurringRule) {
        db.planDao().upsertRule(rule.toEntity())
        ledger.audit("recurring", rule.id, AuditAction.UPDATE, rule.title)
    }

    suspend fun deleteRule(ruleId: String) {
        db.planDao().deleteRule(ruleId)
        ledger.audit("recurring", ruleId, AuditAction.DELETE, "")
    }

    /**
     * Recomputes the occurrences of every rule from the ledger and persists them.
     * A late payment settles the older period and records the delay.
     */
    suspend fun evaluateRecurring(
        transactions: List<Transaction>,
        today: JalaliDate = JalaliDate.today(zone),
    ): List<RecurringOccurrence> {
        val all = mutableListOf<RecurringOccurrence>()
        for (rule in db.planDao().activeRules().map { it.toModel() }) {
            val linked = db.planDao().occurrencesForRule(rule.id)
                .mapNotNull { it.transactionId }
                .toSet()
            val result = recurring.evaluate(rule, today, transactions, linked)
            db.planDao().upsertOccurrences(result.map { it.toEntity() })
            all += result
        }
        return all
    }

    suspend fun occurrencesFor(ruleId: String): List<RecurringOccurrence> =
        db.planDao().occurrencesForRule(ruleId).map { it.toModel() }

    suspend fun markOccurrence(
        occurrenceId: String,
        status: OccurrenceStatus,
        settledAt: Instant? = null,
        amountRial: Long? = null,
    ) {
        val current = db.planDao().occurrenceById(occurrenceId)?.toModel() ?: return
        db.planDao().upsertOccurrences(
            listOf(
                current.copy(
                    status = status,
                    settledAt = settledAt ?: current.settledAt,
                    amountRial = amountRial ?: current.amountRial,
                ).toEntity()
            )
        )
        ledger.audit("recurring", current.ruleId, AuditAction.UPDATE, "occurrence:${status.name}")
    }

    suspend fun saveOccurrence(occurrence: RecurringOccurrence) {
        db.planDao().upsertOccurrences(listOf(occurrence.toEntity()))
    }

    /** Records a manual settlement of a missing month, e.g. "گرفتم" from a notification. */
    suspend fun createOccurrenceTransaction(
        rule: RecurringRule,
        occurrence: RecurringOccurrence,
        amountRial: Long,
        accountId: String?,
        categoryId: String?,
        daysLate: Int,
    ): Transaction {
        val tx = Transaction(
            id = "tx-r-${System.currentTimeMillis()}",
            amountRial = amountRial,
            direction = rule.direction,
            occurredAt = Instant.now(),
            accountId = accountId,
            categoryId = categoryId,
            reason = rule.title,
            reasonStatus = ir.daftar.core.model.ReasonStatus.CONFIRMED,
            source = TxSource.RECURRING,
            recurringId = rule.id,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
        )
        ledger.addTransaction(tx, "recurring:${rule.id}")
        saveOccurrence(
            occurrence.copy(
                status = if (rule.direction == TxDirection.INCOME) OccurrenceStatus.PAID_LATE else OccurrenceStatus.PAID_LATE,
                settledAt = Instant.now(),
                transactionId = tx.id,
                daysLate = daysLate,
                amountRial = amountRial,
            )
        )
        return tx
    }

    suspend fun saveCredit(credit: Credit) {
        db.planDao().upsertCredit(credit.toEntity())
        ledger.audit("credit", credit.id, AuditAction.UPDATE, credit.title)
    }

    suspend fun deleteCredit(creditId: String) {
        db.planDao().deleteCredit(creditId)
        ledger.audit("credit", creditId, AuditAction.DELETE, "")
    }

    suspend fun spendCredit(creditId: String, amountRial: Long, categoryId: String?, note: String?): Boolean {
        val current = db.planDao().creditById(creditId)?.toModel() ?: return false
        if (amountRial <= 0 || current.remainingRial <= 0) return false
        val spent = Math.min(amountRial, current.remainingRial)
        val remaining = current.remainingRial - spent
        db.planDao().upsertCredit(
            current.copy(
                remainingRial = remaining,
                status = if (remaining == 0L) CreditStatus.SPENT else CreditStatus.ACTIVE,
                updatedAt = Instant.now(),
            ).toEntity()
        )
        ledger.addTransaction(
            Transaction(
                id = "tx-credit-${System.currentTimeMillis()}",
                amountRial = spent,
                direction = TxDirection.EXPENSE,
                occurredAt = Instant.now(),
                categoryId = categoryId,
                reason = "خرید از ${current.title}",
                reasonStatus = ir.daftar.core.model.ReasonStatus.CONFIRMED,
                source = TxSource.CREDIT,
                creditId = creditId,
                note = note,
                createdAt = Instant.now(),
                updatedAt = Instant.now(),
            ),
            "credit spend",
        )
        return true
    }

    suspend fun saveObligation(obligation: Obligation) {
        db.planDao().upsertObligation(obligation.toEntity())
        ledger.audit("obligation", obligation.id, AuditAction.UPDATE, obligation.title)
    }

    suspend fun deleteObligation(obligationId: String) {
        db.planDao().deleteObligation(obligationId)
        ledger.audit("obligation", obligationId, AuditAction.DELETE, "")
    }

    suspend fun payObligation(obligationId: String, amountRial: Long, accountId: String?) {
        val current = db.planDao().openObligations().firstOrNull { it.id == obligationId }?.toModel() ?: return
        val paid = Math.min(amountRial, current.remainingRial)
        val updated = current.copy(
            paidRial = current.paidRial + paid,
            settled = current.paidRial + paid >= current.totalRial,
            updatedAt = Instant.now(),
        )
        db.planDao().upsertObligation(updated.toEntity())
        ledger.addTransaction(
            Transaction(
                id = "tx-obl-${System.currentTimeMillis()}",
                amountRial = paid,
                direction = if (current.kind == ir.daftar.core.model.ObligationKind.DEBT_OWED_TO_ME) {
                    TxDirection.INCOME
                } else {
                    TxDirection.EXPENSE
                },
                occurredAt = Instant.now(),
                accountId = accountId,
                categoryId = SeedData.CAT_DEBT,
                reason = current.title,
                reasonStatus = ir.daftar.core.model.ReasonStatus.CONFIRMED,
                source = TxSource.MANUAL,
                obligationId = obligationId,
                createdAt = Instant.now(),
                updatedAt = Instant.now(),
            ),
            "obligation payment",
        )
    }

    suspend fun saveReminder(reminder: Reminder) {
        db.planDao().upsertReminder(reminder.toEntity())
    }

    suspend fun markReminderDone(id: String) = db.planDao().markReminderDone(id)

    suspend fun dueReminders(until: Instant): List<Reminder> =
        db.planDao().dueReminders(until.toEpochMilli()).map { it.toModel() }

    suspend fun savePackage(pkg: PackageEntitlement) {
        db.planDao().upsertPackage(pkg.toEntity())
    }

    suspend fun saveEntryTemplate(template: EntryTemplate) {
        db.planDao().upsertEntryTemplate(template.toEntity())
    }

    /** Reminder for a package expiring, one day before and on the day. */
    suspend fun schedulePackageReminders(pkg: PackageEntitlement) {
        val expiry = pkg.expiresAt ?: return
        val dayBefore = expiry.minusSeconds(24 * 3600)
        saveReminder(
            Reminder(
                id = "rem-pkg-${pkg.id}-d1",
                type = ReminderType.PACKAGE_EXPIRY,
                title = "بسته ${pkg.packageName} فردا تمام می‌شود",
                body = "تمدید کردی؟",
                triggerAt = dayBefore,
                relatedId = pkg.id,
                createdAt = Instant.now(),
            )
        )
    }

    suspend fun scheduleCreditReminders(credit: Credit) {
        val expiry = credit.expiresAt ?: return
        for (days in listOf(7, 3, 1)) {
            saveReminder(
                Reminder(
                    id = "rem-credit-${credit.id}-$days",
                    type = ReminderType.CREDIT_EXPIRY,
                    title = "${credit.title} تا $days روز دیگر منقضی می‌شود",
                    body = "خرید کردی؟",
                    triggerAt = expiry.minusSeconds(days * 24L * 3600),
                    relatedId = credit.id,
                    createdAt = Instant.now(),
                )
            )
        }
    }
}
