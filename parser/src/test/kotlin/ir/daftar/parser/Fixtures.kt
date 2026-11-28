package ir.daftar.parser

import java.time.Instant
import java.time.ZoneId

/**
 * The real-world SMS samples from the specification (section 17).
 * Numbers, bill IDs and account digits are fictional.
 */
object Fixtures {

    val tehran: ZoneId = ZoneId.of("Asia/Tehran")

    /** 2026-11-28 12:30 Tehran == 1405/09/07 */
    val receivedAt: Instant = Instant.parse("2026-11-28T09:00:00Z")

    const val BANK_INTERNET_PURCHASE =
        "[بانک] بانك ملي ايران / خريداينترنتي:1,720,000- / حساب:93000 / مانده:116,145 / 0903-13:03"

    const val BANK_WITHDRAWAL =
        "[بانک] بانك ملي ايران / برداشت:416,400- / حساب:93000 / مانده:1,836,145 / 0902-07:00"

    const val WATER_BILL =
        "قبض آب بهای مشترک ... تا تاریخ: 1405-06-10 / شناسه قبض 9446434343 / شناسه پرداخت 13134646 / مبلغ 2023154 ریال"

    const val GAS_BILL =
        "قبض گاز بهای مشترک ... دوره 1405/06/14 تا 1405/07/17 / مصرف 40 / مبلغ 201000 / مهلت 1405/07/29 / شناسه قبض 464949264343"

    const val ELECTRICITY_BILL =
        "قبض برق مشترک ... مصرف 432kwh / مبلغ دوره 2626154 / مبلغ قابل پرداخت 2626000 / مهلت 1405/08/10 / شناسه قبض 346788765220"

    const val BANK_AMBIGUOUS_PACKAGE =
        "[بانک] بانك ملي / خرید / فروش مستقیم بسته - از طر... / مبلغ 1,538,460 / رمز ****"

    const val RAYTEL_PACKAGE =
        "[رایتل] مهلت استفاده از آدرنالین 25 گیگابایت ... تا 1405/08/25 23:49:38"

    const val HAMRAH_AVAL_PAYMENT =
        "[همراه اول] پرداخت شما به مبلغ 1287000 ریال دریافت شد"

    const val ELECTRICITY_BILL_PAID =
        "[برق تهران] پرداخت قبض به شناسه 346788765223 و مبلغ 904,000 ریال با موفقیت انجام شد"

    const val BANK_TRANSFER_FEE =
        "[بانک] انتقال+كارمزد: 5,025,000- / حساب:69003 / مانده:1,987,711 / 0907 - 14:00"

    const val BANK_POS =
        "[بانک] پايانه فروش: 390,000- / حساب:55003 / مانده:1,012,711 / 0906 - 17:06"

    const val PROMO =
        "دیجی‌کالا بهاره: فروش ویژه تا ۵۰٪ تخفیف، کد MDK300، فقط امروز"

    const val OTP = "رمز یک‌بار مصرف: 884422، هرگز آن را با کسی به اشتراک نگذارید"

    fun input(body: String, address: String = "+9821000000000", received: Instant = receivedAt): SmsInput =
        SmsInput(id = "sms-1", address = address, body = body, receivedAt = received)
}
