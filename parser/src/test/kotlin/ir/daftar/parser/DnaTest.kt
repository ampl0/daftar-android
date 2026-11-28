package ir.daftar.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Tests for the structural-DNA fingerprint and the unsupervised clusterer. */
class DnaTest {

    private val received: Instant = Instant.parse("2026-11-28T09:00:00Z")

    @Test
    fun `dna collapses runs and keeps the field skeleton`() {
        // Same wording, different amount/account/date -> same DNA.
        val a = "بانك ملي ايران 1,720,000- حساب:93000 مانده:116,145 0903-13:03"
        val b = "بانك ملي ايران 416,400- حساب:55003 مانده:9,999,999 0902-07:00"
        val dnaA = SmsDna.extract(TextNormalizer.normalizeSingleLine(a))
        val dnaB = SmsDna.extract(TextNormalizer.normalizeSingleLine(b))
        assertEquals(dnaA, dnaB)
    }

    @Test
    fun `dna similarity is high for same family and low otherwise`() {
        val a = SmsDna.extract(TextNormalizer.normalizeSingleLine("برداشت 1000 حساب:123 مانده:999"))
        val b = SmsDna.extract(TextNormalizer.normalizeSingleLine("برداشت 5000 حساب:456 مانده:111"))
        val c = SmsDna.extract(TextNormalizer.normalizeSingleLine("قبض آب مبلغ 2023154 ریال مهلت 1405/06/10"))
        assertTrue(SmsDna.similarity(a, b) > 0.9)
        assertTrue(SmsDna.similarity(a, c) < 0.6)
    }

    @Test
    fun `clusterer learns a family and extracts the next message of it`() {
        val clusterer = DnaClusterer(minSamples = 2)
        // Three messages of the same (unknown) bank family, each in a newline layout.
        val samples = listOf(
            "بانك صادرات\nبرداشت:100,000-\nحساب:1111\nمانده:900,000\n0901-10:00",
            "بانك صادرات\nبرداشت:250,000-\nحساب:1111\nمانده:650,000\n0902-11:00",
            "بانك صادرات\nبرداشت:300,000-\nحساب:1111\nمانده:350,000\n0903-12:00",
        )
        val extractor = RuleBasedExtractor(dna = clusterer)
        samples.forEach { extractor.extract(SmsInput("id", "+98999", it, received)) }

        // Now a NEW message of the same family must extract via the DNA skeleton.
        val fresh = "بانك صادرات\nبرداشت:777,000-\nحساب:1111\nمانده:123,000\n0904-13:00"
        val e = extractor.extract(SmsInput("id2", "+98999", fresh, received))
        assertEquals(ir.daftar.core.model.MessageType.BANK_TX, e.messageType)
        assertEquals(777_000L, e.amountRial)
        assertEquals(ir.daftar.core.model.TxDirection.EXPENSE, e.direction)
    }

    @Test
    fun `clusterer returns null before a family is mature`() {
        val clusterer = DnaClusterer(minSamples = 3)
        val one = "بانك عجیب\nبرداشت:100,000-\nحساب:1\nمانده:2\n0901-10:00"
        clusterer.observe(TextNormalizer.normalizeSingleLine(one), "+98", null)
        assertNull(clusterer.extract(TextNormalizer.normalizeSingleLine(one), received))
    }

    @Test
    fun `observe groups similar messages into one cluster`() {
        val clusterer = DnaClusterer(similarityThreshold = 0.8)
        val c1 = clusterer.observe(TextNormalizer.normalizeSingleLine("برداشت 100 حساب:1 مانده:9"), "+98", null)
        val c2 = clusterer.observe(TextNormalizer.normalizeSingleLine("برداشت 200 حساب:2 مانده:8"), "+98", null)
        assertEquals(c1.id, c2.id)
        assertEquals(2, c1.count)
        assertNotNull(clusterer.clusters().firstOrNull { it.id == c1.id })
    }

    @Test
    fun `clusters survive a serialize-load round trip`() {
        val source = DnaClusterer(minSamples = 2)
        val extractor = RuleBasedExtractor(dna = source)
        listOf(
            "بانك صادرات\nبرداشت:100,000-\nحساب:1111\nمانده:900,000\n0901-10:00",
            "بانك صادرات\nبرداشت:250,000-\nحساب:1111\nمانده:650,000\n0902-11:00",
        ).forEach { extractor.extract(SmsInput("id", "+98999", it, received)) }

        val restored = DnaClusterer(minSamples = 2)
        restored.loadFrom(source.serialize())

        val fresh = "بانك صادرات\nبرداشت:777,000-\nحساب:1111\nمانده:123,000\n0904-13:00"
        val e = restored.extract(TextNormalizer.normalizeSingleLine(fresh), received)
        assertNotNull(e)
        assertEquals(777_000L, e!!.amountRial)
    }
}
