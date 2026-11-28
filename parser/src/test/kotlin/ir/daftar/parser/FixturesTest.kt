package ir.daftar.parser

import ir.daftar.core.model.BillType
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.TxDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FixturesTest {

    private val pipeline = SmsPipeline()

    private fun extract(body: String, address: String = "+9821000000000") =
        pipeline.process(Fixtures.input(body, address)).extraction

    // ---------------------------------------------------------------- bank

    @Test
    fun `internet purchase with arabic yeh and balance`() {
        val e = extract(Fixtures.BANK_INTERNET_PURCHASE)
        assertEquals(MessageType.BANK_TX, e.messageType)
        assertEquals(TxDirection.EXPENSE, e.direction)
        assertEquals(1_720_000L, e.amountRial)
        assertEquals("93000", e.accountHint)
        assertEquals(116_145L, e.balanceAfterRial)
        assertEquals("خرید اینترنتی", e.txKind)
        assertFalse(e.needsReview)
        val occurred = JalaliDate.of(e.occurredAt!!, Fixtures.tehran)
        assertEquals(JalaliDate(1405, 9, 3), occurred)
        assertEquals(13, e.occurredAt!!.atZone(Fixtures.tehran).hour)
    }

    @Test
    fun `withdrawal and balance chain add up`() {
        val withdrawal = extract(Fixtures.BANK_WITHDRAWAL)
        val purchase = extract(Fixtures.BANK_INTERNET_PURCHASE)
        assertEquals(416_400L, withdrawal.amountRial)
        assertEquals(1_836_145L, withdrawal.balanceAfterRial)

        val points = listOf(
            BalancePoint(
                transactionId = "t1",
                accountId = "acc-93000",
                occurredAt = withdrawal.occurredAt!!,
                signedDeltaRial = BalanceChain.signedDelta(TxDirection.EXPENSE, 416_400),
                balanceAfterRial = 1_836_145,
            ),
            BalancePoint(
                transactionId = "t2",
                accountId = "acc-93000",
                occurredAt = purchase.occurredAt!!,
                signedDeltaRial = BalanceChain.signedDelta(TxDirection.EXPENSE, 1_720_000),
                balanceAfterRial = 116_145,
            ),
        )
        assertTrue("the real chain must add up", BalanceChain.verify(points).isEmpty())

        val broken = points.toMutableList()
        broken[1] = broken[1].copy(balanceAfterRial = 500_000)
        val gaps = BalanceChain.verify(broken)
        assertEquals(1, gaps.size)
        assertEquals(116_145L, gaps[0].expectedBalanceRial)
        assertEquals(500_000L, gaps[0].actualBalanceRial)
        assertEquals(383_855L, gaps[0].differenceRial)
        assertTrue(gaps[0].suggestsMissingSms)
    }

    @Test
    fun `transfer with fee flags the unknown fee instead of inventing one`() {
        val e = extract(Fixtures.BANK_TRANSFER_FEE)
        assertEquals(MessageType.BANK_TX, e.messageType)
        assertEquals(5_025_000L, e.amountRial)
        assertNull("fee must never be guessed", e.feeRial)
        assertTrue(e.needsReview)
        assertTrue(e.reviewReasons.contains(ir.daftar.core.model.ReviewFlags.FEE_UNKNOWN))
        assertEquals(1_987_711L, e.balanceAfterRial)
    }

    @Test
    fun `pos purchase is an expense and date segment tolerates spaces`() {
        val e = extract(Fixtures.BANK_POS)
        assertEquals(390_000L, e.amountRial)
        assertEquals(TxDirection.EXPENSE, e.direction)
        assertEquals("پایانه فروش", e.txKind)
        assertEquals(1_012_711L, e.balanceAfterRial)
        assertEquals(JalaliDate(1405, 9, 6), JalaliDate.of(e.occurredAt!!, Fixtures.tehran))
        assertEquals(17, e.occurredAt!!.atZone(Fixtures.tehran).hour)
    }

    @Test
    fun `ambiguous package purchase is kept with medium confidence and asks for a reason`() {
        val e = extract(Fixtures.BANK_AMBIGUOUS_PACKAGE)
        assertEquals(MessageType.BANK_TX, e.messageType)
        assertEquals(1_538_460L, e.amountRial)
        assertEquals(TxDirection.EXPENSE, e.direction)
        assertTrue("confidence must be medium", e.confidence in 0.3..0.7)
        assertTrue(e.needsReview)
        assertTrue(e.reviewReasons.contains(ir.daftar.core.model.ReviewFlags.POSSIBLE_PACKAGE_PURCHASE))
    }

    // ---------------------------------------------------------------- bills

    @Test
    fun `water bill is unpaid with due date and both identities`() {
        val e = extract(Fixtures.WATER_BILL)
        assertEquals(MessageType.BILL_ISSUED, e.messageType)
        assertEquals(BillType.WATER, e.billType)
        assertEquals(2_023_154L, e.amountRial)
        assertEquals("9446434343", e.billIdentity)
        assertEquals("13134646", e.paymentIdentity)
        assertEquals(JalaliDate(1405, 6, 10).toLocalDate(), e.dueDate)
        assertFalse(e.needsReview)
    }

    @Test
    fun `gas bill reads usage period and due date`() {
        val e = extract(Fixtures.GAS_BILL)
        assertEquals(MessageType.BILL_ISSUED, e.messageType)
        assertEquals(BillType.GAS, e.billType)
        assertEquals(201_000L, e.amountRial)
        assertEquals(40.0, e.usageAmount!!, 0.001)
        assertEquals(JalaliDate(1405, 7, 29).toLocalDate(), e.dueDate)
        assertEquals("464949264343", e.billIdentity)
        assertEquals(JalaliDate(1405, 6, 14).toLocalDate(), e.periodFrom)
        assertEquals(JalaliDate(1405, 7, 17).toLocalDate(), e.periodTo)
    }

    @Test
    fun `electricity uses the payable amount and keeps the period amount`() {
        val e = extract(Fixtures.ELECTRICITY_BILL)
        assertEquals(BillType.ELECTRICITY, e.billType)
        assertEquals(2_626_000L, e.amountRial)
        assertEquals(2_626_154L, e.periodAmountRial)
        assertEquals(432.0, e.usageAmount!!, 0.001)
        assertEquals("kwh", e.usageUnit!!.lowercase())
        assertEquals(JalaliDate(1405, 8, 10).toLocalDate(), e.dueDate)
    }

    @Test
    fun `bill payment matches by bill identity`() {
        val e = extract(Fixtures.ELECTRICITY_BILL_PAID, address = "[برق تهران]")
        assertEquals(MessageType.BILL_PAID, e.messageType)
        assertEquals("346788765223", e.billIdentity)
        assertEquals(904_000L, e.amountRial)
        assertEquals(BillType.ELECTRICITY, e.billType)
        assertFalse(e.needsReview)
    }

    @Test
    fun `telecom payment without a bill identity is recorded as a mobile payment`() {
        val e = extract(Fixtures.HAMRAH_AVAL_PAYMENT, address = "[همراه اول]")
        assertEquals(MessageType.TELECOM_PAYMENT, e.messageType)
        assertEquals(1_287_000L, e.amountRial)
        assertEquals("همراه اول", e.operatorLabel)
    }

    // ---------------------------------------------------------------- packages / credits / promo / otp

    @Test
    fun `raytel package expiry becomes a reminder source`() {
        val e = extract(Fixtures.RAYTEL_PACKAGE, address = "[رایتل]")
        assertEquals(MessageType.PACKAGE_EXPIRY, e.messageType)
        assertEquals("آدرنالین", e.packageName)
        assertEquals("25 گیگابایت", e.volumeLabel)
        val expiresAt = e.expiresAt!!
        val expires = JalaliDate.of(expiresAt, Fixtures.tehran)
        assertEquals(JalaliDate(1405, 8, 25), expires)
        assertEquals(23, expiresAt.atZone(Fixtures.tehran).hour)
        assertEquals(49, expiresAt.atZone(Fixtures.tehran).minute)
    }

    @Test
    fun `promo is ignored by default`() {
        val result = pipeline.process(Fixtures.input(Fixtures.PROMO, address = "DIGIKALA"))
        assertEquals(MessageType.PROMO, result.extraction.messageType)
        assertEquals(null, result.extraction.amountRial)
    }

    @Test
    fun `otp is never stored`() {
        val result = pipeline.process(Fixtures.input(Fixtures.OTP))
        assertEquals(MessageType.OTP, result.extraction.messageType)
        assertEquals("[رمز یک‌بارمصرف حذف شد]", result.storedBody)
        assertFalse(result.storedBody.contains("884422"))
        assertNull(result.extraction.amountRial)
    }

    @Test
    fun `password inside a normal transaction is masked but the transaction survives`() {
        val body = "[بانک] پايانه فروش: 390,000- / حساب:55003 / مانده:1,012,711 / رمز 4455 / 0906 - 17:06"
        val result = pipeline.process(Fixtures.input(body))
        assertEquals(MessageType.BANK_TX, result.extraction.messageType)
        assertEquals(390_000L, result.extraction.amountRial)
        assertFalse(result.storedBody.contains("4455"))
        assertTrue(result.storedBody.contains("••••"))
    }

    @Test
    fun `external link is flagged and not opened`() {
        val body = "قبض برق مشترک ... مبلغ قابل پرداخت 2626000 / مهلت 1405/08/10 / شناسه قبض 346788765220 / http://bit.ly/xyz"
        val result = pipeline.process(Fixtures.input(body))
        assertTrue(result.extraction.hasExternalLink)
        assertTrue(result.extraction.reviewReasons.contains(ir.daftar.core.model.ReviewFlags.EXTERNAL_LINK))
        assertEquals(listOf("http://bit.ly/xyz"), result.externalLinks)
    }

    @Test
    fun `unknown message goes to the review box instead of being dropped`() {
        val result = pipeline.process(Fixtures.input("سلام، فردا ساعت ۵ می‌بینمت"))
        assertEquals(MessageType.UNKNOWN, result.extraction.messageType)
        assertTrue(result.extraction.needsReview)
        assertEquals(1, result.extraction.reviewReasons.size)
    }

    @Test
    fun `dedup keys are stable and differ per message`() {
        val a = pipeline.process(Fixtures.input(Fixtures.BANK_POS), providerId = "42")
        val b = pipeline.process(Fixtures.input(Fixtures.BANK_POS), providerId = "42")
        val c = pipeline.process(Fixtures.input(Fixtures.BANK_POS), providerId = "43")
        assertEquals(a.dedupKey, b.dedupKey)
        assertNotNull(a.dedupKey)
        assertTrue(a.dedupKey != c.dedupKey)

        val fingerprint1 = Dedup.transactionFingerprint("acc", 390_000, Fixtures.receivedAt)
        val fingerprint2 = Dedup.transactionFingerprint("acc", 390_000, Fixtures.receivedAt)
        assertEquals(fingerprint1, fingerprint2)
        assertTrue(fingerprint1 != Dedup.transactionFingerprint("acc", 390_001, Fixtures.receivedAt))

        assertEquals(
            Dedup.billKey("9446434343", BillType.WATER, "آب", "1", "1405-06-10", 100),
            Dedup.billKey("9446434343", BillType.WATER, "دیگر", null, null, 5),
        )
    }
}
