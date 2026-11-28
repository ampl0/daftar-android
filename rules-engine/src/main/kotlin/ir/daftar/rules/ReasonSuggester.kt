package ir.daftar.rules

import ir.daftar.core.model.Category
import ir.daftar.core.model.Counterparty
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.LearnedRule
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.Zones
import java.time.ZoneId

/** One tappable reason chip. */
data class ReasonSuggestion(
    val label: String,
    val reason: String,
    val categoryId: String?,
    val counterpartyId: String? = null,
    val score: Double,
    val source: SuggestionSource,
)

enum class SuggestionSource { LEARNED_RULE, HISTORY, AMOUNT_PATTERN, TIME_OF_DAY, GENERIC }

/**
 * Proposes the reason chips for the "۴۱۶,۴۰۰ ریال برداشت شد. برای چی بود؟"
 * notification: learned rules first, then merchant history, then amount/time
 * patterns, then a few always-useful options.
 */
class ReasonSuggester(
    private val learnedRules: List<LearnedRule> = emptyList(),
    private val categories: List<Category> = emptyList(),
    private val counterparties: List<Counterparty> = emptyList(),
    private val zone: ZoneId = Zones.IRAN,
) {

    fun suggest(tx: Transaction, history: List<Transaction>, limit: Int = 5): List<ReasonSuggestion> {
        val suggestions = mutableListOf<ReasonSuggestion>()

        // 1) Learned rules (highest trust).
        for (rule in learnedRules.filter { it.enabled }) {
            if (!ruleMatches(rule, tx)) continue
            val categoryTitle = categories.firstOrNull { it.id == rule.categoryId }?.title
            suggestions += ReasonSuggestion(
                label = rule.title.ifBlank { categoryTitle ?: "طبق عادت قبلی" },
                reason = rule.reasonTemplate ?: categoryTitle ?: rule.title,
                categoryId = rule.categoryId,
                counterpartyId = rule.counterpartyId,
                score = 1.0,
                source = SuggestionSource.LEARNED_RULE,
            )
        }

        // 2) Same merchant / same counterparty before.
        val merchant = tx.merchant ?: tx.note
        if (!merchant.isNullOrBlank()) {
            history
                .filter { it.id != tx.id && it.reasonStatus.isExplained }
                .filter { (it.merchant ?: it.note).equals(merchant, ignoreCase = true) }
                .groupBy { it.categoryId to it.reason }
                .mapValues { it.value.size }
                .entries
                .sortedByDescending { it.value }
                .take(2)
                .forEach { (key, count) ->
                    val (categoryId, reason) = key
                    if (reason.isNullOrBlank()) return@forEach
                    suggestions += ReasonSuggestion(
                        label = reason.take(24),
                        reason = reason,
                        categoryId = categoryId,
                        score = 0.6 + 0.05 * count,
                        source = SuggestionSource.HISTORY,
                    )
                }
        }

        // 3) Same-ish amount seen before (e.g. the monthly 390,000 cash withdrawal).
        history
            .filter { it.id != tx.id && it.reasonStatus.isExplained && it.reason != null }
            .filter { Math.abs(it.amountRial - tx.amountRial) <= (tx.amountRial / 20).coerceAtLeast(5_000) }
            .groupBy { it.reason }
            .mapValues { it.value.size }
            .entries
            .sortedByDescending { it.value }
            .take(1)
            .forEach { (reason, count) ->
                if (reason.isNullOrBlank()) return@forEach
                suggestions += ReasonSuggestion(
                    label = reason.take(24),
                    reason = reason,
                    categoryId = history.firstOrNull { it.reason == reason }?.categoryId,
                    score = 0.45 + 0.05 * count,
                    source = SuggestionSource.AMOUNT_PATTERN,
                )
            }

        // 4) Time-of-day heuristic for POS purchases.
        val hour = tx.occurredAt.atZone(zone).hour
        if (tx.reviewFlags.contains("pos") || tx.merchant != null) {
            val timeHint = when (hour) {
                in 7..10 -> "صبحانه / کافه"
                in 11..15 -> "ناهار"
                in 18..23 -> "شام / بیرون"
                else -> "خرید شبانه"
            }
            suggestions += ReasonSuggestion(
                label = timeHint,
                reason = timeHint,
                categoryId = null,
                score = 0.3,
                source = SuggestionSource.TIME_OF_DAY,
            )
        }

        // 5) Always-useful fallbacks from the spec.
        listOf(
            "خانواده/دوستان" to "کمک به خانواده یا دوستان",
            "بدهی" to "پرداخت بدهی",
        ).forEach { (label, reason) ->
            suggestions += ReasonSuggestion(
                label = label,
                reason = reason,
                categoryId = null,
                score = 0.2,
                source = SuggestionSource.GENERIC,
            )
        }

        return suggestions
            .filter { it.label.isNotBlank() }
            .distinctBy { it.label }
            .sortedByDescending { it.score }
            .take(limit)
    }

    fun ruleMatches(rule: LearnedRule, tx: Transaction): Boolean = when (rule.kind) {
        "merchant_exact" -> (tx.merchant ?: "").equals(rule.matchValue, ignoreCase = true)
        "merchant_contains" -> (tx.merchant ?: "").contains(rule.matchValue, ignoreCase = true)
        "amount_range" -> amountInRange(rule, tx)
        "amount_range_time" -> amountInRange(rule, tx) && withinTimeWindow(rule, tx)
        else -> false
    }

    private fun amountInRange(rule: LearnedRule, tx: Transaction): Boolean {
        val min = rule.minAmountRial ?: return false
        val max = rule.maxAmountRial ?: Long.MAX_VALUE
        return tx.amountRial in min..max
    }

    /** matchValue for amount_range_time is "18-23" (hour window), or "22-4" across midnight. */
    private fun withinTimeWindow(rule: LearnedRule, tx: Transaction): Boolean {
        val parts = rule.matchValue.split("-")
        if (parts.size != 2) return true
        val from = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return true
        val to = parts[1].toIntOrNull()?.takeIf { it in 0..23 } ?: return true
        val hour = tx.occurredAt.atZone(zone).hour
        // A late-night band such as 22-4 wraps around midnight; `hour in 22..4`
        // would be an empty range and silently disable the learned rule.
        return if (from <= to) hour in from..to else hour >= from || hour <= to
    }

    /** Learning from a correction: "پایانه فروش + ~۳۹۰ هزار + عصر → خوراک". */
    fun learnFrom(
        tx: Transaction,
        chargeTitle: String,
        categoryId: String?,
        reason: String,
        now: java.time.Instant = java.time.Instant.now(),
    ): List<LearnedRule> {
        val rules = mutableListOf<LearnedRule>()
        val merchant = tx.merchant
        if (!merchant.isNullOrBlank()) {
            rules += LearnedRule(
                id = "lr-merchant-${tx.id}",
                title = chargeTitle,
                kind = "merchant_exact",
                matchValue = merchant,
                categoryId = categoryId,
                reasonTemplate = reason,
                createdAt = now,
            )
        }
        // Amount band + time of day, the pattern the spec asks for explicitly.
        val band = 15_000L
        rules += LearnedRule(
            id = "lr-amount-${tx.id}",
            title = chargeTitle,
            kind = "amount_range_time",
            matchValue = timeWindowFor(tx),
            minAmountRial = (tx.amountRial - band).coerceAtLeast(1),
            maxAmountRial = tx.amountRial + band,
            categoryId = categoryId,
            reasonTemplate = reason,
            createdAt = now,
        )
        return rules
    }

    fun timeWindowFor(tx: Transaction): String = when (tx.occurredAt.atZone(zone).hour) {
        in 5..11 -> "5-11"
        in 12..16 -> "12-16"
        in 17..21 -> "17-21"
        else -> "22-4"
    }

    fun weekdayOf(tx: Transaction): Int = JalaliDate.of(tx.occurredAt, zone).weekdayIndex()
}
