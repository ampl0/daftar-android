package ir.daftar.rules

import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.OccurrenceStatus
import ir.daftar.core.model.RecurringOccurrence
import ir.daftar.core.model.RecurringRule
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.Zones
import java.time.ZoneId

/**
 * Turns a recurring rule into month-by-month occurrences and matches real
 * transactions to them, including late payments ("کرایه ماه قبل امروز پرداخت شد").
 */
class RecurringEngine(private val zone: ZoneId = Zones.IRAN) {

    fun expectedDate(rule: RecurringRule, periodKey: String): JalaliDate {
        val parts = periodKey.split("-")
        val year = parts[0].toInt()
        val month = parts[1].toInt()
        val day = rule.expectedDay.coerceIn(1, JalaliDate.monthLength(year, month))
        return JalaliDate(year, month, day)
    }

    fun occurrenceId(ruleId: String, periodKey: String): String = "$ruleId@$periodKey"

    /**
     * Evaluates the last [periodsBack] months plus the current one.
     * A transaction may settle an older occurrence when it arrives late.
     */
    fun evaluate(
        rule: RecurringRule,
        today: JalaliDate,
        transactions: List<Transaction>,
        alreadyLinkedTransactionIds: Set<String> = emptySet(),
        periodsBack: Int = 3,
    ): List<RecurringOccurrence> {
        if (!rule.active) return emptyList()

        val periods = (periodsBack downTo 0).map { offset ->
            val date = today.minusDays(0).let { _ ->
                JalaliDate(today.year, today.month, 1).plusMonths(-offset)
            }
            date.periodKey()
        }.distinct()

        val candidates = transactions
            .filter { it.deletedAt == null }
            .filter { it.id !in alreadyLinkedTransactionIds }
            .filter { tx -> directionCompatible(rule, tx.direction) }
            .filter { tx -> amountCompatible(rule, tx) }
            .sortedBy { it.occurredAt }

        val used = mutableSetOf<String>()
        val occurrences = mutableListOf<RecurringOccurrence>()

        for (periodKey in periods) {
            val expected = expectedDate(rule, periodKey)
            val windowStart = expected.toEpochDay() - rule.windowDays
            val windowEnd = expected.toEpochDay() + rule.windowDays

            // Prefer the movement closest to the expected day. A late payment may settle
            // this period, but never after the next period's tolerance window opens —
            // otherwise one deposit cascades into every earlier month.
            val lateLimit = expectedDate(rule, expected.plusMonths(1).periodKey()).toEpochDay() - rule.windowDays
            val match = candidates
                .filter { it.id !in used }
                .map { it to JalaliDate.of(it.occurredAt, zone).toEpochDay() }
                .filter { (_, day) -> day in windowStart..lateLimit }
                .minByOrNull { (_, day) -> Math.abs(day - expected.toEpochDay()) }
                ?.first

            if (match != null) {
                used += match.id
                val actualDay = JalaliDate.of(match.occurredAt, zone)
                val daysLate = (actualDay.toEpochDay() - expected.toEpochDay()).toInt()
                val settled = if (daysLate > 0) OccurrenceStatus.PAID_LATE else statusForDirection(rule)
                occurrences += RecurringOccurrence(
                    id = occurrenceId(rule.id, periodKey),
                    ruleId = rule.id,
                    periodKey = periodKey,
                    expectedDate = expected.toLocalDate(),
                    status = settled,
                    settledAt = match.occurredAt,
                    transactionId = match.id,
                    daysLate = daysLate.coerceAtLeast(0),
                    amountRial = match.amountRial,
                )
            } else {
                val overdueDays = today.toEpochDay() - expected.toEpochDay()
                val status = when {
                    overdueDays <= rule.windowDays -> OccurrenceStatus.EXPECTED
                    else -> OccurrenceStatus.LATE
                }
                occurrences += RecurringOccurrence(
                    id = occurrenceId(rule.id, periodKey),
                    ruleId = rule.id,
                    periodKey = periodKey,
                    expectedDate = expected.toLocalDate(),
                    status = status,
                    daysLate = if (status == OccurrenceStatus.LATE) overdueDays.toInt() else 0,
                    amountRial = rule.amountRial,
                )
            }
        }
        return occurrences
    }

