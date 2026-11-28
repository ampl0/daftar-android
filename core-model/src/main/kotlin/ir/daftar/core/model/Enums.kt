package ir.daftar.core.model

/** Direction of money movement. Transfers are neutral for income/expense reports. */
enum class TxDirection {
    INCOME,
    EXPENSE,
    TRANSFER,
    DEBT_IN,
    DEBT_OUT,
    FEE;

    val isSpending: Boolean get() = this == EXPENSE || this == FEE
    val isIncome: Boolean get() = this == INCOME
}

/** A transaction is only "explained" when this is CONFIRMED or AUTO_CONFIRMED. */
enum class ReasonStatus {
    NEEDS_REASON,
    CONFIRMED,
    AUTO_CONFIRMED;

    val isExplained: Boolean get() = this != NEEDS_REASON
}

enum class TxSource { SMS, MANUAL, IMPORT, RECURRING, CREDIT, BILL_MATCH }

enum class AccountKind {
    BANK,
    CASH,
    WALLET,
    CREDIT;

    val label: String
        get() = when (this) {
            BANK -> "بانکی"
            CASH -> "نقدی"
            WALLET -> "کیف پول"
            CREDIT -> "کالابرگ/اعتبار"
        }
}

enum class MessageType {
    BANK_TX,
    BILL_ISSUED,
    BILL_PAID,
    TELECOM_PAYMENT,
    PACKAGE_EXPIRY,
    CREDIT_GRANT,
    OTP,
    PROMO,
    UNKNOWN;

    val isActionable: Boolean
        get() = this == BANK_TX || this == BILL_ISSUED || this == BILL_PAID ||
            this == TELECOM_PAYMENT || this == PACKAGE_EXPIRY || this == CREDIT_GRANT

    val label: String
        get() = when (this) {
            BANK_TX -> "تراکنش بانکی"
            BILL_ISSUED -> "قبض جدید"
            BILL_PAID -> "پرداخت قبض"
            TELECOM_PAYMENT -> "پرداخت موبایل"
            PACKAGE_EXPIRY -> "بسته اینترنت"
            CREDIT_GRANT -> "اعتبار"
            OTP -> "رمز یک‌بارمصرف"
            PROMO -> "تبلیغ"
            UNKNOWN -> "نامشخص"
        }
}

enum class BillType {
    WATER,
    GAS,
    ELECTRICITY,
    TELECOM,
    MUNICIPALITY,
    OTHER;

    val label: String
        get() = when (this) {
            WATER -> "آب"
            GAS -> "گاز"
            ELECTRICITY -> "برق"
            TELECOM -> "تلفن/موبایل"
            MUNICIPALITY -> "عوارض شهرداری"
            OTHER -> "سایر"
        }
}

enum class BillStatus {
    UNPAID,
    PARTIALLY_PAID,
    PAID,
    OVERDUE;

    val label: String
        get() = when (this) {
            UNPAID -> "پرداخت‌نشده"
            PARTIALLY_PAID -> "پرداخت جزئی"
            PAID -> "پرداخت‌شده"
            OVERDUE -> "سررسید گذشته"
        }
}

enum class CreditType {
    KALABARG,
    SUBSIDY,
    BONUS_CHARGE,
    GIFT,
    OTHER;

    val label: String
        get() = when (this) {
            KALABARG -> "کالابرگ"
            SUBSIDY -> "یارانه"
            BONUS_CHARGE -> "شارژ هدیه"
            GIFT -> "هدیه"
            OTHER -> "اعتبار"
        }
}

enum class CreditStatus { ACTIVE, SPENT, EXPIRED, DISMISSED }

enum class ObligationKind {
    DEBT_OWED_BY_ME,
    DEBT_OWED_TO_ME,
    INSTALLMENT;

    val label: String
        get() = when (this) {
            DEBT_OWED_BY_ME -> "بدهی من"
            DEBT_OWED_TO_ME -> "طلب من"
            INSTALLMENT -> "قسط"
        }
}

enum class OccurrenceStatus {
    EXPECTED,
    RECEIVED,
    PAID,
    LATE,
    PAID_LATE,
    MISSED,
    SKIPPED;

    val label: String
        get() = when (this) {
            EXPECTED -> "منتظر"
            RECEIVED -> "دریافت شد"
            PAID -> "پرداخت شد"
            LATE -> "عقب افتاده"
            PAID_LATE -> "با تأخیر پرداخت شد"
            MISSED -> "انجام نشد"
            SKIPPED -> "این دوره ندارم"
        }

    val isOpen: Boolean get() = this == EXPECTED || this == LATE
}

enum class ReminderType {
    REASON_NEEDED,
    BILL_DUE_SOON,
    BILL_OVERDUE,
    RECURRING_MISSING,
    PACKAGE_EXPIRY,
    CREDIT_EXPIRY,
    BALANCE_CHAIN_GAP,
    DUPLICATE_SUSPECTED,
    DAILY_DIGEST,
    WEEKLY_DIGEST,
    BUDGET_WARNING,
    SAFE_TO_SPEND_LOW,
    MANUAL;

    val label: String
        get() = when (this) {
            REASON_NEEDED -> "علت تراکنش"
            BILL_DUE_SOON -> "نزدیک‌شدن مهلت قبض"
            BILL_OVERDUE -> "قبض سررسید‌گذشته"
            RECURRING_MISSING -> "درآمد/پرداخت عقب‌افتاده"
            PACKAGE_EXPIRY -> "انقضای بسته"
            CREDIT_EXPIRY -> "انقضای اعتبار"
            BALANCE_CHAIN_GAP -> "پیامک جاافتاده"
            DUPLICATE_SUSPECTED -> "تکراری مشکوک"
            DAILY_DIGEST -> "خلاصه روزانه"
            WEEKLY_DIGEST -> "خلاصه هفتگی"
            BUDGET_WARNING -> "هشدار بودجه"
            SAFE_TO_SPEND_LOW -> "کمبود بودجه"
            MANUAL -> "یادآور"
        }
}

enum class CategoryKind {
    EXPENSE,
    INCOME,
    TRANSFER;

    val label: String
        get() = when (this) {
            EXPENSE -> "هزینه"
            INCOME -> "درآمد"
            TRANSFER -> "انتقال"
        }
}

enum class CounterpartyKind {
    PERSON,
    STORE,
    ORGANIZATION,
    OTHER;

    val label: String
        get() = when (this) {
            PERSON -> "شخص"
            STORE -> "فروشگاه"
            ORGANIZATION -> "سازمان"
            OTHER -> "سایر"
        }
}

enum class TemplateOrigin { BUILT_IN, USER_LEARNED }

enum class AuditAction {
    CREATE,
    UPDATE,
    DELETE,
    MERGE,
    CONFIRM_REASON,
    MATCH,
    IMPORT,
    RESTORE,
}
