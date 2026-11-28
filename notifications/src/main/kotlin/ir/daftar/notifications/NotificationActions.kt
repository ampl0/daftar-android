package ir.daftar.notifications

/** Channel ids and intent contract shared with the rest of the app. */
object NotificationActions {

    const val CHANNEL_REASON = "reason"
    const val CHANNEL_BILLS = "bills"
    const val CHANNEL_RECURRING = "recurring"
    const val CHANNEL_CREDITS = "credits"
    const val CHANNEL_ALERTS = "alerts"
    const val CHANNEL_DIGEST = "digest"

    const val ACTION_REASON = "ir.daftar.action.REASON"
    const val ACTION_SNOOZE = "ir.daftar.action.SNOOZE"
    const val ACTION_MARK_PAID = "ir.daftar.action.MARK_PAID"
    const val ACTION_CREDIT_SPENT = "ir.daftar.action.CREDIT_SPENT"
    const val ACTION_DISMISS_REMINDER = "ir.daftar.action.DISMISS_REMINDER"
    const val ACTION_OPEN = "ir.daftar.action.OPEN"

    const val EXTRA_TRANSACTION_ID = "transaction_id"
    const val EXTRA_REASON = "reason"
    const val EXTRA_CATEGORY_ID = "category_id"
    const val EXTRA_BILL_ID = "bill_id"
    const val EXTRA_CREDIT_ID = "credit_id"
    const val EXTRA_REMINDER_ID = "reminder_id"
    const val EXTRA_OCCURRENCE_ID = "occurrence_id"
    const val EXTRA_AMOUNT_RIAL = "amount_rial"

    const val DEEP_LINK_REASON = "daftar://reason"
    const val DEEP_LINK_BILLS = "daftar://plans/bills"

    val allChannels = listOf(
        CHANNEL_REASON,
        CHANNEL_BILLS,
        CHANNEL_RECURRING,
        CHANNEL_CREDITS,
        CHANNEL_ALERTS,
        CHANNEL_DIGEST,
    )

    fun channelTitle(id: String): String = when (id) {
        CHANNEL_REASON -> "علت تراکنش"
        CHANNEL_BILLS -> "قبوض"
        CHANNEL_RECURRING -> "درآمد و پرداخت تکرارشونده"
        CHANNEL_CREDITS -> "اعتبار و بسته اینترنت"
        CHANNEL_ALERTS -> "هشدارها"
        CHANNEL_DIGEST -> "خلاصه‌های روزانه"
        else -> id
    }
}
