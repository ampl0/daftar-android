package ir.daftar.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import ir.daftar.core.model.Reminder
import java.time.Instant

/**
 * Exact-time reminders with AlarmManager. After a reboot or a process kill the
 * alarms are gone, so [rescheduleAll] is called again from BOOT_COMPLETED and from
 * every app start.
 */
class ReminderScheduler(private val context: Context) {

    private val alarmManager: AlarmManager? =
        context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    fun schedule(reminder: Reminder) {
        val manager = alarmManager ?: return
        val at = reminder.snoozedUntil ?: reminder.triggerAt
        if (at.isBefore(Instant.now().minusSeconds(60))) return
        val pending = pendingIntent(reminder.id)
        val triggerAtMillis = at.toEpochMilli()
        runCatching {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
            if (canExact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            }
        }.onFailure { Log.w("ReminderScheduler", "could not schedule: ${it.javaClass.simpleName}") }
    }

    fun cancel(reminderId: String) {
        alarmManager?.cancel(pendingIntent(reminderId))
    }

    fun rescheduleAll(reminders: List<Reminder>) {
        reminders.filter { !it.done }.forEach { schedule(it) }
    }

    /** True when the user must grant the exact-alarm permission on Android 12+. */
    fun needsExactAlarmPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            alarmManager?.canScheduleExactAlarms() == false

    private fun pendingIntent(reminderId: String): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_FIRE_REMINDER
            putExtra(NotificationActions.EXTRA_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            reminderId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_FIRE_REMINDER = "ir.daftar.notifications.FIRE_REMINDER"
    }
}
