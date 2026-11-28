package ir.daftar.parser

import ir.daftar.core.model.BillType
import ir.daftar.core.model.Digits
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Identity keys for de-duplication.
 *
 * An SMS is recognised by the provider id when we have one, otherwise by
 * (address, received minute, first part of the body). A transaction is recognised
 * by (account, amount, minute of occurrence) and, when present, by the balance
 * that came with it — that catches the same movement re-read after a reset.
 */
object Dedup {

    fun smsKey(providerId: String?, address: String, receivedAt: Instant, normalizedBody: String): String {
        if (!providerId.isNullOrBlank()) return "sms:$providerId"
        val minute = receivedAt.truncatedTo(ChronoUnit.MINUTES)
        val head = normalizedBody.take(120)
        return "sms:" + sha256("$address|$minute|$head")
    }

    fun transactionFingerprint(
        accountId: String?,
        amountRial: Long,
        occurredAt: Instant,
        balanceAfterRial: Long? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val minute = occurredAt.atZone(zone).truncatedTo(ChronoUnit.MINUTES).toInstant()
        return sha256("${accountId ?: "-"}|$amountRial|$minute|${balanceAfterRial ?: "-"}")
    }

    fun balanceKey(accountId: String?, balanceAfterRial: Long, occurredAt: Instant): String {
        val minute = occurredAt.truncatedTo(ChronoUnit.MINUTES)
        return sha256("balance|${accountId ?: "-"}|$balanceAfterRial|$minute")
    }

    /** Bills are keyed by شناسه قبض; without it, by issuer + subscriber + due date + amount. */
    fun billKey(
        billIdentity: String?,
        type: BillType?,
        issuer: String?,
        subscriptionNo: String?,
        dueDate: String?,
        amountRial: Long?,
    ): String {
        if (!billIdentity.isNullOrBlank()) return "bill:$billIdentity"
        return "bill:" + sha256(
            "${type?.name ?: "-"}|${issuer ?: "-"}|${subscriptionNo ?: "-"}|${dueDate ?: "-"}|${amountRial ?: 0}"
        )
    }

    /** Digits only, for comparing identifiers that arrive with separators. */
    fun digitsOnly(value: String): String = Digits.normalize(value).filter { it.isDigit() }

    fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
