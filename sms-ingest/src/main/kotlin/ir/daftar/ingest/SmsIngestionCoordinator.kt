package ir.daftar.ingest

import android.content.Context
import android.util.Log
import ir.daftar.core.model.Account
import ir.daftar.core.model.AuditAction
import ir.daftar.core.model.Bill
import ir.daftar.core.model.BillStatus
import ir.daftar.core.model.BillType
import ir.daftar.core.model.Credit
import ir.daftar.core.model.CreditStatus
import ir.daftar.core.model.CreditType
import ir.daftar.core.model.Extraction
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.PackageEntitlement
import ir.daftar.core.model.ParseResultRecord
import ir.daftar.core.model.ReasonStatus
import ir.daftar.core.model.Reminder
import ir.daftar.core.model.ReminderType
import ir.daftar.core.model.SmsRaw
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.TxSource
import ir.daftar.core.model.Zones
import ir.daftar.data.db.DaftarDatabase
import ir.daftar.data.db.SeedData
import ir.daftar.data.repo.LedgerRepository
import ir.daftar.data.repo.PlanRepository
import ir.daftar.data.repo.SettingsRepository
import ir.daftar.data.repo.SmsRepository
import ir.daftar.notifications.DaftarNotifier
import ir.daftar.parser.BalanceChain
import ir.daftar.parser.Dedup
import ir.daftar.parser.RuleBasedExtractor
import ir.daftar.parser.SmsInput
import ir.daftar.parser.SmsPipeline
import ir.daftar.rules.BillPaymentMatcher
import ir.daftar.rules.ReasonSuggester
import ir.daftar.rules.SuggestionSource
import java.time.Instant
import java.time.ZoneId

sealed class IngestOutcome {
    data class Stored(
        val smsId: String,
        val transactionId: String?,
        val needsReason: Boolean,
        val messageType: MessageType,
    ) : IngestOutcome()

    data class Review(val smsId: String, val messageType: MessageType) : IngestOutcome()
    data object Duplicate : IngestOutcome()
    data class Ignored(val reason: String) : IngestOutcome()
}

/**
 * receive → normalize/parse → validate → dedup → record → match → notify.
 * Everything that touches storage or notifications lives here; parsing itself is
 * in the pure `parser` module.
 */
