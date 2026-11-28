package ir.daftar.ingest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Alarms do not survive a reboot, so reminders are rebuilt and the daily upkeep is
 * re-armed as soon as the device starts.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                MaintenanceWorker.schedule(appContext)
                MaintenanceWorker.runNow(appContext)
                val plans = IngestModule.plans(appContext)
                val reminders = plans.dueReminders(java.time.Instant.now().plusSeconds(60L * 60 * 24 * 30))
                ir.daftar.notifications.ReminderScheduler(appContext).rescheduleAll(reminders)
            } finally {
                pending.finish()
            }
        }
    }
}
