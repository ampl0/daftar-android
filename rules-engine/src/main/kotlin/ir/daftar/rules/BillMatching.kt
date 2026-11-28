package ir.daftar.rules

import ir.daftar.core.model.Bill
import ir.daftar.core.model.BillStatus
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.Zones
import ir.daftar.parser.Dedup
import java.time.Instant
import java.time.ZoneId

/** A bank withdrawal that very likely paid a specific bill. */
data class BillMatch(
    val billId: String,
    val transactionId: String,
    val amountDifferenceRial: Long,
    val daysDifference: Long,
    val confidence: Double,
)

/**
 * Joins bills to bank withdrawals: equal or very close amount, within ±2 days.
 * A confirmed match means the transaction gets the "قبوض" reason automatically,
 * with no question to the user.
 */
class BillPaymentMatcher(private val zone: ZoneId = Zones.IRAN) {

    fun match(
        bills: List<Bill>,
        transactions: List<Transaction>,
        maxDays: Long = 2,
        maxAmountDifferenceRial: Long = 10_000,
        reference: Instant? = null,
    ): List<BillMatch> {
        val openBills = bills.filter { it.status != BillStatus.PAID && it.remainingRial > 0 }
        val candidates = transactions
            .filter { it.deletedAt == null && it.direction.isSpending }
            .filter { it.billId == null }

        val matches = mutableListOf<BillMatch>()
        val usedTransactions = mutableSetOf<String>()

        for (bill in openBills.sortedBy { it.dueDate }) {
            // When a payment SMS is being processed, its arrival time is the useful
            // anchor. Without it, fall back to the bill's issue date for callers that
            // only have historical data.
            val billTime = (reference ?: bill.issuedAt)?.atZone(zone)?.toLocalDate()
            val best = candidates
                .filter { it.id !in usedTransactions }
                .map { tx ->
                    val txDate = tx.occurredAt.atZone(zone).toLocalDate()
                    val daysDiff = if (billTime != null) Math.abs(
                        java.time.temporal.ChronoUnit.DAYS.between(billTime, txDate)
                    ) else 0L
                    val amountDiff = Math.abs(tx.amountRial + tx.feeRial - bill.remainingRial)
                    Triple(tx, daysDiff, amountDiff)
                }
                .filter { (_, daysDiff, amountDiff) ->
                    daysDiff <= maxDays && amountDiff <= maxAmountDifferenceRial
                }
                .minByOrNull { (_, daysDiff, amountDiff) -> amountDiff * 10 + daysDiff }

            if (best != null) {
                val (tx, daysDiff, amountDiff) = best
                usedTransactions += tx.id
                val confidence = when {
                    amountDiff == 0L && daysDiff == 0L -> 0.99
                    amountDiff == 0L -> 0.95
                    else -> 0.85
                }
                matches += BillMatch(
                    billId = bill.id,
                    transactionId = tx.id,
                    amountDifferenceRial = amountDiff,
                    daysDifference = daysDiff,
                    confidence = confidence,
                )
            }
        }
        return matches
    }

    /** Payment confirmation SMS: link by شناسه قبض, or by payment identity. */
    fun findByIdentity(bills: List<Bill>, identity: String?): Bill? {
        if (identity.isNullOrBlank()) return null
        val digits = Dedup.digitsOnly(identity)
        return bills.firstOrNull { bill ->
            Dedup.digitsOnly(bill.billIdentity ?: "") == digits ||
                Dedup.digitsOnly(bill.paymentIdentity ?: "") == digits
        }
    }
}

/** Two moves that are really one internal transfer between the user's own accounts. */
data class TransferPair(
    val fromTransactionId: String,
    val toTransactionId: String,
    val amountRial: Long,
    val confidence: Double,
)

/**
 * A withdrawal on one account and a deposit of the same amount on another account
 * within a day is almost certainly the user moving their own money — it must not
 * count as an expense or as income.
 */
object InternalTransferMatcher {

    fun pair(
        transactions: List<Transaction>,
        zone: ZoneId = Zones.IRAN,
        maxHours: Long = 24,
    ): List<TransferPair> {
        val outgoing = transactions.filter {
            it.deletedAt == null && (it.direction == TxDirection.EXPENSE || it.direction == TxDirection.TRANSFER) &&
                it.accountId != null
        }
        val incoming = transactions.filter {
            it.deletedAt == null && it.direction == TxDirection.INCOME && it.accountId != null
        }

        val pairs = mutableListOf<TransferPair>()
        val used = mutableSetOf<String>()
        for (out in outgoing.sortedBy { it.occurredAt }) {
            if (out.id in used) continue
            val match = incoming
                .filter { it.id !in used && it.accountId != out.accountId }
                .filter { it.amountRial == out.amountRial }
                .filter {
                    Math.abs(java.time.Duration.between(out.occurredAt, it.occurredAt).toHours()) <= maxHours
                }
                .minByOrNull {
                    Math.abs(java.time.Duration.between(out.occurredAt, it.occurredAt).toSeconds())
                }
            if (match != null) {
                used += out.id
                used += match.id
                pairs += TransferPair(out.id, match.id, out.amountRial, 0.9)
            }
        }
        return pairs
    }
}

/** Two rows that look like the same movement read twice. */
data class DuplicateSuggestion(
    val firstTransactionId: String,
    val secondTransactionId: String,
    val amountRial: Long,
    val secondsApart: Long,
    val sameBalance: Boolean,
)

object DuplicateDetector {

    fun detect(transactions: List<Transaction>, maxSecondsApart: Long = 120): List<DuplicateSuggestion> {
        val sorted = transactions.filter { it.deletedAt == null }.sortedBy { it.occurredAt }
        val result = mutableListOf<DuplicateSuggestion>()
        for (i in 1 until sorted.size) {
            val a = sorted[i - 1]
            val b = sorted[i]
            if (a.accountId != b.accountId) continue
            val seconds = Math.abs(java.time.Duration.between(a.occurredAt, b.occurredAt).toSeconds())
            if (a.amountRial != b.amountRial || seconds > maxSecondsApart) continue
            val sameBalance = a.balanceAfterRial != null && a.balanceAfterRial == b.balanceAfterRial
            result += DuplicateSuggestion(a.id, b.id, a.amountRial, seconds, sameBalance)
        }
        return result
    }
}
