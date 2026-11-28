package ir.daftar.data.repo

import ir.daftar.core.model.Account
import ir.daftar.core.model.AccountKind
import ir.daftar.core.model.Bill
import ir.daftar.core.model.BillStatus
import ir.daftar.core.model.BillType
import ir.daftar.core.model.Category
import ir.daftar.core.model.CategoryKind
import ir.daftar.core.model.Credit
import ir.daftar.core.model.CreditStatus
import ir.daftar.core.model.CreditType
import ir.daftar.core.model.ReasonStatus
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.TxSource
import ir.daftar.core.model.Zones
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class BackupAccount(
    val id: String,
    val title: String,
    val kind: String,
    val digitsHint: String? = null,
    val issuerLabel: String? = null,
    val openingBalanceRial: Long = 0,
)

@Serializable
data class BackupTransaction(
    val id: String,
    val amountRial: Long,
    val feeRial: Long = 0,
    val direction: String,
    val occurredAt: Long,
    val accountId: String? = null,
    val categoryId: String? = null,
    val reason: String? = null,
    val reasonStatus: String = "CONFIRMED",
    val source: String = "IMPORT",
    val merchant: String? = null,
    val note: String? = null,
    val tags: List<String> = emptyList(),
)

@Serializable
data class BackupBill(
    val id: String,
    val type: String,
    val amountRial: Long,
    val dueDate: String? = null,
    val status: String = "UNPAID",
    val billIdentity: String? = null,
    val issuer: String? = null,
)

@Serializable
data class BackupCredit(
    val id: String,
    val type: String,
    val title: String,
    val initialRial: Long,
    val remainingRial: Long,
    val expiresAt: Long? = null,
    val status: String = "ACTIVE",
)

@Serializable
data class BackupCategory(val id: String, val title: String, val kind: String)

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val accounts: List<BackupAccount> = emptyList(),
    val categories: List<BackupCategory> = emptyList(),
    val transactions: List<BackupTransaction> = emptyList(),
    val bills: List<BackupBill> = emptyList(),
    val credits: List<BackupCredit> = emptyList(),
)

/**
 * Encrypted JSON backup. The envelope is PBKDF2(AES-256-GCM); without the user's
 * password the file is just noise. Nothing leaves the device.
 */
