package ir.daftar.data.db

import ir.daftar.core.model.Account
import ir.daftar.core.model.AuditAction
import ir.daftar.core.model.AuditLogEntry
import ir.daftar.core.model.Bill
import ir.daftar.core.model.Category
import ir.daftar.core.model.Counterparty
import ir.daftar.core.model.Credit
import ir.daftar.core.model.EntryTemplate
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.LearnedRule
import ir.daftar.core.model.Obligation
import ir.daftar.core.model.PackageEntitlement
import ir.daftar.core.model.ParseResultRecord
import ir.daftar.core.model.RecurringOccurrence
import ir.daftar.core.model.RecurringRule
import ir.daftar.core.model.Reminder
import ir.daftar.core.model.ReviewItem
import ir.daftar.core.model.SmsRaw
import ir.daftar.core.model.SmsSourceSetting
import ir.daftar.core.model.TemplateRule
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TransactionSplit
import java.time.Instant
import java.time.LocalDate

private fun Long?.toInstant(): Instant? = this?.let { Instant.ofEpochMilli(it) }
private fun Instant?.toMillis(): Long? = this?.toEpochMilli()
private fun String?.toDate(): LocalDate? = this?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
private fun LocalDate?.toStringOrNull(): String? = this?.toString()

fun AccountEntity.toModel() = Account(
    id = id,
    title = title,
    kind = kind,
    digitsHint = digitsHint,
    issuerLabel = issuerLabel,
    openingBalanceRial = openingBalanceRial,
    lastKnownBalanceRial = lastKnownBalanceRial,
    lastKnownBalanceAt = lastKnownBalanceAt.toInstant(),
    archived = archived,
    sortOrder = sortOrder,
    createdAt = Instant.ofEpochMilli(createdAt),
    updatedAt = Instant.ofEpochMilli(updatedAt),
)

fun Account.toEntity() = AccountEntity(
    id = id,
    title = title,
    kind = kind,
    digitsHint = digitsHint,
    issuerLabel = issuerLabel,
    openingBalanceRial = openingBalanceRial,
    lastKnownBalanceRial = lastKnownBalanceRial,
    lastKnownBalanceAt = lastKnownBalanceAt.toMillis(),
    archived = archived,
    sortOrder = sortOrder,
    createdAt = createdAt.toEpochMilli(),
    updatedAt = updatedAt.toEpochMilli(),
)

fun CategoryEntity.toModel() = Category(
    id = id,
    title = title,
    kind = kind,
    parentId = parentId,
    iconKey = iconKey,
    colorArgb = colorArgb,
    archived = archived,
    sortOrder = sortOrder,
    budgetRial = budgetRial,
)

fun Category.toEntity() = CategoryEntity(
    id = id,
    title = title,
    kind = kind,
    parentId = parentId,
    iconKey = iconKey,
    colorArgb = colorArgb,
    archived = archived,
    sortOrder = sortOrder,
    budgetRial = budgetRial,
)

fun CounterpartyEntity.toModel() = Counterparty(id, name, kind, note, archived)

fun Counterparty.toEntity() = CounterpartyEntity(id, name, kind, note, archived)

fun TransactionEntity.toModel() = Transaction(
    id = id,
    amountRial = amountRial,
    feeRial = feeRial,
    direction = direction,
    occurredAt = Instant.ofEpochMilli(occurredAt),
    accountId = accountId,
    toAccountId = toAccountId,
    categoryId = categoryId,
    reason = reason,
    reasonStatus = reasonStatus,
    source = source,
    confidence = confidence,
    smsRawId = smsRawId,
    billId = billId,
    obligationId = obligationId,
    creditId = creditId,
    recurringId = recurringId,
    counterpartyId = counterpartyId,
    merchant = merchant,
    note = note,
    tags = tagsJson.let { raw ->
        if (raw.isBlank() || raw == "[]") emptyList()
        else raw.trim('[', ']').split(',').map { it.trim().trim('"') }.filter { it.isNotEmpty() }
    },
    receiptUri = receiptUri,
    balanceAfterRial = balanceAfterRial,
    reviewFlags = reviewFlagsJson.let { raw ->
        if (raw.isBlank() || raw == "[]") emptyList()
        else raw.trim('[', ']').split(',').map { it.trim().trim('"') }.filter { it.isNotEmpty() }
    },
    createdAt = Instant.ofEpochMilli(createdAt),
    updatedAt = Instant.ofEpochMilli(updatedAt),
    deletedAt = deletedAt.toInstant(),
)

