package ir.daftar.parser

import ir.daftar.core.model.MessageType
import ir.daftar.core.model.TemplateOrigin
import ir.daftar.core.model.TemplateRule
import java.time.Instant

/**
 * The template layer that runs first in the pipeline.
 *
 * A template is a recognizer for one issuer's wording: it identifies the issuer
 * and the message family, and boosts confidence. Field extraction itself lives in
 * the typed parsers, so a template can never invent an amount. Users can add or
 * edit templates from inside the app (messageType + regex + issuer label).
 */
class TemplateRegistry(templates: List<TemplateRule> = builtIns()) {

    data class RecognizedTemplate(val rule: TemplateRule, val match: MatchResult)

    private val compiled: List<Pair<TemplateRule, Regex>> = templates
        .filter { it.enabled }
        .sortedBy { it.priority }
        .mapNotNull { rule ->
            runCatching { rule to Regex(rule.bodyPattern, RegexOption.IGNORE_CASE) }.getOrNull()
        }

    fun recognize(normalized: String): RecognizedTemplate? {
        for ((rule, regex) in compiled) {
            val match = regex.find(normalized) ?: continue
            return RecognizedTemplate(rule, match)
        }
        return null
    }

    fun all(): List<TemplateRule> = compiled.map { it.first }

    companion object {

        fun builtIns(): List<TemplateRule> = listOf(
            bankSlash(),
            billWater(),
            billGas(),
            billElectricity(),
            billPayment(),
            telecomPayment(),
            packageExpiry(),
            promo(),
        )

        private fun tpl(
            id: String,
            name: String,
            type: MessageType,
            issuer: String?,
            priority: Int,
            pattern: String,
            sample: String? = null,
        ) = TemplateRule(
            id = id,
            name = name,
            issuerLabel = issuer,
            messageType = type,
            priority = priority,
            origin = TemplateOrigin.BUILT_IN,
            bodyPattern = pattern,
            sampleText = sample,
            createdAt = Instant.EPOCH,
            updatedAt = Instant.EPOCH,
        )

        /** Canonical Iranian bank format: bank / kind:amount / account / balance / date. */
        fun bankSlash() = tpl(
            "bank.slash.generic",
            "بانک — قالب اسلش",
            MessageType.BANK_TX,
            null,
            10,
            "^(?:\\[[^\\]]+\\]\\s*)?(?:[^/:]+/\\s*)?[^/:]+:\\s*[0-9][0-9,]*\\s*[-+]?\\s*/\\s*حساب\\s*:\\s*\\d",
            "[بانک] بانک ملی ایران / خریداینترنتی:1,720,000- / حساب:93000 / مانده:116,145 / 0903-13:03",
        )

        fun billWater() = tpl(
            "bill.water",
            "قبض آب",
            MessageType.BILL_ISSUED,
            null,
            20,
            "قبض\\s*آب[^\\n]*(شناسه\\s*قبض|آب\\s*بها)",
        )

        fun billGas() = tpl(
            "bill.gas",
            "قبض گاز",
            MessageType.BILL_ISSUED,
            null,
            21,
            "قبض\\s*گاز|گاز[^\\n]*شناسه\\s*قبض",
        )

        fun billElectricity() = tpl(
            "bill.electricity",
            "قبض برق",
            MessageType.BILL_ISSUED,
            null,
            22,
            "(قبض\\s*برق|برق[^\\n]*شناسه\\s*قبض)",
        )

        fun billPayment() = tpl(
            "bill.payment",
            "تأیید پرداخت قبض",
            MessageType.BILL_PAID,
            null,
            15,
            "پرداخت\\s*قبض[^\\n]*(شناسه|موفق)",
        )

        fun telecomPayment() = tpl(
            "telecom.payment",
            "پرداخت موبایل",
            MessageType.TELECOM_PAYMENT,
            null,
            16,
            "پرداخت\\s*شما\\s*به\\s*مبلغ",
        )

        fun packageExpiry() = tpl(
            "package.expiry",
            "انقضای بسته",
            MessageType.PACKAGE_EXPIRY,
            null,
            18,
            "مهلت\\s*استفاده[^\\n]*تا\\s*14\\d{2}",
        )

        fun promo() = tpl(
            "promo.generic",
            "تبلیغ",
            MessageType.PROMO,
            null,
            90,
            "(کد\\s*تخفیف|تخفیف\\s*ویژه|فروش\\s*ویژه|کد\\s*MDK)",
        )
    }
}