class BackupRepository(
    private val ledger: LedgerRepository,
    private val plans: PlanRepository,
    private val zone: ZoneId = Zones.IRAN,
) {

    private val json = Json { prettyPrint = false; encodeDefaults = true }

    suspend fun snapshot(): BackupPayload {
        val accounts = ledger.allAccounts().map {
            BackupAccount(it.id, it.title, it.kind.name, it.digitsHint, it.issuerLabel, it.openingBalanceRial)
        }
        val categories = ledger.allCategories().map { BackupCategory(it.id, it.title, it.kind.name) }
        val transactions = ledger.allTransactions().map {
            BackupTransaction(
                id = it.id,
                amountRial = it.amountRial,
                feeRial = it.feeRial,
                direction = it.direction.name,
                occurredAt = it.occurredAt.toEpochMilli(),
                accountId = it.accountId,
                categoryId = it.categoryId,
                reason = it.reason,
                reasonStatus = it.reasonStatus.name,
                source = it.source.name,
                merchant = it.merchant,
                note = it.note,
                tags = it.tags,
            )
        }
        val bills = plans.allBills().map {
            BackupBill(
                it.id, it.type.name, it.amountRial, it.dueDate?.toString(), it.status.name,
                it.billIdentity, it.issuer,
            )
        }
        val credits = plans.allCredits().map {
            BackupCredit(
                it.id, it.type.name, it.title, it.initialRial, it.remainingRial,
                it.expiresAt?.toEpochMilli(), it.status.name,
            )
        }
        return BackupPayload(
            accounts = accounts,
            categories = categories,
            transactions = transactions,
            bills = bills,
            credits = credits,
        )
    }

    suspend fun exportEncryptedJson(password: CharArray): String {
        val payloadJson = json.encodeToString(snapshot())
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val cipherText = cipher.doFinal(payloadJson.toByteArray(Charsets.UTF_8))
        return """
            {"v":1,"kdf":"PBKDF2WithHmacSHA256","iterations":120000,
             "salt":"${b64(salt)}","iv":"${b64(iv)}","ciphertext":"${b64(cipherText)}"}
        """.trimIndent().replace("\n", "")
    }

    suspend fun importEncryptedJson(payload: String, password: CharArray): Int {
        val root = Json.parseToJsonElement(payload).let { it as kotlinx.serialization.json.JsonObject }
        fun field(name: String): String =
            (root[name] as kotlinx.serialization.json.JsonPrimitive).content
        val salt = Base64.getDecoder().decode(field("salt"))
        val iv = Base64.getDecoder().decode(field("iv"))
        val cipherText = Base64.getDecoder().decode(field("ciphertext"))
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val plain = String(cipher.doFinal(cipherText), Charsets.UTF_8)
        val backup = json.decodeFromString<BackupPayload>(plain)

        backup.categories.forEach { category ->
            ledger.saveCategory(
                Category(
                    id = category.id,
                    title = category.title,
                    kind = runCatching { CategoryKind.valueOf(category.kind) }.getOrDefault(CategoryKind.EXPENSE),
                )
            )
        }
        backup.accounts.forEach { account ->
            ledger.saveAccount(
                Account(
                    id = account.id,
                    title = account.title,
                    kind = runCatching { AccountKind.valueOf(account.kind) }.getOrDefault(AccountKind.BANK),
                    digitsHint = account.digitsHint,
                    issuerLabel = account.issuerLabel,
                    openingBalanceRial = account.openingBalanceRial,
                )
            )
        }
        var imported = 0
        backup.transactions.forEach { tx ->
            ledger.addTransaction(
                Transaction(
                    id = tx.id,
                    amountRial = tx.amountRial,
                    feeRial = tx.feeRial,
                    direction = runCatching { TxDirection.valueOf(tx.direction) }.getOrDefault(TxDirection.EXPENSE),
                    occurredAt = Instant.ofEpochMilli(tx.occurredAt),
                    accountId = tx.accountId,
                    categoryId = tx.categoryId,
                    reason = tx.reason,
                    reasonStatus = runCatching { ReasonStatus.valueOf(tx.reasonStatus) }
                        .getOrDefault(ReasonStatus.CONFIRMED),
                    source = runCatching { TxSource.valueOf(tx.source) }.getOrDefault(TxSource.IMPORT),
                    merchant = tx.merchant,
                    note = tx.note,
                    tags = tx.tags,
                    createdAt = Instant.ofEpochMilli(tx.occurredAt),
                    updatedAt = Instant.now(),
                ),
                "import",
            )
            imported++
        }
        backup.bills.forEach { bill ->
            plans.saveBill(
                Bill(
                    id = bill.id,
                    type = runCatching { BillType.valueOf(bill.type) }.getOrDefault(BillType.OTHER),
                    issuer = bill.issuer,
                    amountRial = bill.amountRial,
                    dueDate = bill.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    status = runCatching { BillStatus.valueOf(bill.status) }.getOrDefault(BillStatus.UNPAID),
                    billIdentity = bill.billIdentity,
                ),
                "import:${bill.id}",
            )
        }
        backup.credits.forEach { credit ->
            plans.saveCredit(
                Credit(
                    id = credit.id,
                    type = runCatching { CreditType.valueOf(credit.type) }.getOrDefault(CreditType.OTHER),
                    title = credit.title,
                    initialRial = credit.initialRial,
                    remainingRial = credit.remainingRial,
                    expiresAt = credit.expiresAt?.let { Instant.ofEpochMilli(it) },
                    status = runCatching { CreditStatus.valueOf(credit.status) }.getOrDefault(CreditStatus.ACTIVE),
                )
            )
        }
        return imported
    }

    /** Plain CSV for spreadsheets; amounts stay integer rials. */
    suspend fun exportCsv(): String {
        val accounts = ledger.allAccounts().associateBy { it.id }
        val categories = ledger.allCategories().associateBy { it.id }
        val sb = StringBuilder()
        sb.appendLine("date,jalali_date,amount_rial,direction,category,account,reason,merchant,note,source")
        for (tx in ledger.allTransactions().sortedBy { it.occurredAt }) {
            val jalali = ir.daftar.core.model.JalaliDate.of(tx.occurredAt, zone).format(persianDigits = false)
            sb.appendLine(
                listOf(
                    tx.occurredAt.atZone(zone).toLocalDate().toString(),
                    jalali,
                    tx.amountRial.toString(),
                    tx.direction.name,
                    csv(categories[tx.categoryId]?.title ?: ""),
                    csv(accounts[tx.accountId]?.title ?: ""),
                    csv(tx.reason ?: ""),
                    csv(tx.merchant ?: ""),
                    csv(tx.note ?: ""),
                    tx.source.name,
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    private fun csv(value: String): String = "\"" + value.replace("\"", "'") + "\""

    private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun deriveKey(password: CharArray, salt: ByteArray): ByteArray {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password, salt, 120_000, 256)
        return factory.generateSecret(spec).encoded
    }
}