fun Transaction.toEntity() = TransactionEntity(
    id = id,
    amountRial = amountRial,
    feeRial = feeRial,
    direction = direction,
    occurredAt = occurredAt.toEpochMilli(),
    accountId = accountId,
    toAccountId = toAccountId,
    categoryId = categoryId,
    reason = reason,
    reasonStatus = reasonStatus,
    source = source,
    confidence = confidence,
    smsRawId = smsRawId,
    billId = billId,
    obligationId = obligationId,
    creditId = creditId,
    recurringId = recurringId,
    counterpartyId = counterpartyId,
    merchant = merchant,
    note = note,
    tagsJson = tags.joinToString(prefix = "[", postfix = "]") { "\"${it.replace("\"", "")}\"" },
    receiptUri = receiptUri,
    balanceAfterRial = balanceAfterRial,
    reviewFlagsJson = reviewFlags.joinToString(prefix = "[", postfix = "]") { "\"${it.replace("\"", "")}\"" },
    createdAt = createdAt.toEpochMilli(),
    updatedAt = updatedAt.toEpochMilli(),
    deletedAt = deletedAt.toMillis(),
)

fun TransactionSplitEntity.toModel() = TransactionSplit(id, transactionId, categoryId, amountRial, note)

fun TransactionSplit.toEntity() = TransactionSplitEntity(id, transactionId, categoryId, amountRial, note)

fun BillEntity.toModel() = Bill(
    id = id,
    type = type,
    issuer = issuer,
    subscriberName = subscriberName,
    subscriptionNo = subscriptionNo,
    billIdentity = billIdentity,
    paymentIdentity = paymentIdentity,
    amountRial = amountRial,
    periodAmountRial = periodAmountRial,
    previousDebtRial = previousDebtRial,
    dueDate = dueDate.toDate(),
    issuedAt = issuedAt.toInstant(),
    usageAmount = usageAmount,
    usageUnit = usageUnit,
    periodFrom = periodFrom.toDate(),
    periodTo = periodTo.toDate(),
    status = status,
    paidAt = paidAt.toInstant(),
    paidAmountRial = paidAmountRial,
    paidTransactionId = paidTransactionId,
    smsRawId = smsRawId,
    note = note,
    createdAt = Instant.ofEpochMilli(createdAt),
    updatedAt = Instant.ofEpochMilli(updatedAt),
)

fun Bill.toEntity(key: String) = BillEntity(
    id = id,
    billKey = key,
    type = type,
    issuer = issuer,
    subscriberName = subscriberName,
    subscriptionNo = subscriptionNo,
    billIdentity = billIdentity,
    paymentIdentity = paymentIdentity,
    amountRial = amountRial,
    periodAmountRial = periodAmountRial,
    previousDebtRial = previousDebtRial,
    dueDate = dueDate.toStringOrNull(),
    issuedAt = issuedAt.toMillis(),
    usageAmount = usageAmount,
    usageUnit = usageUnit,
    periodFrom = periodFrom.toStringOrNull(),
    periodTo = periodTo.toStringOrNull(),
    status = status,
    paidAt = paidAt.toMillis(),
    paidAmountRial = paidAmountRial,
    paidTransactionId = paidTransactionId,
    smsRawId = smsRawId,
    note = note,
    createdAt = createdAt.toEpochMilli(),
    updatedAt = updatedAt.toEpochMilli(),
)

fun RecurringRuleEntity.toModel() = RecurringRule(
    id, title, direction, amountRial, amountToleranceRial, expectedDay, windowDays,
    accountId, categoryId, counterpartyId, active, Instant.ofEpochMilli(createdAt),
)

fun RecurringRule.toEntity() = RecurringRuleEntity(
    id, title, direction, amountRial, amountToleranceRial, expectedDay, windowDays,
    accountId, categoryId, counterpartyId, active, createdAt.toEpochMilli(),
)

fun RecurringOccurrenceEntity.toModel() = RecurringOccurrence(
    id, ruleId, periodKey, expectedDate.toDate() ?: LocalDate.now(), status,
    settledAt.toInstant(), transactionId, daysLate, amountRial,
)

fun RecurringOccurrence.toEntity() = RecurringOccurrenceEntity(
    id, ruleId, periodKey, expectedDate.toString(), status, settledAt.toMillis(),
    transactionId, daysLate, amountRial,
)

fun ObligationEntity.toModel() = Obligation(
    id, title, kind, counterpartyId, personName, totalRial, paidRial, dueDate.toDate(),
    installmentCount, reminderDaysBefore, settled, note,
    Instant.ofEpochMilli(createdAt), Instant.ofEpochMilli(updatedAt),
)

fun Obligation.toEntity() = ObligationEntity(
    id, title, kind, counterpartyId, personName, totalRial, paidRial, dueDate.toStringOrNull(),
    installmentCount, reminderDaysBefore, settled, note,
    createdAt.toEpochMilli(), updatedAt.toEpochMilli(),
)

fun CreditEntity.toModel() = Credit(
    id, type, title, initialRial, remainingRial, expiresAt.toInstant(),
    expiresJalali?.let { JalaliDate.parse(it) }, source, status, smsRawId, note,
    Instant.ofEpochMilli(createdAt), Instant.ofEpochMilli(updatedAt),
)

fun Credit.toEntity() = CreditEntity(
    id, type, title, initialRial, remainingRial, expiresAt.toMillis(),
    expiresJalali?.format(persianDigits = false), source, status, smsRawId, note,
    createdAt.toEpochMilli(), updatedAt.toEpochMilli(),
)

