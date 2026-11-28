package ir.daftar.rules

import ir.daftar.core.model.Bill
import ir.daftar.core.model.BillStatus
import ir.daftar.core.model.BillType
import ir.daftar.core.model.Category
import ir.daftar.core.model.CategoryKind
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.LearnedRule
import ir.daftar.core.model.OccurrenceStatus
import ir.daftar.core.model.ReasonStatus
import ir.daftar.core.model.RecurringRule
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.TxSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class RulesEngineTest {

    private val zone = ZoneId.of("Asia/Tehran")

    private fun at(date: String, hour: Int = 12, minute: Int = 0): Instant {
        val (y, m, d) = date.split("/").map { it.toInt() }
        return LocalDate.of(y, m, d).atTime(hour, minute).atZone(zone).toInstant()
    }

    private fun tx(
        id: String,
        amount: Long,
        direction: TxDirection,
        date: String,
        account: String? = "acc-1",
        category: String? = null,
        merchant: String? = null,
        balance: Long? = null,
        hour: Int = 12,
        minute: Int = 0,
    ) = Transaction(
        id = id,
        amountRial = amount,
        direction = direction,
        occurredAt = at(date, hour, minute),
        accountId = account,
        categoryId = category,
        merchant = merchant,
        balanceAfterRial = balance,
        reasonStatus = ReasonStatus.CONFIRMED,
        source = TxSource.MANUAL,
    )

    // ---------------------------------------------------------------- recurring

    private val salaryRule = RecurringRule(
        id = "r1",
        title = "حقوق",
        direction = TxDirection.INCOME,
        amountRial = 10_000_000,
        amountToleranceRial = 200_000,
        expectedDay = 1,
        windowDays = 3,
    )

    @Test
    fun `recurring rule marks received, late and paid late`() {
        val today = JalaliDate(1405, 9, 7)
        val txns = listOf(
            tx("t1", 10_000_000, TxDirection.INCOME, "2026/10/23"), // 1405/08/01
            tx("t2", 10_050_000, TxDirection.INCOME, "2026/11/23"), // 1405/09/02
        )
        val occurrences = RecurringEngine(zone).evaluate(salaryRule, today, txns).associateBy { it.periodKey }
        assertEquals(OccurrenceStatus.LATE, occurrences["1405-06"]!!.status)
        assertEquals(OccurrenceStatus.LATE, occurrences["1405-07"]!!.status)
        assertEquals(OccurrenceStatus.RECEIVED, occurrences["1405-08"]!!.status)
        assertEquals("t1", occurrences["1405-08"]!!.transactionId)
        assertEquals(OccurrenceStatus.PAID_LATE, occurrences["1405-09"]!!.status)
        assertEquals(1, occurrences["1405-09"]!!.daysLate)
    }

    @Test
    fun `late rent paid next month settles the older period`() {
        val today = JalaliDate(1405, 9, 10)
        val rentRule = RecurringRule(
            id = "r2",
            title = "اجاره",
            direction = TxDirection.EXPENSE,
            amountRial = 8_000_000,
            amountToleranceRial = 100_000,
            expectedDay = 5,
            windowDays = 3,
        )
        // 1405/08/05 expected, paid 1405/09/02
        val txns = listOf(tx("r", 8_000_000, TxDirection.EXPENSE, "2026/11/23"))
        val occurrences = RecurringEngine(zone).evaluate(rentRule, today, txns).associateBy { it.periodKey }
        val august = occurrences["1405-08"]!!
        assertEquals(OccurrenceStatus.PAID_LATE, august.status)
        assertTrue("should record the delay", august.daysLate in 25..30)
        assertEquals(OccurrenceStatus.LATE, occurrences["1405-09"]!!.status)
    }

    @Test
    fun `recurring detector suggests a rule after three similar months`() {
        val today = JalaliDate(1405, 9, 7)
        val txns = listOf(
            tx("s1", 10_000_000, TxDirection.INCOME, "2026/08/23"), // 1405/06/01
            tx("s2", 10_200_000, TxDirection.INCOME, "2026/09/23"), // 1405/07/01
            tx("s3", 9_900_000, TxDirection.INCOME, "2026/10/23"), // 1405/08/01
        )
        val suggestions = RecurringDetector.detect(txns, today, zone)
        assertEquals(1, suggestions.size)
        assertEquals(3, suggestions.first().monthsSeen)
        assertTrue(suggestions.first().confidence >= 0.8)
    }

    // ---------------------------------------------------------------- bill matching

    @Test
    fun `bill matches a bank withdrawal within two days`() {
        val bill = Bill(
            id = "b1",
            type = BillType.ELECTRICITY,
            amountRial = 904_000,
            dueDate = JalaliDate(1405, 8, 10).toLocalDate(),
            issuedAt = at("2026/10/29"),  // 1405/08/07
            status = BillStatus.UNPAID,
        )
        val txns = listOf(tx("t1", 904_000, TxDirection.EXPENSE, "2026/10/31"))
        val matches = BillPaymentMatcher(zone).match(listOf(bill), txns)
        assertEquals(1, matches.size)
        assertEquals("b1", matches.first().billId)
        assertEquals(0L, matches.first().amountDifferenceRial)
        assertTrue(matches.first().confidence >= 0.9)
    }

    @Test
    fun `payment sms date anchors a bill issued weeks earlier`() {
        val bill = Bill(
            id = "b1",
            type = BillType.WATER,
            amountRial = 904_000,
            issuedAt = at("2026/10/10"),
            dueDate = JalaliDate(1405, 8, 10).toLocalDate(),
            status = BillStatus.UNPAID,
        )
        val txns = listOf(tx("t1", 904_000, TxDirection.EXPENSE, "2026/11/01"))
        val matcher = BillPaymentMatcher(zone)
        assertTrue(matcher.match(listOf(bill), txns).isEmpty())
        assertEquals(
            1,
            matcher.match(listOf(bill), txns, reference = at("2026/11/01")).size,
        )
    }

    @Test
    fun `too large an amount difference is not matched`() {
        val bill = Bill(
            id = "b1",
            type = BillType.ELECTRICITY,
            amountRial = 904_000,
            issuedAt = at("2026/10/29"),
            dueDate = JalaliDate(1405, 8, 10).toLocalDate(),
        )
        val txns = listOf(tx("t1", 950_000, TxDirection.EXPENSE, "2026/11/01"))
        assertTrue(BillPaymentMatcher(zone).match(listOf(bill), txns).isEmpty())
    }

    @Test
    fun `bill is found by its identity`() {
        val bill = Bill(id = "b1", type = BillType.WATER, amountRial = 100, billIdentity = "9446434343")
        val matcher = BillPaymentMatcher(zone)
        assertNotNull(matcher.findByIdentity(listOf(bill), "9446-434343"))
        assertNull(matcher.findByIdentity(listOf(bill), "0000"))
    }

    // ---------------------------------------------------------------- transfers & duplicates

    @Test
    fun `own account transfer is paired and marked neutral`() {
        val txns = listOf(
            tx("out", 5_000_000, TxDirection.EXPENSE, "2026/11/20", account = "acc-1", hour = 10),
            tx("in", 5_000_000, TxDirection.INCOME, "2026/11/20", account = "acc-2", hour = 11),
        )
        val pairs = InternalTransferMatcher.pair(txns, zone)
        assertEquals(1, pairs.size)
        assertEquals("out", pairs.first().fromTransactionId)
    }

    @Test
    fun `same movement twice is suggested as a duplicate`() {
        val txns = listOf(
            tx("a", 390_000, TxDirection.EXPENSE, "2026/11/27", balance = 1_012_711, hour = 17, minute = 6),
            tx("b", 390_000, TxDirection.EXPENSE, "2026/11/27", balance = 1_012_711, hour = 17, minute = 7),
        )
        val duplicates = DuplicateDetector.detect(txns)
        assertEquals(1, duplicates.size)
        assertTrue(duplicates.first().sameBalance)
    }

    // ---------------------------------------------------------------- reasons

    @Test
    fun `learned rule wins the chip list`() {
        val suggester = ReasonSuggester(
            learnedRules = listOf(
                LearnedRule(
                    id = "lr1",
                    title = "خرید عصرانه",
                    kind = "amount_range_time",
                    matchValue = "17-21",
                    minAmountRial = 375_000,
                    maxAmountRial = 405_000,
                    categoryId = "food",
                    reasonTemplate = "خرید روزانه فروشگاه",
                )
            ),
            categories = listOf(Category("food", "خوراک", CategoryKind.EXPENSE)),
            zone = zone,
        )
        val pos = tx(
            "p1", 390_000, TxDirection.EXPENSE, "2026/11/27",
            merchant = null, hour = 17, minute = 6,
        )
        val chips = suggester.suggest(pos, history = emptyList())
        assertEquals(SuggestionSource.LEARNED_RULE, chips.first().source)
        assertEquals("خرید روزانه فروشگاه", chips.first().reason)
        assertEquals("food", chips.first().categoryId)
    }

    @Test
    fun `history repeats the previous reason for the same merchant`() {
        val suggester = ReasonSuggester(zone = zone)
        val history = listOf(
            tx("h1", 120_000, TxDirection.EXPENSE, "2026/11/01", merchant = "کافه ونک").copy(
                reason = "صبحانه",
                categoryId = "food",
            )
        )
        val chips = suggester.suggest(
            tx("n1", 130_000, TxDirection.EXPENSE, "2026/11/20", merchant = "کافه ونک"),
            history,
        )
        assertTrue(chips.any { it.reason == "صبحانه" && it.source == SuggestionSource.HISTORY })
    }

    @Test
    fun `generic chips are always available`() {
        val chips = ReasonSuggester(zone = zone).suggest(
            tx("x", 25_000, TxDirection.EXPENSE, "2026/11/20"),
            emptyList(),
        )
        assertTrue(chips.any { it.label == "خانواده/دوستان" })
        assertTrue(chips.any { it.label == "بدهی" })
        assertTrue(chips.size <= 5)
    }

    @Test
    fun `late night learned rule wraps around midnight`() {
        val suggester = ReasonSuggester(zone = zone)
        val lateRule = LearnedRule(
            id = "lr-late",
            title = "خرید شبانه",
            kind = "amount_range_time",
            matchValue = "22-4",
            minAmountRial = 100_000,
            maxAmountRial = 200_000,
            categoryId = "food",
            reasonTemplate = "خرید شبانه",
        )
        assertTrue(suggester.ruleMatches(lateRule, tx("n1", 150_000, TxDirection.EXPENSE, "2026/11/27", hour = 23)))
        assertTrue(suggester.ruleMatches(lateRule, tx("n2", 150_000, TxDirection.EXPENSE, "2026/11/27", hour = 2)))
        assertTrue(!suggester.ruleMatches(lateRule, tx("n3", 150_000, TxDirection.EXPENSE, "2026/11/27", hour = 12)))
        assertEquals("22-4", suggester.timeWindowFor(tx("n4", 150_000, TxDirection.EXPENSE, "2026/11/27", hour = 1)))
    }

    @Test
    fun `learning produces merchant and amount rules`() {
        val suggester = ReasonSuggester(zone = zone)
        val pos = tx("p1", 390_000, TxDirection.EXPENSE, "2026/11/27", merchant = "فروشگاه رفاه", hour = 18)
        val rules = suggester.learnFrom(pos, "خرید روزانه", "food", "خوراک خانه")
        assertEquals(2, rules.size)
        assertTrue(rules.any { it.kind == "merchant_exact" })
        val amountRule = rules.first { it.kind == "amount_range_time" }
        assertEquals("17-21", amountRule.matchValue)
        assertTrue(suggester.ruleMatches(amountRule, pos))
    }
}
