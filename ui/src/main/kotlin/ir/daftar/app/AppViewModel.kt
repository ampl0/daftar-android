package ir.daftar.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.daftar.ai.AiConfig
import ir.daftar.core.model.Account
import ir.daftar.core.model.AccountKind
import ir.daftar.core.model.AppPreferences
import ir.daftar.core.model.Bill
import ir.daftar.core.model.BillType
import ir.daftar.core.model.Category
import ir.daftar.core.model.Credit
import ir.daftar.core.model.CreditType
import ir.daftar.core.model.CurrencyUnit
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.LearnedRule
import ir.daftar.core.model.Obligation
import ir.daftar.core.model.ObligationKind
import ir.daftar.core.model.PackageEntitlement
import ir.daftar.core.model.ParseResultRecord
import ir.daftar.core.model.RecurringOccurrence
import ir.daftar.core.model.RecurringRule
import ir.daftar.core.model.SmsRaw
import ir.daftar.core.model.SmsSourceSetting
import ir.daftar.core.model.TemplateRule
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.TxSource
import ir.daftar.core.model.Zones
import ir.daftar.data.repo.BackupRepository
import ir.daftar.data.repo.LedgerRepository
import ir.daftar.data.repo.PlanRepository
import ir.daftar.data.repo.SettingsRepository
import ir.daftar.data.repo.SmsRepository
import ir.daftar.ingest.IngestModule
import ir.daftar.ingest.SmsHistoryReader
import ir.daftar.ingest.SmsImportWorker
import ir.daftar.notifications.ReminderScheduler
import ir.daftar.rules.ReasonSuggester
import ir.daftar.rules.SuggestionSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

/** What a delete can be undone for; carried in the snackbar. */
sealed interface UndoItem {
    val label: String
}

data class UndoItemForTransaction(val transactionId: String) : UndoItem {
    override val label: String = "تراکنش"
}

