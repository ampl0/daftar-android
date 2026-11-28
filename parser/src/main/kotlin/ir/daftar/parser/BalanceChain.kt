package ir.daftar.parser

import ir.daftar.core.model.TxDirection
import java.time.Instant

/** One observed "balance after" point, used to check the account's balance chain. */
data class BalancePoint(
    val transactionId: String,
    val accountId: String?,
    val occurredAt: Instant,
    val signedDeltaRial: Long,
    val balanceAfterRial: Long?,
)

/** A break in the chain: the previous balance plus this movement does not add up. */
data class ChainGap(
    val accountId: String?,
    val transactionId: String,
    val previousTransactionId: String?,
    val expectedBalanceRial: Long,
    val actualBalanceRial: Long,
    val differenceRial: Long,
    val occurredAt: Instant,
) {
    val missingAmountRial: Long get() = Math.abs(differenceRial)
    val suggestsMissingSms: Boolean get() = missingAmountRial >= 1_000
}

/**
 * `previous balance ± amount = new balance` for every consecutive pair of
 * messages on the same account. When it does not hold, a message (or a manual
 * transaction) is missing and the user gets the "a message is probably missing"
 * prompt.
 */
object BalanceChain {

    fun signedDelta(direction: TxDirection, amountRial: Long, feeRial: Long = 0): Long = when (direction) {
        TxDirection.INCOME -> amountRial
        TxDirection.EXPENSE -> -(amountRial + feeRial)
        TxDirection.FEE -> -amountRial
        TxDirection.TRANSFER -> -(amountRial + feeRial)
        TxDirection.DEBT_IN -> amountRial
        TxDirection.DEBT_OUT -> -amountRial
    }

    fun verify(points: List<BalancePoint>, toleranceRial: Long = 0): List<ChainGap> {
        val gaps = mutableListOf<ChainGap>()
        val byAccount = points
            .filter { it.balanceAfterRial != null }
            .groupBy { it.accountId ?: "" }

        for ((_, accountPoints) in byAccount) {
            val sorted = accountPoints.sortedWith(
                compareBy<BalancePoint> { it.occurredAt }.thenBy { it.transactionId }
            )
            for (i in 1 until sorted.size) {
                val prev = sorted[i - 1]
                val cur = sorted[i]
                val expected = (prev.balanceAfterRial ?: continue) + cur.signedDeltaRial
                val actual = cur.balanceAfterRial ?: continue
                val difference = actual - expected
                if (Math.abs(difference) > toleranceRial) {
                    gaps += ChainGap(
                        accountId = cur.accountId,
                        transactionId = cur.transactionId,
                        previousTransactionId = prev.transactionId,
                        expectedBalanceRial = expected,
                        actualBalanceRial = actual,
                        differenceRial = difference,
                        occurredAt = cur.occurredAt,
                    )
                }
            }
        }
        return gaps.sortedBy { it.occurredAt }
    }
}
