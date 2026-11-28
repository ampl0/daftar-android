package ir.daftar.parser

import ir.daftar.core.model.Extraction
import ir.daftar.core.model.MessageType

/** The swap-in point for any extraction strategy (rules, on-device LLM, cloud). */
interface SmsExtractor {
    val id: String
    fun extract(input: SmsInput): Extraction
}

/**
 * Canonical transaction kinds printed by Iranian banks, mapped to a direction.
 * The list is intentionally open: unknown kinds still parse, they just get a
 * lower confidence and land in the review queue.
 */
object TxKinds {

    private data class Kind(val canonical: String, val direction: ir.daftar.core.model.TxDirection)

    private val table: List<Pair<String, Kind>> = listOf(
        "خریداینترنتی" to Kind("خرید اینترنتی", ir.daftar.core.model.TxDirection.EXPENSE),
        "خریداینترنتی" to Kind("خرید اینترنتی", ir.daftar.core.model.TxDirection.EXPENSE),
        "خرید" to Kind("خرید", ir.daftar.core.model.TxDirection.EXPENSE),
        "پایانهفروش" to Kind("پایانه فروش", ir.daftar.core.model.TxDirection.EXPENSE),
        "پایانه" to Kind("پایانه فروش", ir.daftar.core.model.TxDirection.EXPENSE),
        "برداشت" to Kind("برداشت", ir.daftar.core.model.TxDirection.EXPENSE),
        "برداشتوجه" to Kind("برداشت نقدی", ir.daftar.core.model.TxDirection.EXPENSE),
        "خریدشارژ" to Kind("خرید شارژ", ir.daftar.core.model.TxDirection.EXPENSE),
        "شارژ" to Kind("خرید شارژ", ir.daftar.core.model.TxDirection.EXPENSE),
        "قسط" to Kind("قسط", ir.daftar.core.model.TxDirection.EXPENSE),
        "پرداخت" to Kind("پرداخت", ir.daftar.core.model.TxDirection.EXPENSE),
        "پرداختقبض" to Kind("پرداخت قبض", ir.daftar.core.model.TxDirection.EXPENSE),
        "کارمزد" to Kind("کارمزد", ir.daftar.core.model.TxDirection.FEE),
        "انتقال" to Kind("انتقال", ir.daftar.core.model.TxDirection.EXPENSE),
        "انتقال+کارمزد" to Kind("انتقال+کارمزد", ir.daftar.core.model.TxDirection.EXPENSE),
        "واریز" to Kind("واریز", ir.daftar.core.model.TxDirection.INCOME),
        "واریزحقوق" to Kind("واریز حقوق", ir.daftar.core.model.TxDirection.INCOME),
        "حقوق" to Kind("واریز حقوق", ir.daftar.core.model.TxDirection.INCOME),
        "دریافت" to Kind("دریافت", ir.daftar.core.model.TxDirection.INCOME),
        "عودت" to Kind("عودت", ir.daftar.core.model.TxDirection.INCOME),
        "برگشت" to Kind("برگشت", ir.daftar.core.model.TxDirection.INCOME),
        "برگشتوجه" to Kind("برگشت وجه", ir.daftar.core.model.TxDirection.INCOME),
        "سود" to Kind("سود سپرده", ir.daftar.core.model.TxDirection.INCOME),
    )

    private fun compact(raw: String): String = raw
        .replace(" ", "")
        .replace("\u200C", "")
        .replace("ي", "ی")
        .replace("ك", "ک")
        .replace("\u0640", "")

    fun canonical(raw: String?): String? {
        if (raw == null) return null
        val key = compact(raw)
        if (key.isEmpty()) return null
        // Exact match first, then the longest prefix match ("خرید اینترنتی بسته").
        table.firstOrNull { it.first == key }?.let { return it.second.canonical }
        var best: Pair<Int, Kind>? = null
        for ((candidate, kind) in table) {
            if ((key.startsWith(candidate) || key.contains(candidate)) &&
                (best == null || candidate.length > best!!.first)
            ) {
                best = candidate.length to kind
            }
        }
        return best?.second?.canonical
    }

    fun directionOf(raw: String?): ir.daftar.core.model.TxDirection? {
        if (raw == null) return null
        val key = compact(raw)
        table.firstOrNull { it.first == key }?.let { return it.second.direction }
        var best: Pair<Int, Kind>? = null
        for ((candidate, kind) in table) {
            if ((key.startsWith(candidate) || key.contains(candidate)) &&
                (best == null || candidate.length > best!!.first)
            ) {
                best = candidate.length to kind
            }
        }
        return best?.second?.direction
    }

    fun isKnown(raw: String?): Boolean = directionOf(raw) != null

    /** SMS types that mean "this message is a bank movement". */
    fun bankMarkers(): List<String> = listOf(
        "برداشت", "واریز", "خریداینترنتی", "خرید اینترنتی", "پایانه فروش", "انتقال",
        "کارمزد", "موجودی", "مانده", "حساب:", "حساب :",
    )
}

/** Legacy helper kept for call sites that need the message type of a kind. */
fun MessageType.isBankLike(): Boolean = this == MessageType.BANK_TX
