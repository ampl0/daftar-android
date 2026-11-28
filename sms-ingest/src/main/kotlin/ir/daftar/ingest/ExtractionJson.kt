package ir.daftar.ingest

import ir.daftar.core.model.BillType
import ir.daftar.core.model.CreditType
import ir.daftar.core.model.Extraction
import ir.daftar.core.model.ExtractionSource
import ir.daftar.core.model.MessageType
import ir.daftar.core.model.TxDirection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate

/** Round-trips [Extraction] to JSON so the review queue can show exactly what was read. */
object ExtractionJson {

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(e: Extraction): String = buildJsonObject {
        put("messageType", e.messageType.name)
        put("confidence", e.confidence)
        put("source", e.source.name)
        e.amountRial?.let { put("amountRial", it) }
        e.direction?.let { put("direction", it.name) }
        e.feeRial?.let { put("feeRial", it) }
        e.accountHint?.let { put("accountHint", it) }
        e.balanceAfterRial?.let { put("balanceAfterRial", it) }
        e.occurredAt?.let { put("occurredAt", it.toString()) }
        e.billIdentity?.let { put("billIdentity", it) }
        e.paymentIdentity?.let { put("paymentIdentity", it) }
        e.dueDate?.let { put("dueDate", it.toString()) }
        e.expiresAt?.let { put("expiresAt", it.toString()) }
        e.merchant?.let { put("merchant", it) }
        e.issuerLabel?.let { put("issuerLabel", it) }
        e.bankName?.let { put("bankName", it) }
        e.txKind?.let { put("txKind", it) }
        e.billType?.let { put("billType", it.name) }
        e.subscriberName?.let { put("subscriberName", it) }
        e.subscriptionNo?.let { put("subscriptionNo", it) }
        e.usageAmount?.let { put("usageAmount", it) }
        e.usageUnit?.let { put("usageUnit", it) }
        e.periodAmountRial?.let { put("periodAmountRial", it) }
        e.previousDebtRial?.let { put("previousDebtRial", it) }
        e.periodFrom?.let { put("periodFrom", it.toString()) }
        e.periodTo?.let { put("periodTo", it.toString()) }
        e.packageName?.let { put("packageName", it) }
        e.volumeLabel?.let { put("volumeLabel", it) }
        e.creditType?.let { put("creditType", it.name) }
        e.creditExpiresAt?.let { put("creditExpiresAt", it.toString()) }
        e.operatorLabel?.let { put("operatorLabel", it) }
        put("needsReview", e.needsReview)
        put("hasExternalLink", e.hasExternalLink)
        e.templateId?.let { put("templateId", it) }
        put("reviewReasons", buildJsonArray { e.reviewReasons.forEach { add(JsonPrimitive(it)) } })
    }.toString()

    fun decode(text: String): Extraction? {
        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        return runCatching {
            Extraction(
                messageType = MessageType.valueOf(obj.str("messageType") ?: "UNKNOWN"),
                confidence = obj.num("confidence") ?: 0.0,
                source = obj.str("source")?.let { ExtractionSource.valueOf(it) } ?: ExtractionSource.RULE_TEMPLATE,
                amountRial = obj.long("amountRial"),
                direction = obj.str("direction")?.let { TxDirection.valueOf(it) },
                feeRial = obj.long("feeRial"),
                accountHint = obj.str("accountHint"),
                balanceAfterRial = obj.long("balanceAfterRial"),
                occurredAt = obj.str("occurredAt")?.let { runCatching { Instant.parse(it) }.getOrNull() },
                billIdentity = obj.str("billIdentity"),
                paymentIdentity = obj.str("paymentIdentity"),
                dueDate = obj.str("dueDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                expiresAt = obj.str("expiresAt")?.let { runCatching { Instant.parse(it) }.getOrNull() },
                merchant = obj.str("merchant"),
                issuerLabel = obj.str("issuerLabel"),
                bankName = obj.str("bankName"),
                txKind = obj.str("txKind"),
                billType = obj.str("billType")?.let { BillType.valueOf(it) },
                subscriberName = obj.str("subscriberName"),
                subscriptionNo = obj.str("subscriptionNo"),
                usageAmount = obj.num("usageAmount"),
                usageUnit = obj.str("usageUnit"),
                periodAmountRial = obj.long("periodAmountRial"),
                previousDebtRial = obj.long("previousDebtRial"),
                periodFrom = obj.str("periodFrom")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                periodTo = obj.str("periodTo")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                packageName = obj.str("packageName"),
                volumeLabel = obj.str("volumeLabel"),
                creditType = obj.str("creditType")?.let { CreditType.valueOf(it) },
                creditExpiresAt = obj.str("creditExpiresAt")?.let { runCatching { Instant.parse(it) }.getOrNull() },
                operatorLabel = obj.str("operatorLabel"),
                needsReview = obj.bool("needsReview") ?: false,
                hasExternalLink = obj.bool("hasExternalLink") ?: false,
                templateId = obj.str("templateId"),
                reviewReasons = obj["reviewReasons"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
            )
        }.getOrNull()
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.content?.takeIf { it != "null" }
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
}
