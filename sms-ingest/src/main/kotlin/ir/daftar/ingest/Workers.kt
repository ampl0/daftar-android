package ir.daftar.ingest

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import ir.daftar.core.model.AuditAction
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.Money
import ir.daftar.core.model.OccurrenceStatus
import ir.daftar.core.model.Zones
import ir.daftar.parser.SmsInput
import ir.daftar.rules.RecurringEngine
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Imports inbox history for the senders the user enabled. */
class SmsImportWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val appContext = applicationContext
        val coordinator = IngestModule.coordinator(appContext)
        val smsRepo = IngestModule.sms(appContext)
        val enabled = smsRepo.enabledSources().map { it.address }.toSet()
        if (enabled.isEmpty()) return Result.success()

        val limit = inputData.getInt(KEY_LIMIT, 3000)
        val messages = SmsHistoryReader(appContext).readMessages(limit = limit, senderFilter = enabled)
        var processed = 0
        for (message in messages) {
            coordinator.ingest(
                input = SmsInput(
                    id = message.providerId,
                    address = message.address,
                    body = message.body,
                    receivedAt = message.receivedAt,
                    subscriptionId = message.subscriptionId,
                ),
                providerId = message.providerId,
            )
            processed++
            if (processed % 10 == 0) {
                setProgress(workDataOf(KEY_DONE to processed, KEY_TOTAL to messages.size))
            }
        }
        setProgress(workDataOf(KEY_DONE to messages.size, KEY_TOTAL to messages.size))
        return Result.success()
    }

    companion object {
        const val KEY_LIMIT = "limit"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val UNIQUE_HISTORY = "daftar-history-import"

        fun enqueue(context: Context, limit: Int = 3000) {
            val request = OneTimeWorkRequestBuilder<SmsImportWorker>()
                .setInputData(workDataOf(KEY_LIMIT to limit))
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_HISTORY, ExistingWorkPolicy.KEEP, request)
        }
    }
}

/**
 * Daily upkeep: bill statuses, recurring expectations, reminder alarms, raw-SMS
 * retention and the daily digest. Every step is safe to run more than once.
 */
class MaintenanceWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    private val zone: ZoneId = Zones.IRAN

    override suspend fun doWork(): Result {
        val appContext = applicationContext
        val db = IngestModule.database(appContext)
        val ledger = IngestModule.ledger(appContext)
        val plans = IngestModule.plans(appContext)
        val settings = IngestModule.settings(appContext)
        val notifier = IngestModule.notifier(appContext)
        val prefs = settings.current()
        val today = JalaliDate.today(zone)

        plans.refreshBillStatuses(today)

        val transactions = ledger.allTransactions()
        val occurrences = plans.evaluateRecurring(transactions, today)
        val engine = RecurringEngine(zone)
        for (occurrence in occurrences.filter { it.status == OccurrenceStatus.LATE }) {
            val rule = plans.allRules().firstOrNull { it.id == occurrence.ruleId } ?: continue
            notifier.notifyRecurringMissing(
                occurrenceId = occurrence.id,
                title = "${rule.title} عقب افتاده",
                message = engine.lateMessage(occurrence, rule.title, today) + " (${occurrence.daysLate} روز)",
                direction = rule.direction.name,
            )
        }

        // Reminder alarms are rebuilt every day, and again after a reboot.
        val scheduler = ir.daftar.notifications.ReminderScheduler(appContext)
        val pending = plans.dueReminders(java.time.Instant.now().plusSeconds(60L * 60 * 24 * 30))
        scheduler.rescheduleAll(pending)
        for (reminder in pending.filter { it.triggerAt.isBefore(java.time.Instant.now()) }) {
            notifier.remind(reminder)
            plans.markReminderDone(reminder.id)
        }

        // Credits expiring soon get their nudge.
        for (credit in plans.allCredits()) {
            val expiry = credit.expiresAt ?: continue
            val days = Math.ceil(
                (expiry.toEpochMilli() - System.currentTimeMillis()) / 86_400_000.0
            ).toLong()
            if (days in 0..7) notifier.notifyCreditExpiry(credit, days)
        }

        // Raw SMS retention ("delete raw text after N days").
        if (prefs.rawSmsRetentionDays > 0) {
            ledger.purgeRawSmsBodies(prefs.rawSmsRetentionDays)
        }

        val needsReason = transactions.count { it.reasonStatus == ir.daftar.core.model.ReasonStatus.NEEDS_REASON }
        val dueToday = plans.allBills().count {
            it.status != ir.daftar.core.model.BillStatus.PAID && it.dueDate == today.toLocalDate()
        }
        if (needsReason > 0 || dueToday > 0) {
            val parts = buildList {
                if (needsReason > 0) add("$needsReason تراکنش بی‌علت")
                if (dueToday > 0) add("$dueToday قبض امروز")
            }
            notifier.notifyDigest(
                "کارهای امروز",
                parts.joinToString("، ") + " — " +
                    "مانده کل: " + Money.format(ledger.totalBalance(), prefs.currency, prefs.persianDigits),
            )
        }

        ledger.audit("maintenance", "daily", AuditAction.UPDATE, "ran")
        return Result.success()
    }

    companion object {
        const val UNIQUE_DAILY = "daftar-daily-maintenance"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<MaintenanceWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_DAILY,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<MaintenanceWorker>().build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
