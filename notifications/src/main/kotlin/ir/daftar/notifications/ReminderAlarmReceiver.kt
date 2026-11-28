package ir.daftar.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ir.daftar.data.db.DaftarDatabase
import ir.daftar.data.db.toModel
import ir.daftar.data.repo.LedgerRepository
import ir.daftar.data.repo.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getStringExtra(NotificationActions.EXTRA_REMINDER_ID) ?: return
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                val db = DaftarDatabase.get(context.applicationContext)
                val ledger = LedgerRepository(db)
                val reminder = db.planDao().dueReminders(Long.MAX_VALUE)
                    .firstOrNull { it.id == reminderId }
                if (reminder != null) {
                    val notifier = DaftarNotifier(context.applicationContext, SettingsRepository(context.applicationContext))
                    notifier.ensureChannels()
                    notifier.remind(reminder.toModel())
                }
                ledger.audit("reminder", reminderId, ir.daftar.core.model.AuditAction.UPDATE, "alarm fired")
            } finally {
                pending.finish()
            }
        }
    }
}
