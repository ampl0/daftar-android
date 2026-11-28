package ir.daftar.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import ir.daftar.core.model.OccurrenceStatus
import ir.daftar.core.model.ReasonStatus
import ir.daftar.core.model.Reminder
import ir.daftar.core.model.ReminderType
import ir.daftar.data.db.DaftarDatabase
import ir.daftar.data.db.toEntity
import ir.daftar.data.repo.LedgerRepository
import ir.daftar.data.repo.PlanRepository
import ir.daftar.data.repo.SettingsRepository
import ir.daftar.data.repo.SmsRepository
import ir.daftar.rules.ReasonSuggester
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * "ثبت علت" straight from the notification, without opening the app. This is the
 * one-tap path the whole product is built around.
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val db = DaftarDatabase.get(appContext)
                val ledger = LedgerRepository(db)
                val plans = PlanRepository(db, ledger)
                val sms = SmsRepository(db)
                val notifier = DaftarNotifier(appContext, SettingsRepository(appContext))

                when (intent.action) {
                    NotificationActions.ACTION_REASON -> {
                        val txId = intent.getStringExtra(NotificationActions.EXTRA_TRANSACTION_ID)
                        val reason = intent.getStringExtra(NotificationActions.EXTRA_REASON).orEmpty()
                        val categoryId = intent.getStringExtra(NotificationActions.EXTRA_CATEGORY_ID)
                            ?.takeIf { it.isNotBlank() }
                        if (!txId.isNullOrBlank() && reason.isNotBlank()) {
                            ledger.confirmReason(txId, reason, categoryId)
                            ledger.transactionById(txId)?.let { tx ->
                                val suggester = ReasonSuggester(zone = java.time.ZoneId.of("Asia/Tehran"))
                                suggester.learnFrom(tx, reason, categoryId, reason, Instant.now())
                                    .forEach { sms.saveLearnedRule(it) }
                            }
                            notifier.cancelReason(txId)
                        }
                    }

                    NotificationActions.ACTION_MARK_PAID -> {
                        val billId = intent.getStringExtra(NotificationActions.EXTRA_BILL_ID)
                        val occurrenceId = intent.getStringExtra(NotificationActions.EXTRA_OCCURRENCE_ID)
                        if (!billId.isNullOrBlank()) {
                            plans.markBillPaid(billId, Instant.now(), null, null)
                        }
                        if (!occurrenceId.isNullOrBlank()) {
                            plans.markOccurrence(occurrenceId, OccurrenceStatus.PAID, Instant.now())
                        }
                    }

                    NotificationActions.ACTION_CREDIT_SPENT -> {
                        val creditId = intent.getStringExtra(NotificationActions.EXTRA_CREDIT_ID)
                        // Package notifications use EXTRA_REMINDER_ID; both land on the
                        // plans tab instead of silently falling back to the home tab.
                        val reminderId = intent.getStringExtra(NotificationActions.EXTRA_REMINDER_ID)
                        val link = when {
                            !creditId.isNullOrBlank() -> "daftar://plans/credits/$creditId"
                            !reminderId.isNullOrBlank() -> "daftar://plans/packages/$reminderId"
                            else -> "daftar://plans"
                        }
                        openApp(appContext, link)
                    }

                    NotificationActions.ACTION_DISMISS_REMINDER -> {
                        val reminderId = intent.getStringExtra(NotificationActions.EXTRA_REMINDER_ID)
                        val creditId = intent.getStringExtra(NotificationActions.EXTRA_CREDIT_ID)
                        if (!reminderId.isNullOrBlank()) plans.markReminderDone(reminderId)
                        if (!creditId.isNullOrBlank()) {
                            db.planDao().creditById(creditId)?.let { credit ->
                                db.planDao().upsertCredit(
                                    credit.copy(status = ir.daftar.core.model.CreditStatus.DISMISSED)
                                )
                            }
                        }
                    }

                    NotificationActions.ACTION_SNOOZE -> {
                        val txId = intent.getStringExtra(NotificationActions.EXTRA_TRANSACTION_ID)
                        val occurrenceId = intent.getStringExtra(NotificationActions.EXTRA_OCCURRENCE_ID)
                        when {
                            txId != null -> {
                                ledger.updateTransaction(
                                    ledger.transactionById(txId)?.copy(
                                        reasonStatus = ReasonStatus.NEEDS_REASON,
                                    ) ?: return@launch,
                                    "snoozed",
                                )
                            }
                            // The recurring reminder's "هنوز نه" button used to be a
                            // no-op because it only carried an occurrence id.
                            occurrenceId != null -> {
                                val reminder = Reminder(
                                    id = "rem-snooze-$occurrenceId",
                                    type = ReminderType.RECURRING_MISSING,
                                    title = "یادآوری دوباره",
                                    body = "هنوز ثبت نشده — اگر انجام شد، از برنامه ثبت کن.",
                                    triggerAt = Instant.now().plusSeconds(2 * 3600),
                                    relatedId = occurrenceId,
                                    createdAt = Instant.now(),
                                )
                                plans.saveReminder(reminder)
                                ReminderScheduler(appContext).schedule(reminder)
                            }
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun openApp(context: Context, deepLink: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink)).apply {
            setPackage(context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