data class UiState(
    val loading: Boolean = true,
    val prefs: AppPreferences = AppPreferences(),
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val balances: Map<String, Long> = emptyMap(),
    val needsReason: List<Transaction> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val rules: List<RecurringRule> = emptyList(),
    val occurrences: List<RecurringOccurrence> = emptyList(),
    val credits: List<Credit> = emptyList(),
    val packages: List<PackageEntitlement> = emptyList(),
    val obligations: List<Obligation> = emptyList(),
    val sources: List<SmsSourceSetting> = emptyList(),
    val review: List<ParseResultRecord> = emptyList(),
    val reviewItems: List<ir.daftar.core.model.ReviewItem> = emptyList(),
    val templates: List<TemplateRule> = emptyList(),
    val learned: List<LearnedRule> = emptyList(),
    val sms: List<SmsRaw> = emptyList(),
    val selectedMonth: JalaliDate = JalaliDate.today(Zones.IRAN),
    val toast: String? = null,
    val pendingUndo: UndoItem? = null,
) {
    val monthKey: String get() = selectedMonth.periodKey()
    val totalBalance: Long get() = balances.values.sum()
}

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    val ledger: LedgerRepository = IngestModule.ledger(context)
    val plans: PlanRepository = IngestModule.plans(context)
    private val smsRepo: SmsRepository = IngestModule.sms(context)
    private val settings: SettingsRepository = IngestModule.settings(context)
    private val backups = BackupRepository(ledger, plans)
    private val historyReader = SmsHistoryReader(context)

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    val aiConfig: AiConfig = AiConfig()

    init {
        viewModelScope.launch {
            ledger.ensureSeeded()
            _ui.update { it.copy(loading = false) }
            refreshLearned()
        }
        viewModelScope.launch { settings.preferences.collect { p -> _ui.update { it.copy(prefs = p) } } }
        viewModelScope.launch { ledger.accounts.collect { v -> _ui.update { it.copy(accounts = v) } } }
        viewModelScope.launch { ledger.categories.collect { v -> _ui.update { it.copy(categories = v) } } }
        viewModelScope.launch {
            ledger.transactions.collect { v ->
                _ui.update { it.copy(transactions = v) }
                recomputeBalances()
            }
        }
        viewModelScope.launch { ledger.needsReason.collect { v -> _ui.update { it.copy(needsReason = v) } } }
        viewModelScope.launch { plans.bills.collect { v -> _ui.update { it.copy(bills = v) } } }
        viewModelScope.launch { plans.rules.collect { v -> _ui.update { it.copy(rules = v) } } }
        viewModelScope.launch { plans.occurrences.collect { v -> _ui.update { it.copy(occurrences = v) } } }
        viewModelScope.launch { plans.credits.collect { v -> _ui.update { it.copy(credits = v) } } }
        viewModelScope.launch { plans.packages.collect { v -> _ui.update { it.copy(packages = v) } } }
        viewModelScope.launch { plans.obligations.collect { v -> _ui.update { it.copy(obligations = v) } } }
        viewModelScope.launch { smsRepo.sources.collect { v -> _ui.update { it.copy(sources = v) } } }
        viewModelScope.launch { smsRepo.reviewQueue.collect { v -> _ui.update { it.copy(review = v) } } }
        viewModelScope.launch { smsRepo.reviewItems.collect { v -> _ui.update { it.copy(reviewItems = v) } } }
        viewModelScope.launch { smsRepo.templates.collect { v -> _ui.update { it.copy(templates = v) } } }
        viewModelScope.launch { smsRepo.recentSms.collect { v -> _ui.update { it.copy(sms = v) } } }
    }

    private fun recomputeBalances() {
        viewModelScope.launch {
            val balances = ledger.balances()
            _ui.update { it.copy(balances = balances) }
        }
    }

    private fun refreshLearned() {
        viewModelScope.launch {
            val rules = smsRepo.allLearnedRules()
            _ui.update { it.copy(learned = rules) }
        }
    }

    fun toast(message: String) = _ui.update { it.copy(toast = message) }
    fun clearToast() = _ui.update { it.copy(toast = null) }

    fun previousMonth() = _ui.update {
        it.copy(selectedMonth = JalaliDate(it.selectedMonth.year, it.selectedMonth.month, 1).plusMonths(-1))
    }

    fun nextMonth() = _ui.update {
        val next = JalaliDate(it.selectedMonth.year, it.selectedMonth.month, 1).plusMonths(1)
        val today = JalaliDate.today(Zones.IRAN)
        if (next.year > today.year || (next.year == today.year && next.month > today.month)) it else it.copy(selectedMonth = next)
    }

    // ---------------------------------------------------------------- preferences

    fun updatePrefs(transform: (AppPreferences) -> AppPreferences) {
        viewModelScope.launch {
            settings.update(transform)
        }
    }

    fun setCurrency(unit: CurrencyUnit) = updatePrefs { it.copy(currency = unit) }
    fun setPersianDigits(enabled: Boolean) = updatePrefs { it.copy(persianDigits = enabled) }
    fun setTheme(mode: String) = updatePrefs { it.copy(darkTheme = mode) }
    fun setAdvanced(enabled: Boolean) = updatePrefs { it.copy(advancedMode = enabled) }
    fun setHideAmounts(enabled: Boolean) = updatePrefs { it.copy(hideAmounts = enabled) }
    fun setQuietHours(enabled: Boolean) = updatePrefs { it.copy(quietHoursEnabled = enabled) }
    fun setRetention(days: Int) = updatePrefs { it.copy(rawSmsRetentionDays = days) }
    fun setAutoDetection(enabled: Boolean) = updatePrefs { it.copy(autoSenderDetection = enabled) }
    fun setOnDeviceModel(enabled: Boolean) = updatePrefs { it.copy(onDeviceModelEnabled = enabled) }

    fun setCloudAi(enabled: Boolean) = updatePrefs {
        it.copy(
            cloudAiEnabled = enabled,
            cloudAiConsentAt = if (enabled) (it.cloudAiConsentAt ?: Instant.now()) else null,
        )
    }

    fun enableAppLock(pin: String) = updatePrefs { it.copy(appLockEnabled = true, pinHash = PinStore.hash(pin)) }

    fun disableAppLock() = updatePrefs { it.copy(appLockEnabled = false, biometricEnabled = false) }

    fun verifyPin(pin: String): Boolean = PinStore.verify(pin, ui.value.prefs.pinHash)

    fun setBiometric(enabled: Boolean) = updatePrefs { it.copy(biometricEnabled = enabled) }

    fun completeOnboarding() {
        viewModelScope.launch {
            settings.setOnboardingDone()
            MaintenanceWorkerSchedule.ensure(context)
        }
    }

    // ---------------------------------------------------------------- ledger

    fun confirmReason(transactionId: String, reason: String, categoryId: String?, learn: Boolean) {
        viewModelScope.launch {
            ledger.confirmReason(transactionId, reason, categoryId)
            if (learn) {
                val tx = ledger.transactionById(transactionId) ?: return@launch
                val suggester = ReasonSuggester(
                    learnedRules = smsRepo.allLearnedRules(),
                    categories = ledger.allCategories(),
                )
                suggester.learnFrom(tx, chargeTitle = reason, categoryId = categoryId, reason = reason)
                    .forEach { smsRepo.saveLearnedRule(it) }
                refreshLearned()
            }
            _ui.update { it.copy(toast = "ثبت شد") }
        }
    }

    fun deleteTransaction(id: String) {
        viewModelScope.launch {
            ledger.softDelete(id)
            _ui.update {
                it.copy(
                    toast = "تراکنش حذف شد",
                    pendingUndo = UndoItemForTransaction(id),
                )
            }
        }
    }

    /** Restores the most recently soft-deleted row (Undo in the snackbar). */
    fun performUndo() {
        val undo = _ui.value.pendingUndo ?: return
        viewModelScope.launch {
            when (undo) {
                is UndoItemForTransaction -> ledger.restore(undo.transactionId)
            }
            _ui.update { it.copy(toast = "بازگردانده شد", pendingUndo = null) }
        }
    }

    fun clearUndo() = _ui.update { it.copy(pendingUndo = null) }

    /** Edits the correctable fields of a transaction. */
    fun updateTransaction(
        id: String,
        amountRial: Long,
        direction: TxDirection,
        occurredAt: Instant,
        accountId: String?,
        categoryId: String?,
        reason: String?,
        merchant: String?,
        note: String?,
    ) {
        viewModelScope.launch {
            val updated = ledger.editTransaction(
                transactionId = id,
                amountRial = amountRial,
                direction = direction,
                occurredAt = occurredAt,
                accountId = accountId,
                categoryId = categoryId,
                reason = reason,
                merchant = merchant,
                note = note,
            )
            _ui.update { it.copy(toast = if (updated != null) "تراکنش ویرایش شد" else "تراکنش پیدا نشد") }
        }
    }

    fun deleteBill(id: String) {
        viewModelScope.launch {
            plans.deleteBill(id)
            _ui.update { it.copy(toast = "قبض حذف شد") }
        }
    }

    fun deleteCredit(id: String) {
        viewModelScope.launch {
            plans.deleteCredit(id)
            _ui.update { it.copy(toast = "اعتبار حذف شد") }
        }
    }

    fun deleteObligation(id: String) {
        viewModelScope.launch {
            plans.deleteObligation(id)
            _ui.update { it.copy(toast = "بدهی حذف شد") }
        }
    }

    fun deleteRule(id: String) {
        viewModelScope.launch {
            plans.deleteRule(id)
            _ui.update { it.copy(toast = "قانون حذف شد") }
        }
    }

    fun deleteAccount(id: String) {
        viewModelScope.launch {
            ledger.deleteAccount(id)
            _ui.update { it.copy(toast = "حساب حذف شد") }
        }
    }

    fun updateCategory(id: String, title: String, kind: ir.daftar.core.model.CategoryKind, colorArgb: Long, budgetToman: Long) {
        viewModelScope.launch {
            ledger.updateCategory(id, title, kind, colorArgb, budgetToman * 10)
            _ui.update { it.copy(toast = "دسته ذخیره شد") }
        }
    }

    fun archiveCategory(id: String) {
        viewModelScope.launch {
            ledger.archiveCategory(id)
            _ui.update { it.copy(toast = "دسته حذف شد") }
        }
    }

    fun addTransaction(
        amountRial: Long,
        direction: TxDirection,
        accountId: String?,
        categoryId: String?,
        reason: String,
        note: String?,
        occurredAt: Instant = Instant.now(),
    ) {
        viewModelScope.launch {
            ledger.addManualTransaction(
                amountRial = amountRial,
                direction = direction,
                occurredAt = occurredAt,
                accountId = accountId,
                categoryId = categoryId,
                reason = reason.ifBlank { if (direction == TxDirection.INCOME) "درآمد" else "هزینه" },
                note = note,
            )
            _ui.update { it.copy(toast = "ثبت شد") }
        }
    }

    fun addAccount(title: String, digits: String?, kind: AccountKind) {
        viewModelScope.launch {
            val now = Instant.now()
            ledger.saveAccount(
                Account(
                    id = "acc-${System.currentTimeMillis()}",
                    title = title,
                    kind = kind,
                    digitsHint = digits?.takeIf { it.isNotBlank() },
                    createdAt = now,
                    updatedAt = now,
                )
            )
        }
    }

    fun updateCategoryBudget(categoryId: String, budgetToman: Long) {
        viewModelScope.launch {
            val category = ledger.allCategories().firstOrNull { it.id == categoryId } ?: return@launch
            ledger.saveCategory(category.copy(budgetRial = budgetToman * 10))
        }
    }

    /** Creates the user's own category (spec §11: custom categories). */
    fun addCategory(
        title: String,
        kind: ir.daftar.core.model.CategoryKind,
        colorArgb: Long,
        budgetToman: Long = 0,
    ) {
        val clean = title.trim()
        if (clean.isEmpty()) {
            _ui.update { it.copy(toast = "نام دسته را بنویس") }
            return
        }
        viewModelScope.launch {
            ledger.addCategory(
                title = clean,
                kind = kind,
                colorArgb = colorArgb,
                budgetRial = budgetToman * 10,
            )
            _ui.update { it.copy(toast = "دسته «$clean» ساخته شد") }
        }
    }

    /**
     * Builds an extractor template from a sample the user corrected (spec §4/§6).
     * `highlights` maps a field name (amount, balance, account, due, billid,
     * paymentid, kind, merchant, expires) to the exact substring the user marked.
     */
    fun learnTemplate(
        name: String,
        issuerLabel: String?,
        messageType: ir.daftar.core.model.MessageType,
        sampleText: String,
        highlights: Map<String, String>,
    ) {
        val rule = runCatching {
            ir.daftar.parser.TemplateLearner.buildRule(
                name = name,
                issuerLabel = issuerLabel,
                messageType = messageType,
                sampleText = sampleText,
                highlights = highlights,
            )
        }.getOrNull()
        if (rule == null) {
            _ui.update { it.copy(toast = "از این نمونه قالب ساخته نشد؛ فیلدها را دقیق‌تر انتخاب کن") }
            return
        }
        viewModelScope.launch {
            smsRepo.saveTemplate(rule)
            _ui.update { it.copy(toast = "قالب «${rule.name}» یاد گرفته شد") }
        }
    }

    // ---------------------------------------------------------------- bills & plans

    fun addBill(type: BillType, amountRial: Long, due: LocalDate?, issuer: String?) {
        viewModelScope.launch {
            val bill = Bill(
                id = "bill-${System.currentTimeMillis()}",
                type = type,
                issuer = issuer,
                amountRial = amountRial,
                dueDate = due,
                status = ir.daftar.core.model.BillStatus.UNPAID,
                createdAt = Instant.now(),
                updatedAt = Instant.now(),
            )
            plans.saveBill(bill, plans.billKeyOf(bill))
            _ui.update { it.copy(toast = "قبض ثبت شد") }
        }
    }

    fun markBillPaid(billId: String) {
        viewModelScope.launch {
            plans.markBillPaid(billId, Instant.now(), null, null)
            _ui.update { it.copy(toast = "پرداخت‌شده ثبت شد") }
        }
    }

    fun addCredit(title: String, type: CreditType, amountRial: Long, expires: java.time.LocalDate?) {
        viewModelScope.launch {
            val credit = Credit(
                id = "credit-${System.currentTimeMillis()}",
                type = type,
                title = title,
                initialRial = amountRial,
                remainingRial = amountRial,
                expiresAt = expires?.atStartOfDay(Zones.IRAN)?.toInstant(),
                expiresJalali = expires?.let { JalaliDate.fromLocalDate(it) },
                source = TxSource.MANUAL,
            )
            plans.saveCredit(credit)
            plans.scheduleCreditReminders(credit)
            _ui.update { it.copy(toast = "اعتبار ثبت شد") }
        }
    }

    fun spendCredit(creditId: String, amountRial: Long) {
        viewModelScope.launch {
            plans.spendCredit(creditId, amountRial, null, null)
        }
    }

    fun addObligation(title: String, kind: ObligationKind, totalRial: Long, due: LocalDate?) {
        viewModelScope.launch {
            plans.saveObligation(
                Obligation(
                    id = "obl-${System.currentTimeMillis()}",
                    title = title,
                    kind = kind,
                    totalRial = totalRial,
                    dueDate = due,
                )
            )
            _ui.update { it.copy(toast = "بدهی ثبت شد") }
        }
    }

    fun payObligation(id: String, amountRial: Long, accountId: String?) {
        viewModelScope.launch {
            plans.payObligation(id, amountRial, accountId)
        }
    }

    fun addRule(title: String, direction: TxDirection, amountRial: Long?, day: Int) {
        viewModelScope.launch {
            plans.saveRule(
                RecurringRule(
                    id = "rule-${System.currentTimeMillis()}",
                    title = title,
                    direction = direction,
                    amountRial = amountRial,
                    expectedDay = day.coerceIn(1, 31),
                )
            )
            _ui.update { it.copy(toast = "تکرار ثبت شد") }
        }
    }

    fun settleOccurrence(occurrenceId: String, paid: Boolean) {
        viewModelScope.launch {
            plans.markOccurrence(
                occurrenceId,
                if (paid) ir.daftar.core.model.OccurrenceStatus.PAID else ir.daftar.core.model.OccurrenceStatus.EXPECTED,
            )
        }
    }

    // ---------------------------------------------------------------- sms sources

    fun setSenderEnabled(address: String, enabled: Boolean) {
        viewModelScope.launch { smsRepo.setSenderEnabled(address, enabled) }
    }

    fun readSenders(): List<SmsHistoryReader.SenderSummary> = historyReader.readSenders()

    fun importHistory(limit: Int = 3000) {
        SmsImportWorker.enqueue(context, limit)
        _ui.update { it.copy(toast = "خواندن تاریخچه در پس‌زمینه شروع شد") }
    }

    fun markReviewHandled(parseId: String) {
        viewModelScope.launch {
            smsRepo.markReviewed(parseId)
            _ui.update { it.copy(toast = "از صندوق بررسی برداشته شد") }
        }
    }

    fun saveTemplate(template: TemplateRule) {
        viewModelScope.launch {
            smsRepo.saveTemplate(template)
            _ui.update { it.copy(toast = "قالب ذخیره شد") }
        }
    }

    // ---------------------------------------------------------------- backup

    fun exportBackup(uri: Uri, password: CharArray) {
        viewModelScope.launch {
            val json = backups.exportEncryptedJson(password)
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
            }
            settings.update { it.copy(lastBackupAt = Instant.now()) }
            _ui.update { it.copy(toast = "پشتیبان ذخیره شد") }
        }
    }

    fun exportCsv(uri: Uri) {
        viewModelScope.launch {
            val csv = backups.exportCsv()
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
            }
            _ui.update { it.copy(toast = "CSV ذخیره شد") }
        }
    }

    fun importBackup(uri: Uri, password: CharArray) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } ?: return@launch
            val count = backups.importEncryptedJson(text, password)
            _ui.update { it.copy(toast = "بازیابی شد: $count تراکنش") }
        }
    }

    fun deleteEverything() {
        viewModelScope.launch {
            ledger.deleteEverything()
            ledger.ensureSeeded()
            ir.daftar.ingest.DnaStore.clear(context)
            _ui.update { it.copy(toast = "همه داده‌ها پاک شد") }
        }
    }

    fun rescheduleReminders() {
        viewModelScope.launch {
            val reminders = plans.dueReminders(Instant.now().plusSeconds(60L * 60 * 24 * 30))
            ReminderScheduler(context).rescheduleAll(reminders)
            _ui.update { it.copy(toast = "یادآورها بازتنظیم شدند") }
        }
    }
}

/** Small indirection so the UI never talks to WorkManager directly. */
object MaintenanceWorkerSchedule {
    fun ensure(context: android.content.Context) {
        ir.daftar.ingest.MaintenanceWorker.schedule(context)
    }
}

/** One tappable suggestion for the reason sheet. */
data class ReasonChip(
    val label: String,
    val reason: String,
    val categoryId: String?,
    val learned: Boolean,
)

fun suggestionsFor(tx: Transaction, state: UiState): List<ReasonChip> {
    val suggester = ReasonSuggester(learnedRules = state.learned, categories = state.categories)
    return suggester.suggest(tx.copy(reason = null, categoryId = null), state.transactions.filter { it.id != tx.id })
        .map {
            ReasonChip(
                label = it.label,
                reason = it.reason,
                categoryId = it.categoryId,
                learned = it.source == SuggestionSource.LEARNED_RULE,
            )
        }
}
