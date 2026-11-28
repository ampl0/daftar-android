package ir.daftar.data.repo

import ir.daftar.core.model.Account
import ir.daftar.core.model.AccountKind
import ir.daftar.core.model.AuditAction
import ir.daftar.core.model.Category
import ir.daftar.core.model.CategoryKind
import ir.daftar.core.model.Counterparty
import ir.daftar.core.model.ReasonStatus
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TransactionSplit
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.TxSource
import ir.daftar.core.model.Zones
import ir.daftar.data.db.DaftarDatabase
import ir.daftar.data.db.SeedData
import ir.daftar.data.db.toEntity
import ir.daftar.data.db.toModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId

/** Every read and write of money goes through here, and every write is audited. */
class LedgerRepository(
    private val db: DaftarDatabase,
    private val zone: ZoneId = Zones.IRAN,
) {

    val accounts: Flow<List<Account>> = db.accountDao().observeAll().map { list -> list.map { it.toModel() } }
    val categories: Flow<List<Category>> = db.categoryDao().observeAll().map { list -> list.map { it.toModel() } }
    val counterparties: Flow<List<Counterparty>> =
        db.counterpartyDao().observeAll().map { list -> list.map { it.toModel() } }
    val transactions: Flow<List<Transaction>> =
        db.transactionDao().observeAll().map { list -> list.map { it.toModel() } }
    val needsReason: Flow<List<Transaction>> =
        db.transactionDao().observeNeedsReason().map { list -> list.map { it.toModel() } }
    val needsReasonCount: Flow<Int> = db.transactionDao().observeNeedsReasonCount()

    suspend fun ensureSeeded() {
        if (db.categoryDao().count() == 0) {
            SeedData.categories.forEach { db.categoryDao().upsert(it.toEntity()) }
        }
        val accounts = db.accountDao().getAll()
        if (accounts.none { it.kind == AccountKind.CASH }) {
            val cash = Account(
                id = "acc-cash",
                title = "نقدی",
                kind = AccountKind.CASH,
                createdAt = Instant.now(),
                updatedAt = Instant.now(),
                sortOrder = 100,
            )
            db.accountDao().upsert(cash.toEntity())
        }
    }

    suspend fun allAccounts(): List<Account> = db.accountDao().getAll().map { it.toModel() }
    suspend fun allCategories(): List<Category> = db.categoryDao().getAll().map { it.toModel() }
    suspend fun allTransactions(): List<Transaction> = db.transactionDao().getAll().map { it.toModel() }
    suspend fun allCounterparties(): List<Counterparty> = db.counterpartyDao().getAll().map { it.toModel() }

    suspend fun transactionById(id: String): Transaction? = db.transactionDao().byId(id)?.toModel()

    suspend fun saveAccount(account: Account) {
        db.accountDao().upsert(account.toEntity())
        audit("account", account.id, AuditAction.UPDATE, account.title)
    }

    suspend fun deleteAccount(accountId: String) {
        db.accountDao().delete(accountId)
        audit("account", accountId, AuditAction.DELETE, "")
    }

    suspend fun saveCategory(category: Category) {
        db.categoryDao().upsert(category.toEntity())
        audit("category", category.id, AuditAction.UPDATE, category.title)
    }

    /** Creates a user-defined category and returns it. Ids are stable and auditable. */
    suspend fun addCategory(
        title: String,
        kind: ir.daftar.core.model.CategoryKind,
        colorArgb: Long,
        budgetRial: Long = 0,
    ): Category {
        val existing = allCategories().maxOfOrNull { it.sortOrder } ?: 0
        val category = Category(
            id = "cat-user-${System.currentTimeMillis()}",
            title = title.trim(),
            kind = kind,
            colorArgb = colorArgb,
            budgetRial = budgetRial,
            sortOrder = existing + 1,
            archived = false,
        )
        saveCategory(category)
        return category
    }

    /** Renames/recolours an existing category. */
    suspend fun updateCategory(id: String, title: String, kind: CategoryKind, colorArgb: Long, budgetRial: Long) {
        val existing = db.categoryDao().byId(id)?.toModel() ?: return
        saveCategory(existing.copy(title = title.trim().ifBlank { existing.title }, kind = kind, colorArgb = colorArgb, budgetRial = budgetRial))
    }

    /** Archives (hides) a category; transactions keep their reference. */
    suspend fun archiveCategory(id: String) {
        db.categoryDao().archive(id)
        audit("category", id, AuditAction.DELETE, "archive")
    }

    suspend fun saveCounterparty(counterparty: Counterparty) {
        db.counterpartyDao().upsert(counterparty.toEntity())
    }

    /** Finds the account a bank SMS belongs to; creates a placeholder on first sight. */
    suspend fun ensureAccountFor(digits: String?, issuer: String?): Account? {
        if (digits.isNullOrBlank()) return null
        val existing = db.accountDao().byDigits(digits)
        // Last digits alone are not an identity: two different banks can both end in
        // 93000. Prefer an exact issuer match, adopt an unlabeled placeholder, and only
        // fall back to "any" when the SMS itself does not name a bank.
        val match = existing.firstOrNull { issuer != null && it.issuerLabel == issuer }
            ?: existing.firstOrNull { it.issuerLabel == null }
            ?: existing.firstOrNull().takeIf { issuer == null }
        if (match != null) return match.toModel()

        val account = Account(
            // Deterministic id: two concurrent SMS for a brand-new account no longer
            // create two placeholder rows with random ids.
            id = "acc-$digits-${(issuer ?: "unknown").hashCode()}",
            title = "حساب ${ir.daftar.core.model.Digits.toPersian(digits)}",
            kind = AccountKind.BANK,
            digitsHint = digits,
            issuerLabel = issuer,
            sortOrder = 10,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
        )
        db.accountDao().upsert(account.toEntity())
        audit("account", account.id, AuditAction.CREATE, "auto: $digits")
        return account
    }

    suspend fun updateAccountBalance(accountId: String, balanceRial: Long, at: Instant) {
        db.accountDao().updateBalance(accountId, balanceRial, at.toEpochMilli())
    }

    suspend fun addTransaction(tx: Transaction, auditDetail: String = ""): Transaction {
        db.transactionDao().upsert(tx.toEntity())
        audit("transaction", tx.id, AuditAction.CREATE, auditDetail.ifBlank { tx.reason ?: tx.direction.name })
        return tx
    }

    suspend fun updateTransaction(tx: Transaction, auditDetail: String = ""): Transaction {
        db.transactionDao().upsert(tx.copy(updatedAt = Instant.now()).toEntity())
        audit("transaction", tx.id, AuditAction.UPDATE, auditDetail)
        return tx
    }

    suspend fun softDelete(transactionId: String) {
        db.transactionDao().softDelete(transactionId, System.currentTimeMillis())
        audit("transaction", transactionId, AuditAction.DELETE, "")
    }

    /** Undo a soft-delete. */
    suspend fun restore(transactionId: String) {
        db.transactionDao().restore(transactionId, System.currentTimeMillis())
        audit("transaction", transactionId, AuditAction.UPDATE, "restore")
    }

    /** Edits the user-correctable fields of a transaction without touching identity. */
    suspend fun editTransaction(
        transactionId: String,
        amountRial: Long,
        direction: TxDirection,
        occurredAt: Instant,
        accountId: String?,
        categoryId: String?,
        reason: String?,
        merchant: String?,
        note: String?,
    ): Transaction? {
        val current = db.transactionDao().byId(transactionId)?.toModel() ?: return null
        val effectiveReason = reason?.trim()?.takeIf { it.isNotEmpty() }
        val updated = current.copy(
            amountRial = amountRial,
            direction = direction,
            occurredAt = occurredAt,
            accountId = accountId,
            categoryId = categoryId,
            reason = effectiveReason ?: current.reason,
            reasonStatus = if (effectiveReason != null) ReasonStatus.CONFIRMED else current.reasonStatus,
            merchant = merchant,
            note = note,
            source = if (current.source == TxSource.SMS) TxSource.SMS else current.source,
            updatedAt = Instant.now(),
        )
        db.transactionDao().upsert(updated.toEntity())
        audit("transaction", transactionId, AuditAction.UPDATE, "edit")
        return updated
    }

    suspend fun saveSplits(transactionId: String, splits: List<TransactionSplit>) {
        db.splitDao().upsertAll(splits.map { it.toEntity() })
        audit("transaction", transactionId, AuditAction.UPDATE, "split:${splits.size}")
    }

    suspend fun splitsFor(transactionId: String): List<TransactionSplit> =
        db.splitDao().forTransaction(transactionId).map { it.toModel() }

    suspend fun confirmReason(
        transactionId: String,
        reason: String,
        categoryId: String?,
        auto: Boolean = false,
    ) {
        val current = db.transactionDao().byId(transactionId) ?: return
        val updated = current.toModel().copy(
            reason = reason,
            categoryId = categoryId ?: current.categoryId,
            reasonStatus = if (auto) ReasonStatus.AUTO_CONFIRMED else ReasonStatus.CONFIRMED,
            updatedAt = Instant.now(),
        )
        db.transactionDao().upsert(updated.toEntity())
        audit("transaction", transactionId, AuditAction.CONFIRM_REASON, reason)
    }

    suspend fun markAsTransfer(
        fromTransactionId: String,
        toTransactionId: String,
        fromAccountId: String,
        toAccountId: String,
        categoryId: String = SeedData.CAT_TRANSFER,
    ) {
        val out = db.transactionDao().byId(fromTransactionId)?.toModel() ?: return
        val incoming = db.transactionDao().byId(toTransactionId)?.toModel() ?: return
        db.transactionDao().upsert(
            out.copy(
                direction = TxDirection.TRANSFER,
                accountId = fromAccountId,
                toAccountId = toAccountId,
                categoryId = categoryId,
                reason = "انتقال بین حساب‌های خودم",
                reasonStatus = ReasonStatus.CONFIRMED,
                updatedAt = Instant.now(),
            ).toEntity()
        )
        db.transactionDao().upsert(
            incoming.copy(
                direction = TxDirection.TRANSFER,
                accountId = toAccountId,
                toAccountId = fromAccountId,
                categoryId = categoryId,
                reason = "انتقال بین حساب‌های خودم",
                reasonStatus = ReasonStatus.CONFIRMED,
                updatedAt = Instant.now(),
            ).toEntity()
        )
        audit("transaction", fromTransactionId, AuditAction.MERGE, "transfer:$toTransactionId")
    }

    suspend fun mergeDuplicates(keepId: String, dropId: String) {
        db.transactionDao().softDelete(dropId, System.currentTimeMillis())
        audit("transaction", keepId, AuditAction.MERGE, "dropped:$dropId")
    }

    /** Opening balance plus every movement, transfers counted once on each side. */
    suspend fun balances(): Map<String, Long> {
        val accounts = db.accountDao().getAll()
        val result = accounts.associate { it.id to it.openingBalanceRial }.toMutableMap()
        for (entity in db.transactionDao().getAll()) {
            val src = entity.accountId ?: continue
            when (entity.direction) {
                TxDirection.INCOME, TxDirection.DEBT_IN ->
                    result[src] = (result[src] ?: 0L) + entity.amountRial
                TxDirection.EXPENSE, TxDirection.FEE, TxDirection.DEBT_OUT ->
                    result[src] = (result[src] ?: 0L) - (entity.amountRial + entity.feeRial)
                TxDirection.TRANSFER -> {
                    result[src] = (result[src] ?: 0L) - (entity.amountRial + entity.feeRial)
                    entity.toAccountId?.let { dst ->
                        result[dst] = (result[dst] ?: 0L) + entity.amountRial
                    }
                }
            }
        }
        return result
    }

    suspend fun totalBalance(): Long = balances().values.sum()

    suspend fun recentTransactions(limit: Int = 200): List<Transaction> =
        db.transactionDao().since(0).take(limit).map { it.toModel() }

    suspend fun recentForAccount(accountId: String, limit: Int = 20): List<Transaction> =
        db.transactionDao().recentForAccount(accountId, limit).map { it.toModel() }

    suspend fun addManualTransaction(
        amountRial: Long,
        direction: TxDirection,
        occurredAt: Instant,
        accountId: String?,
        categoryId: String?,
        reason: String,
        note: String? = null,
        merchant: String? = null,
    ): Transaction {
        val tx = Transaction(
            id = "tx-${System.currentTimeMillis()}-${(100..999).random()}",
            amountRial = amountRial,
            direction = direction,
            occurredAt = occurredAt,
            accountId = accountId,
            categoryId = categoryId,
            reason = reason,
            reasonStatus = ReasonStatus.CONFIRMED,
            source = TxSource.MANUAL,
            note = note,
            merchant = merchant,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
        )
        return addTransaction(tx, "manual")
    }

    suspend fun audit(entity: String, entityId: String, action: AuditAction, detail: String) {
        db.auditDao().insert(
            ir.daftar.data.db.AuditLogEntity(
                id = "audit-${System.currentTimeMillis()}-${(1000..9999).random()}",
                at = System.currentTimeMillis(),
                entity = entity,
                entityId = entityId,
                action = action,
                detail = detail.take(300),
            )
        )
    }

    suspend fun auditLog(limit: Int = 200) = db.auditDao().observeRecent(limit)

    /** Removes raw SMS bodies older than [days] while keeping the parsed records. */
    suspend fun purgeRawSmsBodies(days: Int) {
        if (days <= 0) return
        val before = System.currentTimeMillis() - days * 24L * 3600_000L
        db.smsDao().purgeBodies(before)
        audit("sms", "*", AuditAction.DELETE, "purged bodies older than $days days")
    }

    /** "حذف همه داده‌ها" from settings. */
    suspend fun deleteEverything() {
        db.transactionDao().deleteAll()
        db.smsDao().deleteAll()
        db.auditDao().deleteAll()
    }

    suspend fun periodKeyOf(instant: Instant): String =
        ir.daftar.core.model.JalaliDate.of(instant, zone).periodKey()
}
