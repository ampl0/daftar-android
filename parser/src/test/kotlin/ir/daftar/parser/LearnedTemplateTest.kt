package ir.daftar.parser

import ir.daftar.core.model.MessageType
import ir.daftar.core.model.TxDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnedTemplateTest {

    private val sample =
        "[بانک] بانک ملی / خرید / فروش مستقیم بسته - از طر... / مبلغ 1,538,460 / رمز ****"

    @Test
    fun `label before a value is the last word`() {
        val normalized = TextNormalizer.normalizeSingleLine(sample)
        val index = normalized.indexOf("1,538,460")
        val label = TemplateLearner.labelBefore(normalized, index)
        assertTrue("got '$label'", label.contains("مبلغ"))
    }

    @Test
    fun `learned rule extracts the fields the user highlighted`() {
        val rule = TemplateLearner.buildRule(
            name = "خرید مستقیم",
            issuerLabel = "بانک ملی",
            messageType = MessageType.BANK_TX,
            sampleText = sample,
            highlights = mapOf("amount" to "1,538,460"),
        )
        assertNotNull(rule)
        val extraction = LearnedTemplateExtractor.apply(
            rule!!,
            TextNormalizer.normalizeSingleLine(sample),
            Fixtures.receivedAt,
            Fixtures.tehran,
        )
        assertNotNull(extraction)
        assertEquals(1_538_460L, extraction!!.amountRial)
        assertEquals(TxDirection.EXPENSE, extraction.direction)
        assertEquals(MessageType.BANK_TX, extraction.messageType)
        assertEquals("بانک ملی", extraction.issuerLabel)
    }

    @Test
    fun `learned rule works through the extractor when registered`() {
        val rule = TemplateLearner.buildRule(
            name = "آب — قالب جدید",
            issuerLabel = "آبفا",
            messageType = MessageType.BILL_ISSUED,
            sampleText = "قبض آب مشترک / مبلغ 2,023,154 ریال / مهلت 1405/06/10 / شناسه قبض 9446434343",
            highlights = mapOf(
                "amount" to "2,023,154",
                "due" to "1405/06/10",
                "billid" to "9446434343",
            ),
        )!!
        val extractor = RuleBasedExtractor(
            templates = TemplateRegistry(TemplateRegistry.builtIns() + rule),
            zone = Fixtures.tehran,
        )
        val extraction = extractor.extract(
            Fixtures.input("قبض آب مشترک / مبلغ 2,023,154 ریال / مهلت 1405/06/10 / شناسه قبض 9446434343")
        )
        assertEquals(MessageType.BILL_ISSUED, extraction.messageType)
        assertEquals(2_023_154L, extraction.amountRial)
        assertEquals("9446434343", extraction.billIdentity)
        assertEquals(ir.daftar.core.model.JalaliDate(1405, 6, 10).toLocalDate(), extraction.dueDate)
    }

    @Test
    fun `a rule that matches nothing returns null instead of guessing`() {
        val rule = TemplateLearner.buildRule(
            name = "test",
            issuerLabel = null,
            messageType = MessageType.BANK_TX,
            sampleText = sample,
            highlights = mapOf("amount" to "1,538,460"),
        )!!
        val extraction = LearnedTemplateExtractor.apply(rule, "سلام خوبی؟", Fixtures.receivedAt, Fixtures.tehran)
        assertEquals(null, extraction)
    }
}
