package ir.daftar.ingest

import android.content.Context
import ir.daftar.data.db.DaftarDatabase
import ir.daftar.data.repo.LedgerRepository
import ir.daftar.data.repo.PlanRepository
import ir.daftar.data.repo.SettingsRepository
import ir.daftar.data.repo.SmsRepository
import ir.daftar.notifications.DaftarNotifier

/**
 * Small manual service locator. The project deliberately avoids a DI framework so
 * that the core stays plain Kotlin and the build stays fast.
 */
object IngestModule {

    fun database(context: Context): DaftarDatabase = DaftarDatabase.get(context.applicationContext)

    fun ledger(context: Context): LedgerRepository = LedgerRepository(database(context))

    fun plans(context: Context): PlanRepository = PlanRepository(database(context), ledger(context))

    fun sms(context: Context): SmsRepository = SmsRepository(database(context))

    fun settings(context: Context): SettingsRepository = SettingsRepository(context.applicationContext)

    fun notifier(context: Context): DaftarNotifier {
        val notifier = DaftarNotifier(context.applicationContext, settings(context))
        notifier.ensureChannels()
        return notifier
    }

    fun coordinator(context: Context): SmsIngestionCoordinator = SmsIngestionCoordinator(
        context = context.applicationContext,
        db = database(context),
        ledger = ledger(context),
        plans = plans(context),
        sms = sms(context),
        settings = settings(context),
        notifier = notifier(context),
    )
}
