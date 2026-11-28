package ir.daftar.forecast

import ir.daftar.core.model.Bill
import ir.daftar.core.model.BillStatus
import ir.daftar.core.model.Category
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.Obligation
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.Zones
import java.time.LocalDate
import java.time.ZoneId

/** One known future commitment. */
data class UpcomingItem(
    val id: String,
    val title: String,
    val dueDate: LocalDate,
    val amountRial: Long,
    val kind: String,
)

data class Forecast(
    val endOfMonthBalanceRial: Long,
    val safeToSpendRial: Long,
    val shortfallRial: Long,
    val firstShortfallDate: LocalDate?,
    val daysRemaining: Int,
)

/** Category spend that is unusually high for the user's own history. */
data class SpendingAnomaly(
    val categoryId: String?,
    val title: String,
    val currentRial: Long,
    val usualRial: Long,
    val ratio: Double,
)

enum class BudgetLevel { OK, WARNING, OVER }

data class BudgetStatus(
    val categoryId: String,
    val title: String,
    val limitRial: Long,
    val spentRial: Long,
    val level: BudgetLevel,
) {
    val ratio: Double get() = if (limitRial == 0L) 0.0 else spentRial.toDouble() / limitRial
    val remainingRial: Long get() = (limitRial - spentRial).coerceAtLeast(0)
}

/**
 * Simple, explainable forecasting — no ML:
 * end of month = current balance + expected income − known bills & instalments
 *                − (average daily variable expense × days remaining)
 */
