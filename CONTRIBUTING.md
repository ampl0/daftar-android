# مشارکت در دفتر

ممنون که وقت می‌گذارید. این پروژه کوچک است و قواعدش روشن؛ اگر این چند خط را رعایت
کنید، مرور سریع انجام می‌شود.

## قبل از کد

۱. [docs/AI-AGENT-GUIDE.md](docs/AI-AGENT-GUIDE.md#۱-قواعد-سخت-اگر-نقض-شوند-پروژه-شکست-خورده)
   را بخوانید — ۱۰ قاعده غیرقابل‌مذاکره دارد.
۲. برای تغییر رفتار عمدی، اول یک Issue باز کنید تا درباره‌اش حرف بزنیم؛ تغییر
   معماری بدون [DECISIONS](docs/DECISIONS.md) پذیرفته نمی‌شود.

## راه‌اندازی

```bash
cp local.properties.example local.properties   # sdk.dir را ست کنید
./gradlew test :ui:assembleDebug
```

## قواعد کد

- **مبلغ = `Long` ریال.** هیچ `Double`.
- **هیچ حدسی**: پیامک نامطمئن → `needsReview`، نه مقدار تقریبی.
- منطق قابل تست را در ماژول‌های JVM (`core-model`, `parser`, `rules-engine`,
  `forecast`) بگذارید، نه در Composable.
- هر باگ در پارس پیامک باید یک **تست Fail-first** بگیرد؛ نمونه پیامک را بدون
  اطلاعات شخصی (شماره، نام) اضافه کنید.
- وابستگی جدید فقط با دلیل؛ پروژه عمداً وابستگی کم دارد.
- هیچ درخواست شبکه‌ای در مسیر عادی، هیچ SDK تحلیلی/تبلیغاتی.

## چک‌لیست Pull Request

- [ ] `./gradlew test` سبز است و تعداد تست‌ها کم نشده.
- [ ] `./gradlew :ui:assembleDebug` سبز است.
- [ ] متن‌های UI فارسی و RTL-safe هستند (بدون رشته انگلیسی هاردکد).
- [ ] DECISIONS/ASSUMPTIONS در صورت تغییر رفتار به‌روز شده.
- [ ] هیچ فایلی شامل secret، keystore، `local.properties` یا APK در commit نیست.

## پیام commit

کوتاه و مستقیم، به فارسی یا انگلیسی، با توضیح **چرا**:

```
parser: handle Bank Mellat fee on transfer

The fee appears after the balance in Mellat messages, so the amount regex
was capturing it as the transaction amount.
```

## گزارش باگ

از قالب Issue استفاده کنید و این‌ها را بگذارید: نسخه اپ، اندروید، نام بانک،
متن پیامک **با اعداد و شماره‌های تغییر‌داده‌شده**، و اینکه پیامک در صندوق بررسی
مانده یا تراکنش غلط ساخته.

مسائل امنیتی را در Issue عمومی نگذارید؛ [SECURITY.md](SECURITY.md) را ببینید.