fun ReminderEntity.toModel() = Reminder(
    id, type, title, body, Instant.ofEpochMilli(triggerAt), relatedId, payloadJson,
    done, snoozedUntil.toInstant(), Instant.ofEpochMilli(createdAt),
)

fun Reminder.toEntity() = ReminderEntity(
    id, type, title, body, triggerAt.toEpochMilli(), relatedId, payloadJson, done,
    snoozedUntil.toMillis(), createdAt.toEpochMilli(),
)

fun PackageEntity.toModel() = PackageEntitlement(
    id, operatorLabel, packageName, volumeLabel, bonusLabel, expiresAt.toInstant(),
    renewAskedAt.toInstant(), renewed, smsRawId, Instant.ofEpochMilli(createdAt),
)

fun PackageEntitlement.toEntity() = PackageEntity(
    id, operatorLabel, packageName, volumeLabel, bonusLabel, expiresAt.toMillis(),
    renewAskedAt.toMillis(), renewed, smsRawId, createdAt.toEpochMilli(),
)

fun SmsRawEntity.toModel() = SmsRaw(
    id, address, body, Instant.ofEpochMilli(receivedAt), subscriptionId, senderLabel,
    processed, ignored, Instant.ofEpochMilli(createdAt),
)

fun SmsRaw.toEntity(dedupKey: String) = SmsRawEntity(
    id, address, body, receivedAt.toEpochMilli(), subscriptionId, senderLabel, dedupKey,
    processed, ignored, bodyPurged = body.isBlank(), createdAt.toEpochMilli(),
)

fun ParseResultEntity.toModel() = ParseResultRecord(
    id, smsRawId, messageType, confidence, extractionJson, needsReview,
    reviewReasonsJson.trim('[', ']').split(',').map { it.trim().trim('"') }.filter { it.isNotEmpty() },
    reviewedAt.toInstant(), templateId, Instant.ofEpochMilli(createdAt),
)

fun ParseResultRecord.toEntity() = ParseResultEntity(
    id, smsRawId, messageType, confidence, extractionJson, needsReview,
    reviewReasons.joinToString(prefix = "[", postfix = "]") { "\"${it.replace("\"", "")}\"" },
    reviewedAt.toMillis(), templateId, createdAt.toEpochMilli(),
)

fun ReviewItemProjection.toModel() = ReviewItem(
    parseId = parse.id,
    smsRawId = parse.smsRawId,
    messageType = parse.messageType,
    confidence = parse.confidence,
    reviewReasons = parse.reviewReasonsJson.trim('[', ']').split(',')
        .map { it.trim().trim('"') }.filter { it.isNotEmpty() },
    extractionJson = parse.extractionJson,
    smsBody = smsBody,
    smsAddress = smsAddress,
    smsReceivedAt = smsReceivedAt?.let { Instant.ofEpochMilli(it) },
    createdAt = Instant.ofEpochMilli(parse.createdAt),
)

fun SourceEntity.toModel() = SmsSourceSetting(
    address, label, issuerLabel, enabled, messageCount, lastSeenAt.toInstant(),
    suggestedType, suggestionConfidence, userDecided,
)

fun SmsSourceSetting.toEntity() = SourceEntity(
    address, label, issuerLabel, enabled, messageCount, lastSeenAt.toMillis(),
    suggestedType, suggestionConfidence, userDecided,
)

fun TemplateRuleEntity.toModel() = TemplateRule(
    id, name, issuerLabel, messageType, priority, enabled, origin, bodyPattern,
    emptyMap(), sampleText, hitCount,
    Instant.ofEpochMilli(createdAt), Instant.ofEpochMilli(updatedAt),
)

fun TemplateRule.toEntity() = TemplateRuleEntity(
    id, name, issuerLabel, messageType, priority, enabled, origin, bodyPattern,
    "{}", sampleText, hitCount, createdAt.toEpochMilli(), updatedAt.toEpochMilli(),
)

fun LearnedRuleEntity.toModel() = LearnedRule(
    id, title, kind, matchValue, minAmountRial, maxAmountRial, categoryId,
    counterpartyId, reasonTemplate, hits, enabled, Instant.ofEpochMilli(createdAt),
)

fun LearnedRule.toEntity() = LearnedRuleEntity(
    id, title, kind, matchValue, minAmountRial, maxAmountRial, categoryId,
    counterpartyId, reasonTemplate, hits, enabled, createdAt.toEpochMilli(),
)

fun AuditLogEntity.toModel() = AuditLogEntry(
    id, Instant.ofEpochMilli(at), entity, entityId, action, detail,
)

fun AuditLogEntry.toEntity() = AuditLogEntity(id, at.toEpochMilli(), entity, entityId, action, detail)

fun EntryTemplateEntity.toModel() = EntryTemplate(
    id, title, amountRial, categoryId, direction, accountId, reason, useCount,
)

fun EntryTemplate.toEntity() = EntryTemplateEntity(
    id, title, amountRial, categoryId, direction, accountId, reason, useCount,
)