class ForecastEngine(
    private val zone: ZoneId = Zones.IRAN,
    private val reserveRatio: Double = 0.1,
) {

    fun forecast(
        currentBalanceRial: Long,
        expectedIncomeRial: Long,
        knownCommitmentsRial: Long,
        averageDailyVariableExpenseRial: Long,
        today: JalaliDate,
    ): Forecast {
        val daysRemaining = daysLeftInMonth(today)
        val variable = averageDailyVariableExpenseRial * daysRemaining
        val endOfMonth = currentBalanceRial + expectedIncomeRial - knownCommitmentsRial - variable
        val reserve = (currentBalanceRial * reserveRatio).toLong()
        val safeToSpend = (currentBalanceRial - knownCommitmentsRial - reserve).coerceAtLeast(0)
        return Forecast(
            endOfMonthBalanceRial = endOfMonth,
            safeToSpendRial = safeToSpend,
            shortfallRial = if (endOfMonth < 0) -endOfMonth else 0,
            firstShortfallDate = null,
            daysRemaining = daysRemaining,
        )
    }

    fun daysLeftInMonth(today: JalaliDate): Int =
        JalaliDate.monthLength(today.year, today.month) - today.day + 1

    /** Upcoming bills, recurring items and instalments for the next [days] days. */
    fun upcoming(
        bills: List<Bill>,
        obligations: List<Obligation>,
        recurringItems: List<UpcomingItem>,
        today: JalaliDate,
        days: Int = 30,
    ): List<UpcomingItem> {
        val end = today.plusDays(days.toLong()).toLocalDate()
        val from = today.toLocalDate()

        val billItems = bills
            .filter { it.status != BillStatus.PAID && it.dueDate != null }
            .filter { it.dueDate!! >= from.minusDays(30) && it.dueDate!! <= end }
            .map {
                UpcomingItem(
                    id = it.id,
                    title = (it.issuer ?: it.type.label) + " — " + it.type.label,
                    dueDate = it.dueDate!!,
                    amountRial = it.remainingRial,
                    kind = "bill",
                )
            }

        val obligationItems = obligations
            .filter { !it.settled && it.dueDate != null }
            .filter { it.dueDate!! <= end }
            .map {
                UpcomingItem(
                    id = it.id,
                    title = it.title,
                    dueDate = it.dueDate!!,
                    amountRial = it.remainingRial,
                    kind = "obligation",
                )
            }

        return (billItems + obligationItems + recurringItems).sortedBy { it.dueDate }
    }

    /**
     * Walks the upcoming commitments day by day against the available balance and
     * reports the first day the money runs out ("۵ روز دیگر پول کم می‌آوری").
     */
    fun firstShortfall(
        availableRial: Long,
        upcoming: List<UpcomingItem>,
        today: JalaliDate,
        averageDailyExpenseRial: Long = 0,
    ): Pair<LocalDate?, Long> {
        var running = availableRial
        var day = today
        val lastDay = today.plusDays(45)
        val byDate = upcoming.groupBy { it.dueDate }
        var first: LocalDate? = null
        var worst = 0L
        while (day <= lastDay) {
            running -= averageDailyExpenseRial
            val due = byDate[day.toLocalDate()]
            if (due != null) running -= due.sumOf { it.amountRial }
            if (running < 0) {
                if (first == null) first = day.toLocalDate()
                if (-running > worst) worst = -running
            }
            day = day.plusDays(1)
        }
        return first to worst
    }

    /**
     * Category spend in the current month compared with the average of the previous
     * three months. Flags only when it is clearly outside the normal band.
     */
    fun anomalies(
        transactions: List<Transaction>,
        categories: List<Category>,
        today: JalaliDate,
        threshold: Double = 1.8,
        minAmountRial: Long = 300_000,
    ): List<SpendingAnomaly> {
        val reports = ReportEngine(zone)
        val currentKey = today.periodKey()
        val current = reports.categoryTotals(transactions, categories, currentKey)
        val pastKeys = (1..3).map { JalaliDate(today.year, today.month, 1).plusMonths(-it).periodKey() }

        return current.mapNotNull { total ->
            if (total.totalRial < minAmountRial) return@mapNotNull null
            val history = pastKeys.map { key ->
                reports.categoryTotals(transactions, categories, key)
                    .firstOrNull { it.categoryId == total.categoryId }?.totalRial ?: 0L
            }
            val withSpend = history.filter { it > 0 }
            if (withSpend.size < 2) return@mapNotNull null
            val usual = withSpend.average().toLong()
            if (usual <= 0) return@mapNotNull null
            val ratio = total.totalRial.toDouble() / usual
            if (ratio >= threshold) {
                SpendingAnomaly(total.categoryId, total.title, total.totalRial, usual, ratio)
            } else {
                null
            }
        }.sortedByDescending { it.ratio }
    }

    fun budgets(
        transactions: List<Transaction>,
        categories: List<Category>,
        periodKey: String,
    ): List<BudgetStatus> {
        val reports = ReportEngine(zone)
        val spent = reports.categoryTotals(transactions, categories, periodKey).associate { it.categoryId to it.totalRial }
        return categories
            .filter { it.budgetRial > 0 && !it.archived }
            .map { category ->
                val used = spent[category.id] ?: 0L
                val ratio = if (category.budgetRial == 0L) 0.0 else used.toDouble() / category.budgetRial
                BudgetStatus(
                    categoryId = category.id,
                    title = category.title,
                    limitRial = category.budgetRial,
                    spentRial = used,
                    level = when {
                        ratio >= 1.0 -> BudgetLevel.OVER
                        ratio >= 0.8 -> BudgetLevel.WARNING
                        else -> BudgetLevel.OK
                    },
                )
            }
            .sortedByDescending { it.ratio }
    }

    fun averageDailyVariableExpense(
        transactions: List<Transaction>,
        today: JalaliDate,
        months: Int = 3,
    ): Long {
        val reports = ReportEngine(zone)
        val keys = (0 until months).map { JalaliDate(today.year, today.month, 1).plusMonths(-it).periodKey() }
        val totals = keys.map { reports.summary(transactions, it).expenseRial }
        val nonZero = totals.filter { it > 0 }
        if (nonZero.isEmpty()) return 0
        val avgMonth = nonZero.average().toLong()
        return avgMonth / 30
    }

    fun expenseOf(tx: Transaction): Long =
        if (tx.direction.isSpending) tx.amountRial + tx.feeRial else 0L

    fun isUpcomingIncome(tx: Transaction): Boolean = tx.direction == TxDirection.INCOME
}
