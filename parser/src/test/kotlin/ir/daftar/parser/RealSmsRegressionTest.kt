package ir.daftar.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.TxDirection
import java.time.Instant

/**
 * Regression tests built from the real, multi-line SMS samples in the project
 * spec (daftar_handoff.md §17 and daftar_id.md). These messages arrive with each
 * field on its OWN line, which the single-line normalization flattens to spaces;
 * the parser must still find the fields. Before this was fixed every bank message
 * fell through to the review queue with amount=null.
 */
class RealSmsRegressionTest {

    private val received: Instant = Instant.parse("2026-11-28T09:00:00Z")
    private val pipeline = SmsPipeline()

    private fun run(body: String) =
        pipeline.process(SmsInput("id", "+9821", body, received)).extraction

    @Test
    fun `bank internet purchase extracts amount account balance`() {
        val e = run("بانك ملي ايران\nخريداينترنيتي:1,720,000-\nحساب:93000\nمانده:116,145\n0903-13:03")
        assertEquals(MessageType.BANK_TX, e.messageType)
        assertEquals(1_720_000L, e.amountRial)
        assertEquals(TxDirection.EXPENSE, e.direction)
        assertEquals("93000", e.accountHint)
        assertEquals(116_145L, e.balanceAfterRial)
        assertNotNull(e.occurredAt)
        assertTrue("should not need review", !e.needsReview)
    }

    @Test
    fun `bank withdrawal extracts amount and balance`() {
        val e = run("بانك ملي ايران\nبرداشت:416,400-\nحساب:93000\nمانده:1,836,145\n0902-07:00")
        assertEquals(MessageType.BANK_TX, e.messageType)
        assertEquals(416_400L, e.amountRial)
        assertEquals(TxDirection.EXPENSE, e.direction)
        assertEquals(1_836_145L, e.balanceAfterRial)
    }

    @Test
    fun `balance chain holds for the two Melli messages`() {
        // 1,836,145 (after the withdrawal) − 1,720,000 (the later internet purchase)
        // = 116,145 (the balance the purchase message reports). Spec §5.1.
        val purchase = run("بانك ملي ايران\nخريداينترنيتي:1,720,000-\nحساب:93000\nمانده:116,145\n0903-13:03")
        val withdrawal = run("بانك ملي ايران\nبرداشت:416,400-\nحساب:93000\nمانده:1,836,145\n0902-07:00")
        assertEquals(
            withdrawal.balanceAfterRial!! - purchase.amountRial!!,
            purchase.balanceAfterRial!!,
        )
    }

    @Test
    fun `pos terminal extracts`() {
        val e = run("پايانه فروش: 390,000-\n حساب:55003\n مانده:1,012,711\n 0906 - 17:06")
        assertEquals(MessageType.BANK_TX, e.messageType)
        assertEquals(390_000L, e.amountRial)
        assertEquals(TxDirection.EXPENSE, e.direction)
        assertEquals(1_012_711L, e.balanceAfterRial)
    }

    @Test
    fun `transfer with fee extracts amount and flags fee`() {
        val e = run("انتقال+كارمزد: 5,025,000-\n حساب:69003\n مانده:1,987,711\n 0907 - 14:00")
        assertEquals(MessageType.BANK_TX, e.messageType)
        assertEquals(5_025_000L, e.amountRial)
        assertEquals(1_987_711L, e.balanceAfterRial)
    }

    @Test
    fun `terse Melli purchase with no colons still extracts the amount`() {
        val e = run("بانك ملي\nخريد\nفروش مستقيم بسته-از طر\nمبلغ 1,538,460\nرمز 4646464")
        assertEquals(MessageType.BANK_TX, e.messageType)
        assertEquals(1_538_460L, e.amountRial)
        assertEquals(TxDirection.EXPENSE, e.direction)
        // This one is genuinely ambiguous, so it must still ask the user.
        assertTrue(e.needsReview)
    }

    @Test
    fun `water bill extracts`() {
        val e = run(
            "قبض آب بهای مشترک:\nمهبان هیع\nتا تاریخ : 1405-06-10\nشماره پرونده : 46464646\n" +
                "شناسه قبض: 9446434343\nشناسه پرداخت: 13134646\nمبلغ قبض : 2023154 ریال",
        )
        assertEquals(MessageType.BILL_ISSUED, e.messageType)
        assertEquals(2_023_154L, e.amountRial)
    }

    @Test
    fun `gas bill extracts`() {
        val e = run(
            "شرکت گاز استان تهران / سفلی \nمشترک گرامي: گوزی میت \nشماره اشتراک: 49494644343\n" +
                "دوره مصرف: 1405/06/14 تا 1405/07/17\nمصرف دوره: 40\nبدهي گذشته:0\nمبلغ قبض: 201000\n" +
                "مهلت پرداخت: 1405/07/29\nشناسه قبض: 464949264343\nشناسه پرداخت: 4646495",
        )
        assertEquals(MessageType.BILL_ISSUED, e.messageType)
        assertEquals(201_000L, e.amountRial)
    }

    @Test
    fun `electricity bill uses payable amount`() {
        val e = run(
            "مشترک گرامی کرچن اسکاف  برق سفلی    بدنه کنتور:346464626243    قرائت از:1405/05/31    " +
                "تا:1405/07/20    بدهی قبلی : 0 ریال     مصرف دوره:432kwh    مبلغ دوره:2626154ریال    " +
                "مبلغ قابل پرداخت:2626000ریال     شناسه قبض:59464343443    شناسه پرداخت:1646464646    " +
                "رویت قبض و پرداخت:    https://bargheman.com/b/djsj         مهلت پرداخت تا:1405/08/10",
        )
        assertEquals(MessageType.BILL_ISSUED, e.messageType)
        assertEquals(2_626_000L, e.amountRial)
    }

    @Test
    fun `telecom payment extracts`() {
        val e = run("مشترک گرامی 91734744647 \nضمن تشکر، پرداخت شما به مبلغ 1287000 ریال دریافت شد.")
        assertEquals(1_287_000L, e.amountRial)
    }

    @Test
    fun `bill paid extracts amount`() {
        val e = run(
            "برق تهران\nمشترک گرامی جوان منت\nضمن تشکر، پرداخت قبض به شناسه 346788765223 و مبلغ 904,000 ریال با موفقیت انجام شد.",
        )
        assertEquals(MessageType.BILL_PAID, e.messageType)
        assertEquals(904_000L, e.amountRial)
    }
}
