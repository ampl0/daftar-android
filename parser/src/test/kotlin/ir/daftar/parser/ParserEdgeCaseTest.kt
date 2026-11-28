package ir.daftar.parser

import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.TxDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ParserEdgeCaseTest {

    private val extractor = RuleBasedExtractor()
    private val tehran = Fixtures.tehran

    // ---------------------------------------------------------------- normalization

    @Test
    fun `arabic letters and digits are normalized`() {
        val raw = "بانك ملي / خريداينترنتي:۱٬۷۲۰٬۰۰۰- / حساب:۹۳۰۰۰ / مانده:۱۱۶٬۱۴۵ / ۰۹۰۳-۱۳:۰۳"
        val normalized = TextNormalizer.normalize(raw)
        assertFalse(normalized.contains("ي"))
        assertFalse(normalized.contains("ك"))
        assertTrue(normalized.contains("خریداینترنتی"))
        assertTrue(normalized.contains("1,720,000"))
    }

    @Test
    fun `zwnj and extra spaces are removed but words stay joined`() {
        assertEquals("خرید اینترنتی", TextNormalizer.normalize("خرید  اینترنتی"))
        assertEquals("کالابرگ", TextNormalizer.normalize("کالا\u200Cبرگ"))
        assertEquals("سلام", TextNormalizer.normalize("\u200Fسلام\u202C"))
    }

    @Test
    fun `multi part sms is joined and parsed once`() {
        val parts = listOf(
            SmsInput("1", "+98", "[بانک] بانک ملی / برداشت:416,400- / حساب:93000", Fixtures.receivedAt),
            SmsInput("2", "+98", "/ مانده:1,836,145 / 0902-07:00", Fixtures.receivedAt.plusSeconds(3)),
        )
        val result = SmsPipeline().processMultipart(parts)!!
        assertEquals(MessageType.BANK_TX, result.extraction.messageType)
        assertEquals(416_400L, result.extraction.amountRial)
        assertEquals(1_836_145L, result.extraction.balanceAfterRial)
        assertEquals(JalaliDate(1405, 9, 2), JalaliDate.of(result.extraction.occurredAt!!, tehran))
    }

    // ---------------------------------------------------------------- dates

    @Test
    fun `esfand to farvardin boundary drops back a year`() {
        // Received on 1405/01/05, the message says 1230 — that is 1404/12/30 (leap year).
        val received = JalaliDate(1405, 1, 5).toLocalDate().atStartOfDay(tehran).toInstant()
        val body = "[بانک] بانک ملی / برداشت:100,000- / حساب:93000 / مانده:900,000 / 1230-09:15"
        val e = extractor.extract(SmsInput("1", "+98", body, received))
        assertEquals(JalaliDate(1404, 12, 30), JalaliDate.of(e.occurredAt!!, tehran))
    }

    @Test
    fun `date without year stays in the received year when it is in the past`() {
        val e = extractor.extract(Fixtures.input(Fixtures.BANK_POS))
        assertEquals(1405, JalaliDate.of(e.occurredAt!!, tehran).year)
        assertEquals(9, JalaliDate.of(e.occurredAt!!, tehran).month)
    }

    @Test
    fun `persian digits in date are understood`() {
        val body = "[بانک] بانک ملی / برداشت:90,000- / حساب:93000 / مانده:910,000 / ۰۹۰۶-۱۷:۰۶"
        val e = extractor.extract(Fixtures.input(body))
        assertEquals(JalaliDate(1405, 9, 6), JalaliDate.of(e.occurredAt!!, tehran))
        assertEquals(17, e.occurredAt!!.atZone(tehran).hour)
    }

    // ---------------------------------------------------------------- amounts and signs

    @Test
    fun `plus sign means income and negative balance is allowed`() {
        val body = "[بانک] بانک ملی / واریز:2,500,000+ / حساب:93000 / مانده:-250,000 / 0905-10:00"
        val e = extractor.extract(Fixtures.input(body))
        assertEquals(TxDirection.INCOME, e.direction)
        assertEquals(2_500_000L, e.amountRial)
        assertEquals(-250_000L, e.balanceAfterRial)
    }

    @Test
    fun `toman bills are converted to rials and rial bills are not`() {
        val body = "قبض گاز مشترک / مبلغ 201,000 تومان / مهلت 1405/07/29 / شناسه قبض 464949264343"
        val e = extractor.extract(Fixtures.input(body))
        assertEquals(2_010_000L, e.amountRial)
    }

    @Test
    fun `amount parser rejects junk and understands grouping`() {
        assertEquals(1_720_000L, Amounts.parse("1,720,000"))
        assertEquals(1_720_000L, Amounts.parse("1.720.000"))
        assertEquals(2023154L, Amounts.parse("2023154"))
        assertNull(Amounts.parse("12.5"))
        assertNull(Amounts.parse("abc"))
    }

    // ---------------------------------------------------------------- accounts

    @Test
    fun `two accounts with the same last digits never share a balance chain`() {
        val first = extractor.extract(Fixtures.input(Fixtures.BANK_POS))
        val second = extractor.extract(
            Fixtures.input("[بانک] بانک صادرات / پايانه فروش: 120,000- / حساب:55003 / مانده:880,000 / 0906-18:00")
        )
        val points = listOf(
            BalancePoint("a1", "melli-55003", first.occurredAt!!, BalanceChain.signedDelta(TxDirection.EXPENSE, 390_000), 1_012_711),
            BalancePoint("b1", "saderat-55003", second.occurredAt!!, BalanceChain.signedDelta(TxDirection.EXPENSE, 120_000), 880_000),
        )
        assertTrue(BalanceChain.verify(points).isEmpty())
    }

    @Test
    fun `balance chain reports the missing amount for each gap`() {
        val t0 = Instant.parse("2026-11-26T06:00:00Z")
        val points = listOf(
            BalancePoint("t1", "acc", t0, -100_000, 900_000),
            BalancePoint("t2", "acc", t0.plusSeconds(3600), -50_000, 700_000),
            BalancePoint("t3", "acc", t0.plusSeconds(7200), +0, 700_000),
        )
        val gaps = BalanceChain.verify(points)
        assertEquals(1, gaps.size)
        assertEquals(150_000L, gaps[0].missingAmountRial)
    }

    // ---------------------------------------------------------------- classifier

    @Test
    fun `classifier distinguishes families`() {
        assertEquals(MessageType.BANK_TX, SmsClassifier.classify(TextNormalizer.normalizeSingleLine(Fixtures.BANK_POS)).type)
        assertEquals(MessageType.BILL_ISSUED, SmsClassifier.classify(TextNormalizer.normalizeSingleLine(Fixtures.WATER_BILL)).type)
        assertEquals(MessageType.BILL_PAID, SmsClassifier.classify(TextNormalizer.normalizeSingleLine(Fixtures.ELECTRICITY_BILL_PAID)).type)
        assertEquals(MessageType.OTP, SmsClassifier.classify(TextNormalizer.normalizeSingleLine(Fixtures.OTP)).type)
        assertEquals(MessageType.PROMO, SmsClassifier.classify(TextNormalizer.normalizeSingleLine(Fixtures.PROMO)).type)
        assertEquals(MessageType.UNKNOWN, SmsClassifier.classify("سلام خوبی؟").type)
    }

    @Test
    fun `templates recognise issuer families`() {
        val registry = TemplateRegistry(TemplateRegistry.builtIns())
        val water = registry.recognize(TextNormalizer.normalizeSingleLine(Fixtures.WATER_BILL))
        assertEquals(MessageType.BILL_ISSUED, water?.rule?.messageType)
        val bank = registry.recognize(TextNormalizer.normalizeSingleLine(Fixtures.BANK_POS))
        assertEquals(MessageType.BANK_TX, bank?.rule?.messageType)
        assertNull(registry.recognize("سلام"))
    }
}
