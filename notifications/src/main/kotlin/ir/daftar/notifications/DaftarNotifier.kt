package ir.daftar.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ir.daftar.core.model.AppPreferences
import ir.daftar.core.model.Bill
import ir.daftar.core.model.Credit
import ir.daftar.core.model.Money
import ir.daftar.core.model.PackageEntitlement
import ir.daftar.core.model.Reminder
import ir.daftar.core.model.Transaction
import ir.daftar.data.repo.SettingsRepository
import ir.daftar.rules.ReasonSuggestion
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.ZoneId

/**
 * Every notification goes through here so channels, quiet hours and duplicate
 * suppression are applied in exactly one place.
 */
class DaftarNotifier(
    private val context: Context,
    private val settings: SettingsRepository,
    private val zone: ZoneId = ZoneId.of("Asia/Tehran"),
) {

    private val manager = NotificationManagerCompat.from(context)
    private val state = context.getSharedPreferences("daftar_notification_state", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun ensureChannels() {
        val system = context.getSystemService(NotificationManager::class.java) ?: return
        val specs = listOf(
            Triple(NotificationActions.CHANNEL_REASON, "علت تراکنش", NotificationManager.IMPORTANCE_HIGH),
            Triple(NotificationActions.CHANNEL_BILLS, "قبوض", NotificationManager.IMPORTANCE_DEFAULT),
            Triple(NotificationActions.CHANNEL_RECURRING, "درآمد و پرداخت تکرارشونده", NotificationManager.IMPORTANCE_DEFAULT),
            Triple(NotificationActions.CHANNEL_CREDITS, "اعتبار و بسته", NotificationManager.IMPORTANCE_DEFAULT),
            Triple(NotificationActions.CHANNEL_ALERTS, "هشدارها", NotificationManager.IMPORTANCE_DEFAULT),
            Triple(NotificationActions.CHANNEL_DIGEST, "خلاصه روزانه", NotificationManager.IMPORTANCE_LOW),
        )
        specs.forEach { (id, name, importance) ->
            system.createNotificationChannel(
                NotificationChannel(id, name, importance).apply {
                    description = "دفتر — $name"
                    setShowBadge(id == NotificationActions.CHANNEL_REASON)
                }
            )
        }
    }

    // ------------------------------------------------------------ transaction reasons

    suspend fun notifyReasonNeeded(tx: Transaction, chips: List<ReasonSuggestion>) {
        if (!allowed(NotificationActions.CHANNEL_REASON)) return
        if (!dedup("reason:${tx.id}", 30 * 60_000L)) return
        val prefs = settings.current()
        val amount = Money.format(tx.amountRial, prefs.currency, prefs.persianDigits)
        val builder = base(
            NotificationActions.CHANNEL_REASON,
            "$amount برداشت شد. برای چی بود؟",
            tx.merchant ?: "بدون علت",
        )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent("${NotificationActions.DEEP_LINK_REASON}/${tx.id}"))

        chips.take(3).forEach { chip ->
            builder.addAction(
                0,
                chip.label,
                broadcast(
                    NotificationActions.ACTION_REASON,
                    "${tx.id}-${chip.label}".hashCode(),
                    NotificationActions.EXTRA_TRANSACTION_ID to tx.id,
                    NotificationActions.EXTRA_REASON to chip.reason,
                    NotificationActions.EXTRA_CATEGORY_ID to (chip.categoryId ?: ""),
                ),
            )
        }
        builder.addAction(
            0,
            "بعداً",
            broadcast(
                NotificationActions.ACTION_SNOOZE,
                "${tx.id}-later".hashCode(),
                NotificationActions.EXTRA_TRANSACTION_ID to tx.id,
            ),
        )
        builder.addAction(
            0,
            "ثبت علت",
            openIntent("${NotificationActions.DEEP_LINK_REASON}/${tx.id}"),
        )
        post(tx.id.hashCode(), builder)
    }

    fun cancelReason(txId: String) {
        runCatching { manager.cancel(txId.hashCode()) }
    }

    // ------------------------------------------------------------ bills, credits, packages

    suspend fun notifyBillDue(bill: Bill, daysLeft: Long) {
        if (!allowed(NotificationActions.CHANNEL_BILLS)) return
        if (!dedup("bill:${bill.id}:$daysLeft", 12 * 3600_000L)) return
        val prefs = settings.current()
        val amount = Money.format(bill.amountRial, prefs.currency, prefs.persianDigits)
        val title = when {
            daysLeft < 0 -> "قبض ${bill.type.label} سررسید گذشته"
            daysLeft == 0L -> "قبض ${bill.type.label} امروز سررسید است"
            else -> "قبض ${bill.type.label} تا $daysLeft روز دیگر"
        }
        val builder = base(NotificationActions.CHANNEL_BILLS, title, "$amount — ${bill.issuer ?: ""}")
            .setAutoCancel(true)
            .setContentIntent(openIntent(NotificationActions.DEEP_LINK_BILLS))
            .addAction(
                0,
                "پرداخت شد",
                broadcast(
                    NotificationActions.ACTION_MARK_PAID,
                    "bill-paid-${bill.id}".hashCode(),
                    NotificationActions.EXTRA_BILL_ID to bill.id,
                ),
            )
        post(bill.id.hashCode(), builder)
    }

    suspend fun notifyCreditExpiry(credit: Credit, daysLeft: Long) {
        if (!allowed(NotificationActions.CHANNEL_CREDITS)) return
        if (!dedup("credit:${credit.id}:$daysLeft", 12 * 3600_000L)) return
        val prefs = settings.current()
        val amount = Money.format(credit.remainingRial, prefs.currency, prefs.persianDigits)
        val builder = base(
            NotificationActions.CHANNEL_CREDITS,
            "اعتبار ${credit.title} تا $daysLeft روز دیگر منقضی می‌شود",
            "$amount مانده — خرید کردی؟",
        )
            .setAutoCancel(true)
            .addAction(
                0,
                "خرید کردم",
                broadcast(
                    NotificationActions.ACTION_CREDIT_SPENT,
                    "credit-${credit.id}".hashCode(),
                    NotificationActions.EXTRA_CREDIT_ID to credit.id,
                ),
            )
            .addAction(
                0,
                "نیاز ندارم",
                broadcast(
                    NotificationActions.ACTION_DISMISS_REMINDER,
                    "credit-dismiss-${credit.id}".hashCode(),
                    NotificationActions.EXTRA_CREDIT_ID to credit.id,
                ),
            )
        post("credit-${credit.id}".hashCode(), builder)
    }

    suspend fun notifyPackageExpiry(pkg: PackageEntitlement) {
        if (!allowed(NotificationActions.CHANNEL_CREDITS)) return
        if (!dedup("package:${pkg.id}", 12 * 3600_000L)) return
        val builder = base(
            NotificationActions.CHANNEL_CREDITS,
            "بسته ${pkg.packageName} تمام می‌شود",
            "تمدید کردی؟ ${pkg.volumeLabel ?: ""}",
        )
            .setAutoCancel(true)
            .addAction(
                0,
                "خریدم",
                broadcast(
                    NotificationActions.ACTION_CREDIT_SPENT,
                    "pkg-${pkg.id}".hashCode(),
                    NotificationActions.EXTRA_REMINDER_ID to pkg.id,
                ),
            )
        post("pkg-${pkg.id}".hashCode(), builder)
    }

    suspend fun notifyRecurringMissing(
        occurrenceId: String,
        title: String,
        message: String,
        direction: String,
    ) {
        if (!allowed(NotificationActions.CHANNEL_RECURRING)) return
        if (!dedup("recurring:$occurrenceId", 24 * 3600_000L)) return
        val builder = base(NotificationActions.CHANNEL_RECURRING, title, message)
            .setAutoCancel(true)
            .addAction(
                0,
                "گرفتم / پرداختم",
                broadcast(
                    NotificationActions.ACTION_MARK_PAID,
                    "occ-paid-$occurrenceId".hashCode(),
                    NotificationActions.EXTRA_OCCURRENCE_ID to occurrenceId,
                ),
            )
            .addAction(
                0,
                "هنوز نه",
                broadcast(
                    NotificationActions.ACTION_SNOOZE,
                    "occ-later-$occurrenceId".hashCode(),
                    NotificationActions.EXTRA_OCCURRENCE_ID to occurrenceId,
                ),
            )
        post(occurrenceId.hashCode(), builder)
    }

    suspend fun notifyChainGap(accountTitle: String, missingRial: Long) {
        if (!allowed(NotificationActions.CHANNEL_ALERTS)) return
        val prefs = settings.current()
        val amount = Money.format(missingRial, prefs.currency, prefs.persianDigits)
        val builder = base(
            NotificationActions.CHANNEL_ALERTS,
            "مانده حساب $accountTitle نمی‌خواند",
            "احتمالاً یک پیامک جا افتاده — اختلاف $amount",
        )
            .setAutoCancel(true)
            .addAction(
                0,
                "افزودن تراکنش گم‌شده",
                openIntent("daftar://add?missing=$missingRial"),
            )
        post("gap-$accountTitle".hashCode(), builder)
    }

    suspend fun notifyDuplicate(firstTitle: String, secondTitle: String) {
        if (!allowed(NotificationActions.CHANNEL_ALERTS)) return
        val builder = base(
            NotificationActions.CHANNEL_ALERTS,
            "دو تراکنش مشکوک به تکرار",
            "$firstTitle / $secondTitle — ادغام کنم؟",
        )
            .setAutoCancel(true)
            .setContentIntent(openIntent("daftar://duplicates"))
        post("dup-$firstTitle-$secondTitle".hashCode(), builder)
    }

    suspend fun notifyDigest(title: String, body: String) {
        if (!allowed(NotificationActions.CHANNEL_DIGEST)) return
        val today = Instant.now().atZone(zone).toLocalDate()
        if (!dedup("digest:$today", 20 * 3600_000L)) return
        val builder = base(NotificationActions.CHANNEL_DIGEST, title, body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(openIntent("daftar://home"))
        post("digest-$today".hashCode(), builder)
    }

    suspend fun remind(reminder: Reminder) {
        if (!allowed(NotificationActions.CHANNEL_ALERTS)) return
        val builder = base(
            NotificationActions.CHANNEL_ALERTS,
            reminder.title,
            reminder.body ?: "",
        )
            .setAutoCancel(true)
            .setContentIntent(openIntent("daftar://home"))
        post(reminder.id.hashCode(), builder)
    }

    // ------------------------------------------------------------ plumbing

    private fun base(channel: String, title: String, text: String): NotificationCompat.Builder =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_daftar)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)

    private fun post(id: Int, builder: NotificationCompat.Builder) {
        if (!manager.areNotificationsEnabled()) return
        runCatching { manager.notify(id, builder.build()) }
    }

    private fun broadcast(action: String, requestCode: Int, vararg extras: Pair<String, String>): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            this.action = action
            extras.forEach { (key, value) -> putExtra(key, value) }
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openIntent(deepLink: String): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink)).apply {
            setPackage(context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            deepLink.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private suspend fun allowed(channel: String): Boolean {
        val prefs = settings.current()
        if (!channelEnabled(prefs, channel)) return false
        return !inQuietHours(prefs)
    }

    private fun channelEnabled(prefs: AppPreferences, channel: String): Boolean {
        val raw = prefs.notificationChannelsJson
        if (raw.isBlank() || raw == "{}") return true
        return runCatching {
            val obj = json.parseToJsonElement(raw) as JsonObject
            obj[channel]?.jsonPrimitive?.booleanOrNull ?: true
        }.getOrDefault(true)
    }

    private fun inQuietHours(prefs: AppPreferences): Boolean {
        if (!prefs.quietHoursEnabled) return false
        val now = Instant.now().atZone(zone)
        val minutes = now.hour * 60 + now.minute
        val start = prefs.quietStartMinute
        val end = prefs.quietEndMinute
        return if (start <= end) minutes in start until end else minutes >= start || minutes < end
    }

    private fun dedup(key: String, minIntervalMs: Long): Boolean {
        val last = state.getLong(key, 0L)
        val now = System.currentTimeMillis()
        if (now - last < minIntervalMs) return false
        state.edit().putLong(key, now).apply()
        return true
    }
}
