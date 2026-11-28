package ir.daftar.forecast

import ir.daftar.core.model.Category
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.Zones
import java.time.ZoneId

data class MonthSummary(
    val periodKey: String,
    val incomeRial: Long,
    val expenseRial: Long,
    val transferRial: Long = 0,
) {
    val savedRial: Long get() = incomeRial - expenseRial
    val savingsRate: Double get() = if (incomeRial == 0L) 0.0 else savedRial.toDouble() / incomeRial
}

data class CategoryTotal(
    val categoryId: String?,
    val title: String,
    val totalRial: Long,
    val count: Int,
    val share: Double,
)

data class MerchantTotal(val merchant: String, val totalRial: Long, val count: Int)

data class DayExpense(val date: JalaliDate, val expenseRial: Long)

data class CashflowPoint(val date: JalaliDate, val netRial: Long, val cumulativeRial: Long)

/** Every number here is built from transactions so the UI can drill into the source rows. */
class ReportEngine(private val zone: ZoneId = Zones.IRAN) {

    fun summary(transactions: List<Transaction>, periodKey: String): MonthSummary {
        val inPeriod = transactions.filter { it.deletedAt == null && periodKeyOf(it) == periodKey }
        var income = 0L
        var expense = 0L
        var transfer = 0L
        for (tx in inPeriod) {
            when {
                tx.direction == TxDirection.TRANSFER -> transfer += tx.amountRial
                tx.direction.isIncome -> income += tx.amountRial
                tx.direction.isSpending -> expense += tx.amountRial + tx.feeRial
            }
        }
        return MonthSummary(periodKey, income, expense, transfer)
    }

    fun categoryTotals(
        transactions: List<Transaction>,
        categories: List<Category>,
        periodKey: String,
        income: Boolean = false,
    ): List<CategoryTotal> {
        val filtered = transactions.filter {
            it.deletedAt == null && periodKeyOf(it) == periodKey &&
                (if (income) it.direction.isIncome else it.direction.isSpending)
        }
        val grouped = filtered.groupBy { it.categoryId }
        val total = filtered.sumOf { it.amountRial + it.feeRial }
        return grouped.map { (categoryId, list) ->
            val sum = list.sumOf { it.amountRial + it.feeRial }
            CategoryTotal(
                categoryId = categoryId,
                title = categories.firstOrNull { it.id == categoryId }?.title ?: "بدون دسته",
                totalRial = sum,
                count = list.size,
                share = if (total == 0L) 0.0 else sum.toDouble() / total,
            )
        }.sortedByDescending { it.totalRial }
    }

    fun monthlySeries(transactions: List<Transaction>, today: JalaliDate, months: Int = 6): List<MonthSummary> {
        val keys = (0 until months).map { offset ->
            JalaliDate(today.year, today.month, 1).plusMonths(-offset).periodKey()
        }.reversed()
        return keys.map { summary(transactions, it) }
    }

    fun averageMonthlyExpense(transactions: List<Transaction>, today: JalaliDate, months: Int = 3): Long {
        val series = monthlySeries(transactions, today, months)
        if (series.isEmpty()) return 0
        return series.sumOf { it.expenseRial } / series.size
    }

    fun topMerchants(transactions: List<Transaction>, periodKey: String, limit: Int = 5): List<MerchantTotal> =
        transactions
            .filter { it.deletedAt == null && periodKeyOf(it) == periodKey && it.direction.isSpending }
            .mapNotNull { tx -> tx.merchant?.takeIf { it.isNotBlank() }?.let { it to tx.amountRial + tx.feeRial } }
            .groupBy { it.first }
            .map { (merchant, list) -> MerchantTotal(merchant, list.sumOf { it.second }, list.size) }
            .sortedByDescending { it.totalRial }
            .take(limit)

    fun dailyExpenses(transactions: List<Transaction>, periodKey: String): List<DayExpense> {
        val days = mutableMapOf<JalaliDate, Long>()
        transactions
            .filter { it.deletedAt == null && periodKeyOf(it) == periodKey && it.direction.isSpending }
            .forEach { tx ->
                val date = JalaliDate.of(tx.occurredAt, zone)
                days[date] = (days[date] ?: 0L) + tx.amountRial + tx.feeRial
            }
        return days.map { (date, amount) -> DayExpense(date, amount) }.sortedBy { it.date }
    }

    fun cashflow(transactions: List<Transaction>, periodKey: String): List<CashflowPoint> {
        val byDay = mutableMapOf<JalaliDate, Long>()
        transactions
            .filter { it.deletedAt == null && periodKeyOf(it) == periodKey && it.direction != TxDirection.TRANSFER }
            .forEach { tx ->
                val date = JalaliDate.of(tx.occurredAt, zone)
                val delta = when {
                    tx.direction.isIncome -> tx.amountRial
                    tx.direction.isSpending -> -(tx.amountRial + tx.feeRial)
                    else -> 0L
                }
                byDay[date] = (byDay[date] ?: 0L) + delta
            }
        var running = 0L
        return byDay.entries.sortedBy { it.key }.map { (date, delta) ->
            running += delta
            CashflowPoint(date, delta, running)
        }
    }

    /** The transactions behind any displayed number, so every figure is tappable. */
    fun transactionsBehind(
        transactions: List<Transaction>,
        periodKey: String,
        categoryId: String? = null,
        merchant: String? = null,
    ): List<Transaction> = transactions.filter { tx ->
        tx.deletedAt == null && periodKeyOf(tx) == periodKey &&
            (categoryId == null || tx.categoryId == categoryId) &&
            (merchant == null || tx.merchant == merchant)
    }.sortedByDescending { it.occurredAt }

    fun periodKeyOf(tx: Transaction): String = JalaliDate.of(tx.occurredAt, zone).periodKey()

    fun monthLabel(periodKey: String): String {
        val parts = periodKey.split("-")
        val year = parts[0].toIntOrNull() ?: return periodKey
        val month = parts[1].toIntOrNull() ?: return periodKey
        return JalaliDate(year, month, 1).monthLabel()
    }
}
