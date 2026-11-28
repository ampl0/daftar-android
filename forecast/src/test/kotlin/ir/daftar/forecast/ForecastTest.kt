package ir.daftar.forecast

import ir.daftar.core.model.AccountKind
import ir.daftar.core.model.Bill
import ir.daftar.core.model.BillStatus
import ir.daftar.core.model.BillType
import ir.daftar.core.model.Category
import ir.daftar.core.model.CategoryKind
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.ReasonStatus
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.TxSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ForecastTest {

    private val zone = ZoneId.of("Asia/Tehran")

    private fun at(date: String, hour: Int = 12): Instant {
        val (y, m, d) = date.split("/").map { it.toInt() }
        return LocalDate.of(y, m, d).atTime(hour, 0).atZone(zone).toInstant()
    }

    private fun tx(
        id: String,
        amount: Long,
        direction: TxDirection,
        date: String,
        category: String? = null,
        merchant: String? = null,
        fee: Long = 0,
    ) = Transaction(
        id = id,
        amountRial = amount,
        feeRial = fee,
        direction = direction,
        occurredAt = at(date),
        categoryId = category,
        merchant = merchant,
        reasonStatus = ReasonStatus.CONFIRMED,
        source = TxSource.MANUAL,
    )

    private val food = Category("food", "خوراک", CategoryKind.EXPENSE)
    private val rent = Category("rent", "اجاره", CategoryKind.EXPENSE)
    private val salary = Category("salary", "حقوق", CategoryKind.INCOME)

    @Test
    fun `monthly summary ignores transfers and counts fees`() {
        val txns = listOf(
            tx("1", 10_000_000, TxDirection.INCOME, "2026/11/01", "salary"),
            tx("2", 2_000_000, TxDirection.EXPENSE, "2026/11/03", "food", fee = 5_000),
            tx("3", 5_000_000, TxDirection.TRANSFER, "2026/11/04"),
            tx("4", 1_500_000, TxDirection.EXPENSE, "2026/10/20", "food"), // 1405/07, previous month
        )
        val report = ReportEngine(zone).summary(txns, "1405-08")
        assertEquals(10_000_000L, report.incomeRial)
        assertEquals(2_005_000L, report.expenseRial)
        assertEquals(5_000_000L, report.transferRial)
        assertEquals(7_995_000L, report.savedRial)
    }

    @Test
    fun `category totals add up to the month expense`() {
        val txns = listOf(
            tx("1", 3_000_000, TxDirection.EXPENSE, "2026/11/03", "food"),
            tx("2", 7_000_000, TxDirection.EXPENSE, "2026/11/05", "rent"),
            tx("3", 100_000, TxDirection.EXPENSE, "2026/11/06", null),
        )
        val totals = ReportEngine(zone).categoryTotals(txns, listOf(food, rent), "1405-08")
        assertEquals(3, totals.size)
        assertEquals(7_000_000L, totals.first().totalRial)
        assertEquals("اجاره", totals.first().title)
        assertEquals(1.0, totals.sumOf { it.share }, 0.0001)
        assertEquals("بدون دسته", totals.last().title)
    }

    @Test
    fun `forecast follows the documented formula`() {
        val engine = ForecastEngine(zone)
        val today = JalaliDate(1405, 9, 7) // month has 30 days, 24 days remaining
        val forecast = engine.forecast(
            currentBalanceRial = 5_000_000,
            expectedIncomeRial = 10_000_000,
            knownCommitmentsRial = 2_000_000,
            averageDailyVariableExpenseRial = 100_000,
            today = today,
        )
        val expected = 5_000_000L + 10_000_000 - 2_000_000 - 100_000L * 24
        assertEquals(expected, forecast.endOfMonthBalanceRial)
        assertEquals(24, forecast.daysRemaining)
        assertEquals(0L, forecast.shortfallRial)
        assertEquals(2_500_000L, forecast.safeToSpendRial) // minus 10% reserve and commitments
    }

    @Test
    fun `forecast reports a shortfall when spending outruns income`() {
        val forecast = ForecastEngine(zone).forecast(
            currentBalanceRial = 1_000_000,
            expectedIncomeRial = 0,
            knownCommitmentsRial = 500_000,
            averageDailyVariableExpenseRial = 100_000,
            today = JalaliDate(1405, 9, 7),
        )
        assertTrue(forecast.endOfMonthBalanceRial < 0)
        assertEquals(1_900_000L, forecast.shortfallRial)
        assertEquals(-1_900_000L, forecast.endOfMonthBalanceRial)
    }

    @Test
    fun `first shortfall finds the day the money runs out`() {
        val today = JalaliDate(1405, 9, 7)
        val upcoming = listOf(
            UpcomingItem("b1", "برق", JalaliDate(1405, 9, 10).toLocalDate(), 2_000_000, "bill"),
            UpcomingItem("b2", "اجاره", JalaliDate(1405, 9, 20).toLocalDate(), 5_000_000, "obligation"),
        )
        val (firstDay, worst) = ForecastEngine(zone).firstShortfall(
            availableRial = 1_900_000,
            upcoming = upcoming,
            today = today,
            averageDailyExpenseRial = 50_000,
        )
        assertEquals(JalaliDate(1405, 9, 10).toLocalDate(), firstDay)
        assertTrue(worst > 0)
    }

    @Test
    fun `budget levels hit 80 and 100 percent`() {
        val budgeted = listOf(
            food.copy(budgetRial = 1_000_000),
            rent.copy(budgetRial = 10_000_000),
        )
        val txns = listOf(
            tx("1", 850_000, TxDirection.EXPENSE, "2026/11/03", "food"),
            tx("2", 10_500_000, TxDirection.EXPENSE, "2026/11/05", "rent"),
        )
        val statuses = ForecastEngine(zone).budgets(txns, budgeted, "1405-08").associateBy { it.categoryId }
        assertEquals(BudgetLevel.WARNING, statuses["food"]!!.level)
        assertEquals(BudgetLevel.OVER, statuses["rent"]!!.level)
        assertEquals(150_000L, statuses["food"]!!.remainingRial)
    }

    @Test
    fun `anomaly is flagged only when clearly above history`() {
        val txns = listOf(
            tx("h1", 1_000_000, TxDirection.EXPENSE, "2026/08/30", "food"), // 1405/06
            tx("h2", 1_000_000, TxDirection.EXPENSE, "2026/09/30", "food"), // 1405/07
            tx("h3", 1_000_000, TxDirection.EXPENSE, "2026/11/01", "food"), // 1405/08
            tx("c1", 3_500_000, TxDirection.EXPENSE, "2026/11/25", "food"), // 1405/09 (current)
            tx("c2", 1_100_000, TxDirection.EXPENSE, "2026/11/26", "rent"),
        )
        val anomalies = ForecastEngine(zone).anomalies(
            transactions = txns,
            categories = listOf(food, rent),
            today = JalaliDate(1405, 9, 7),
        )
        assertEquals(1, anomalies.size)
        assertEquals("food", anomalies.first().categoryId)
    }

    @Test
    fun `upcoming lists open bills and obligations within range`() {
        val today = JalaliDate(1405, 9, 7)
        val bills = listOf(
            Bill(
                id = "b1",
                type = BillType.ELECTRICITY,
                amountRial = 2_000_000,
                dueDate = JalaliDate(1405, 9, 20).toLocalDate(),
                status = BillStatus.UNPAID,
            ),
            Bill(
                id = "b2",
                type = BillType.WATER,
                amountRial = 1_000_000,
                dueDate = JalaliDate(1405, 8, 1).toLocalDate(),
                status = BillStatus.PAID,
            ),
        )
        val upcoming = ForecastEngine(zone).upcoming(bills, emptyList(), emptyList(), today)
        assertEquals(1, upcoming.size)
        assertEquals("b1", upcoming.first().id)
    }

    @Test
    fun `daily heat and cashflow stay consistent`() {
        val txns = listOf(
            tx("1", 1_000_000, TxDirection.INCOME, "2026/11/01"),
            tx("2", 400_000, TxDirection.EXPENSE, "2026/11/02"),
            tx("3", 100_000, TxDirection.EXPENSE, "2026/11/02"),
        )
        val report = ReportEngine(zone)
        val heat = report.dailyExpenses(txns, "1405-08")
        assertEquals(1, heat.size)
        assertEquals(500_000L, heat.first().expenseRial)
        val flow = report.cashflow(txns, "1405-08")
        assertEquals(2, flow.size)
        assertEquals(1_000_000L, flow.first().cumulativeRial)
        assertEquals(500_000L, flow.last().cumulativeRial)
    }

    @Test
    fun `account kinds have display labels`() {
        assertEquals("نقدی", AccountKind.CASH.label)
    }
}