    fun overdueDays(occurrence: RecurringOccurrence, today: JalaliDate): Long =
        today.toEpochDay() - occurrence.expectedDate.toEpochDay()

    /** Notification text for a late occurrence, e.g. "حقوق این ماه ۲ روز عقب افتاده". */
    fun lateMessage(occurrence: RecurringOccurrence, title: String, today: JalaliDate): String {
        val days = overdueDays(occurrence, today).coerceAtLeast(0)
        val verb = if (occurrence.status == OccurrenceStatus.LATE) "عقب افتاده" else "هنوز نیامده"
        return "$title این ماه $verb، $days روز گذشته. ثبتش کنم؟"
    }

    private fun directionCompatible(rule: RecurringRule, direction: TxDirection): Boolean = when (rule.direction) {
        TxDirection.INCOME, TxDirection.DEBT_IN -> direction == TxDirection.INCOME || direction == TxDirection.DEBT_IN
        TxDirection.EXPENSE, TxDirection.TRANSFER, TxDirection.FEE, TxDirection.DEBT_OUT ->
            direction.isSpending || direction == TxDirection.TRANSFER
    }

    private fun amountCompatible(rule: RecurringRule, tx: Transaction): Boolean {
        val expected = rule.amountRial ?: return true
        return Math.abs(tx.amountRial - expected) <= rule.amountToleranceRial.coerceAtLeast(0)
    }

    private fun statusForDirection(rule: RecurringRule): OccurrenceStatus =
        if (rule.direction.isIncome) OccurrenceStatus.RECEIVED else OccurrenceStatus.PAID
}

/** A suggested recurring rule found by looking at the last months of real data. */
data class RecurringSuggestion(
    val direction: TxDirection,
    val amountRial: Long,
    val expectedDay: Int,
    val monthsSeen: Int,
    val titleHint: String?,
    val confidence: Double,
)

/**
 * "Three similar deposits arrived around the same day in three months in a row —
 * is this your salary? Should I make a rule?"
 */
object RecurringDetector {

    fun detect(
        transactions: List<Transaction>,
        today: JalaliDate,
        zone: ZoneId = Zones.IRAN,
        minMonths: Int = 3,
    ): List<RecurringSuggestion> {
        val income = transactions
            .filter { it.deletedAt == null && it.direction == TxDirection.INCOME }
            .map { it to JalaliDate.of(it.occurredAt, zone) }
            .filter { (_, date) -> today.daysUntil(date) <= 0 }

        val groups = mutableListOf<MutableList<Pair<Transaction, JalaliDate>>>()
        for (pair in income.sortedBy { it.first.occurredAt }) {
            val (tx, date) = pair
            val group = groups.firstOrNull { g ->
                val (refTx, refDate) = g.first()
                amountsClose(refTx.amountRial, tx.amountRial) &&
                    Math.abs(refDate.day - date.day) <= 5 &&
                    g.none { it.second.periodKey() == date.periodKey() }
            }
            if (group != null) group += pair else groups += mutableListOf(pair)
        }

        return groups
            .filter { it.size >= minMonths }
            .map { group ->
                val amounts = group.map { it.first.amountRial }
                val days = group.map { it.second.day }
                RecurringSuggestion(
                    direction = TxDirection.INCOME,
                    amountRial = amounts.average().toLong(),
                    expectedDay = days.sorted()[days.size / 2],
                    monthsSeen = group.size,
                    titleHint = group.first().first.merchant,
                    confidence = (0.5 + 0.1 * group.size).coerceAtMost(0.9),
                )
            }
            .sortedByDescending { it.confidence }
    }

    private fun amountsClose(a: Long, b: Long): Boolean {
        val max = Math.max(a, b)
        if (max == 0L) return true
        return Math.abs(a - b) * 100.0 / max <= 12.0
    }
}