class SmsIngestionCoordinator(
    private val context: Context,
    private val db: DaftarDatabase,
    private val ledger: LedgerRepository,
    private val plans: PlanRepository,
    private val sms: SmsRepository,
    private val settings: SettingsRepository,
    private val notifier: DaftarNotifier,
    private val zone: ZoneId = Zones.IRAN,
) {

    private val billMatcher = BillPaymentMatcher(zone)

    suspend fun ingest(
        input: SmsInput,
        providerId: String? = null,
        respectSenderFilter: Boolean = true,
    ): IngestOutcome {
        if (respectSenderFilter && !sms.isSenderEnabled(input.address)) {
            sms.ensureSource(
                address = input.address,
                messageCount = 1,
                lastSeenAt = input.receivedAt.toEpochMilli(),
            )
            return IngestOutcome.Ignored("sender_not_enabled")
        }

        val pipeline = SmsPipeline(RuleBasedExtractor(sms.templateRegistry(), zone, DnaStore.get(context)))
        val result = pipeline.process(input, providerId)
        val extraction = result.extraction

        val dedupHash = Dedup.sha256(result.dedupKey)
        val smsId = "sms-" + dedupHash.take(20)
        val stored = sms.storeSms(
            SmsRaw(
                id = smsId,
                address = input.address,
                body = result.storedBody,
                receivedAt = input.receivedAt,
                subscriptionId = input.subscriptionId,
                senderLabel = input.senderLabel,
                processed = false,
                ignored = extraction.messageType == MessageType.PROMO,
            ),
            result.dedupKey,
        )
        if (!stored) return IngestOutcome.Duplicate

        sms.ensureSource(
            address = input.address,
            messageCount = 1,
            suggestedType = extraction.messageType.takeIf { it.isActionable },
            suggestionConfidence = extraction.confidence,
            lastSeenAt = input.receivedAt.toEpochMilli(),
        )

        val needsReview = extraction.needsReview ||
            extraction.messageType == MessageType.UNKNOWN ||
            extraction.messageType == MessageType.PROMO
        sms.saveParseResult(
            ParseResultRecord(
                id = "parse-$smsId",
                smsRawId = smsId,
                messageType = extraction.messageType,
                confidence = extraction.confidence,
                extractionJson = ExtractionJson.encode(extraction),
                needsReview = needsReview,
                reviewReasons = extraction.reviewReasons,
                templateId = extraction.templateId,
                createdAt = Instant.now(),
            )
        )

        var transactionId: String? = null
        var needsReason = false

        try {
            when (extraction.messageType) {
                MessageType.BANK_TX -> {
                    val outcome = handleBankTransaction(extraction, smsId, input)
                    transactionId = outcome.first
                    needsReason = outcome.second
                }
                MessageType.BILL_ISSUED -> handleBillIssued(extraction, smsId, input.receivedAt)
                MessageType.BILL_PAID -> transactionId = handleBillPaid(extraction, smsId, input.receivedAt)
                MessageType.TELECOM_PAYMENT -> transactionId = handleTelecomPayment(extraction, smsId, input.receivedAt)
                MessageType.PACKAGE_EXPIRY -> handlePackage(extraction, smsId)
                MessageType.CREDIT_GRANT -> handleCredit(extraction, smsId)
                else -> Unit
            }
        } catch (t: Throwable) {
            // A single bad message must never take the receiver down.
            Log.w("SmsIngest", "ingest failed for $smsId: ${t.javaClass.simpleName}")
            ledger.audit("sms", smsId, AuditAction.UPDATE, "ingest_error:${t.javaClass.simpleName}")
        }

        db.smsDao().markProcessed(smsId)
        extraction.templateId?.let { sms.bumpTemplate(it) }

        // Remember the family so an unknown bank becomes extractable over time.
        DnaStore.persist(context)

        return when {
            extraction.messageType == MessageType.UNKNOWN || needsReview ->
                IngestOutcome.Review(smsId, extraction.messageType)
            else -> IngestOutcome.Stored(smsId, transactionId, needsReason, extraction.messageType)
        }
    }

    // ------------------------------------------------------------ bank transactions

    private suspend fun handleBankTransaction(
        extraction: Extraction,
        smsId: String,
        input: SmsInput,
    ): Pair<String?, Boolean> {
        val amount = extraction.amountRial ?: return null to false
        val occurredAt = extraction.occurredAt ?: input.receivedAt
        val direction = extraction.direction ?: TxDirection.EXPENSE
        val fee = extraction.feeRial ?: 0L
        val account = ledger.ensureAccountFor(extraction.accountHint, extraction.issuerLabel)

        val fingerprint = Dedup.transactionFingerprint(
            account?.id, amount, occurredAt, extraction.balanceAfterRial, zone,
        )
        val recent = account?.let { ledger.recentForAccount(it.id, 30) } ?: ledger.recentTransactions(50)
        val duplicate = recent.any { existing ->
            Dedup.transactionFingerprint(
                existing.accountId, existing.amountRial, existing.occurredAt,
                existing.balanceAfterRial, zone,
            ) == fingerprint
        }
        if (duplicate) {
            ledger.audit("sms", smsId, AuditAction.MERGE, "duplicate_transaction")
            return null to false
        }

        val bill = extraction.billIdentity?.let { identity ->
            plans.allBills().firstOrNull {
                Dedup.digitsOnly(it.billIdentity ?: "") == Dedup.digitsOnly(identity) &&
                    it.status != BillStatus.PAID
            }
        }

        val draft = Transaction(
            id = "tx-${Dedup.sha256(smsId).take(16)}",
            amountRial = amount,
            feeRial = fee,
            direction = direction,
            occurredAt = occurredAt,
            accountId = account?.id,
            billId = bill?.id,
            categoryId = if (bill != null) SeedData.CAT_BILLS else null,
            merchant = extraction.merchant,
            confidence = extraction.confidence,
            smsRawId = smsId,
            reviewFlags = extraction.reviewReasons,
            balanceAfterRial = extraction.balanceAfterRial,
            source = TxSource.SMS,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
        )

        val chips = reasonSuggester().suggest(draft, ledger.recentTransactions(200))
        val top = chips.firstOrNull()
        val learnedHit = top != null && top.source == SuggestionSource.LEARNED_RULE

        val reason: String?
        val status: ReasonStatus
        when {
            bill != null -> {
                reason = "قبض ${bill.type.label}"
                status = ReasonStatus.AUTO_CONFIRMED
            }
            learnedHit -> {
                reason = top!!.reason
                status = ReasonStatus.AUTO_CONFIRMED
            }
            else -> {
                reason = null
                status = ReasonStatus.NEEDS_REASON
            }
        }

        val tx = draft.copy(
            reason = reason,
            categoryId = draft.categoryId ?: top?.categoryId,
            counterpartyId = top?.counterpartyId,
            reasonStatus = status,
        )
        ledger.addTransaction(tx, "sms:$smsId")

        if (bill != null) {
            plans.markBillPaid(bill.id, occurredAt, amount, tx.id)
        }

        val reportedBalance = extraction.balanceAfterRial
        if (reportedBalance != null && account != null) {
            checkBalanceChain(account, tx, recent)
            ledger.updateAccountBalance(account.id, reportedBalance, occurredAt)
        }

        if (status == ReasonStatus.NEEDS_REASON) {
            notifier.notifyReasonNeeded(tx, chips)
        }

        return tx.id to (status == ReasonStatus.NEEDS_REASON)
    }

    private suspend fun checkBalanceChain(account: Account, tx: Transaction, recent: List<Transaction>) {
        val balance = tx.balanceAfterRial ?: return
        val previous = recent
            .filter { it.id != tx.id && it.balanceAfterRial != null && !it.occurredAt.isAfter(tx.occurredAt) }
            .maxByOrNull { it.occurredAt } ?: return
        val previousBalance = previous.balanceAfterRial ?: return
        val expected = previousBalance + BalanceChain.signedDelta(tx.direction, tx.amountRial, tx.feeRial)
        val difference = balance - expected
        if (difference == 0L) return
        val missing = Math.abs(difference)
        plans.saveReminder(
            Reminder(
                id = "rem-gap-${tx.id}",
                type = ReminderType.BALANCE_CHAIN_GAP,
                title = "مانده ${account.title} نمی‌خواند",
                body = "احتمالاً یک پیامک جا افتاده — اختلاف ${ir.daftar.core.model.Money.format(missing)}",
                triggerAt = Instant.now(),
                relatedId = tx.id,
                payloadJson = "{\"missing\":$missing}",
                createdAt = Instant.now(),
            )
        )
        notifier.notifyChainGap(account.title, missing)
    }

    // ------------------------------------------------------------ bills

    private suspend fun handleBillIssued(extraction: Extraction, smsId: String, receivedAt: Instant) {
        val amount = extraction.amountRial ?: return
        val type = extraction.billType ?: BillType.OTHER
        val key = Dedup.billKey(
            billIdentity = extraction.billIdentity,
            type = type,
            issuer = extraction.issuerLabel,
            subscriptionNo = extraction.subscriptionNo,
            dueDate = extraction.dueDate?.toString(),
            amountRial = amount,
        )
        val existing = plans.billByKey(key)
        val bill = Bill(
            id = existing?.id ?: "bill-" + Dedup.sha256(key).take(16),
            type = type,
            issuer = extraction.issuerLabel,
            subscriberName = extraction.subscriberName,
            subscriptionNo = extraction.subscriptionNo,
            billIdentity = extraction.billIdentity,
            paymentIdentity = extraction.paymentIdentity,
            amountRial = amount,
            periodAmountRial = extraction.periodAmountRial,
            previousDebtRial = extraction.previousDebtRial ?: 0,
            dueDate = extraction.dueDate,
            issuedAt = receivedAt,
            usageAmount = extraction.usageAmount,
            usageUnit = extraction.usageUnit,
            periodFrom = extraction.periodFrom,
            periodTo = extraction.periodTo,
            status = existing?.status ?: BillStatus.UNPAID,
            smsRawId = smsId,
            createdAt = existing?.createdAt ?: Instant.now(),
            updatedAt = Instant.now(),
        )
        plans.saveBill(bill, key)
        scheduleBillReminders(bill)
        val daysLeft = bill.dueDate?.let {
            JalaliDate.today(zone).daysUntil(JalaliDate.fromLocalDate(it))
        } ?: 0
        notifier.notifyBillDue(bill, daysLeft)
    }

    private suspend fun scheduleBillReminders(bill: Bill) {
        val due = bill.dueDate ?: return
        for (days in listOf(3, 1)) {
            val trigger = JalaliDate.fromLocalDate(due).minusDays(days.toLong()).toLocalDate()
            if (trigger.isBefore(java.time.LocalDate.now())) continue
            plans.saveReminder(
                Reminder(
                    id = "rem-bill-${bill.id}-$days",
                    type = ReminderType.BILL_DUE_SOON,
                    title = "قبض ${bill.type.label} تا $days روز دیگر",
                    body = bill.issuer,
                    triggerAt = trigger.atTime(9, 0).atZone(zone).toInstant(),
                    relatedId = bill.id,
                    createdAt = Instant.now(),
                )
            )
        }
    }

    private suspend fun handleBillPaid(extraction: Extraction, smsId: String, receivedAt: Instant): String? {
        val identity = extraction.billIdentity ?: extraction.paymentIdentity
        val bills = plans.allBills()
        val bill = billMatcher.findByIdentity(bills, identity)

        if (bill != null) {
            val candidates = ledger.allTransactions()
            // Compare the withdrawal with the payment SMS, not with the (possibly
            // weeks older) bill issue date, otherwise a normal late payment never links.
            val match = billMatcher.match(
                listOf(bill),
                candidates,
                maxDays = 2,
                maxAmountDifferenceRial = 10_000,
                reference = receivedAt,
            ).firstOrNull { it.billId == bill.id }
            if (match != null) {
                val tx = candidates.firstOrNull { it.id == match.transactionId }
                if (tx != null) {
                    ledger.updateTransaction(
                        tx.copy(
                            billId = bill.id,
                            categoryId = SeedData.CAT_BILLS,
                            reason = "قبض ${bill.type.label}",
                            reasonStatus = ReasonStatus.AUTO_CONFIRMED,
                        ),
                        "bill matched via sms:$smsId",
                    )
                }
                plans.markBillPaid(bill.id, receivedAt, extraction.amountRial, match.transactionId)
                notifier.cancelReason(bill.id)
                return match.transactionId
            }

            // The bill is known but its bank withdrawal is not in the ledger yet.
            // Record the payment itself; marking the bill paid without a transaction
            // silently loses the money from balances and reports.
            val paidAmount = extraction.amountRial
            if (paidAmount == null) {
                plans.markBillPaid(bill.id, receivedAt, null, null)
                notifier.cancelReason(bill.id)
                return null
            }
            val tx = Transaction(
                id = "tx-paid-${Dedup.sha256(smsId).take(16)}",
                amountRial = paidAmount,
                direction = TxDirection.EXPENSE,
                occurredAt = receivedAt,
                billId = bill.id,
                categoryId = SeedData.CAT_BILLS,
                reason = "قبض ${bill.type.label}",
                reasonStatus = ReasonStatus.AUTO_CONFIRMED,
                source = TxSource.BILL_MATCH,
                smsRawId = smsId,
                confidence = extraction.confidence,
                createdAt = Instant.now(),
                updatedAt = Instant.now(),
            )
            ledger.addTransaction(tx, "bill paid via sms:$smsId")
            plans.markBillPaid(bill.id, receivedAt, paidAmount, tx.id)
            notifier.cancelReason(bill.id)
            return tx.id
        }

        // Unknown bill identity: keep it as a bill payment so the money is still recorded.
        val amount = extraction.amountRial ?: return null
        val tx = Transaction(
            id = "tx-paid-${Dedup.sha256(smsId).take(16)}",
            amountRial = amount,
            direction = TxDirection.EXPENSE,
            occurredAt = receivedAt,
            categoryId = SeedData.CAT_BILLS,
            reason = "پرداخت قبض",
            reasonStatus = ReasonStatus.AUTO_CONFIRMED,
            source = TxSource.BILL_MATCH,
            smsRawId = smsId,
            confidence = extraction.confidence,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
        )
        ledger.addTransaction(tx, "bill paid unknown:${identity ?: "-"}")
        return tx.id
    }

    private suspend fun handleTelecomPayment(extraction: Extraction, smsId: String, receivedAt: Instant): String? {
        val amount = extraction.amountRial ?: return null
        val reason = "قبض موبایل ${extraction.operatorLabel ?: ""}".trim()

        // A telecom confirmation usually arrives seconds after the bank withdrawal for
        // the same payment. If that withdrawal is still waiting for a reason, attach the
        // reason to it instead of inserting a second row: the old order created the new
        // transaction first, then "merged" the old one, so the amount was counted twice.
        val nearby = ledger.allTransactions().firstOrNull {
            it.direction.isSpending &&
                it.reasonStatus == ReasonStatus.NEEDS_REASON &&
                Math.abs(it.amountRial - amount) <= 10_000 &&
                Math.abs(java.time.Duration.between(it.occurredAt, receivedAt).toHours()) <= 48
        }
        if (nearby != null) {
            ledger.updateTransaction(
                nearby.copy(
                    reason = reason,
                    categoryId = SeedData.CAT_BILLS,
                    reasonStatus = ReasonStatus.AUTO_CONFIRMED,
                ),
                "telecom match",
            )
            notifier.cancelReason(nearby.id)
            return nearby.id
        }

        val tx = Transaction(
            id = "tx-telecom-${Dedup.sha256(smsId).take(16)}",
            amountRial = amount,
            direction = TxDirection.EXPENSE,
            occurredAt = receivedAt,
            categoryId = SeedData.CAT_BILLS,
            reason = reason,
            reasonStatus = ReasonStatus.AUTO_CONFIRMED,
            source = TxSource.SMS,
            smsRawId = smsId,
            merchant = extraction.operatorLabel,
            confidence = extraction.confidence,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
        )
        ledger.addTransaction(tx, "telecom payment")
        return tx.id
    }

    // ------------------------------------------------------------ packages and credits

    private suspend fun handlePackage(extraction: Extraction, smsId: String) {
        val expiresAt = extraction.expiresAt ?: return
        val pkg = PackageEntitlement(
            id = "pkg-" + Dedup.sha256(smsId).take(16),
            operatorLabel = extraction.operatorLabel,
            packageName = extraction.packageName ?: "بسته اینترنت",
            volumeLabel = extraction.volumeLabel,
            expiresAt = expiresAt,
            smsRawId = smsId,
            createdAt = Instant.now(),
        )
        plans.savePackage(pkg)
        plans.schedulePackageReminders(pkg)
    }

    private suspend fun handleCredit(extraction: Extraction, smsId: String) {
        val amount = extraction.amountRial
        val expiresAt = extraction.creditExpiresAt
        if (amount == null && expiresAt == null) return
        val credit = Credit(
            id = "credit-" + Dedup.sha256(smsId).take(16),
            type = extraction.creditType ?: CreditType.OTHER,
            title = extraction.issuerLabel ?: extraction.creditType?.label ?: "اعتبار",
            initialRial = amount ?: 0,
            remainingRial = amount ?: 0,
            expiresAt = expiresAt,
            expiresJalali = expiresAt?.let { JalaliDate.of(it, zone) },
            source = TxSource.SMS,
            status = CreditStatus.ACTIVE,
            smsRawId = smsId,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
        )
        plans.saveCredit(credit)
        plans.scheduleCreditReminders(credit)
    }

    private suspend fun reasonSuggester(): ReasonSuggester = ReasonSuggester(
        learnedRules = sms.learnedRulesAsSuggestions(),
        categories = ledger.allCategories(),
        counterparties = ledger.allCounterparties(),
        zone = zone,
    )
}
