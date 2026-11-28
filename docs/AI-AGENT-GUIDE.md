# راهنمای عامل هوش مصنوعی برای بازتولید این پروژه

این فایل برای یک عامل کدنویس (یا انسانِ عجله‌دار) نوشته شده که می‌خواهد همین اپ را
از صفر بسازد یا نسخه مشابهی بسازد. هدف: **ترتیب کار، دام‌ها و تعریف «تمام‌شده»** —
نه تکرار کد.

---

## ۰. قبل از شروع بخوانید

| فایل | چرا |
| --- | --- |
| [IDEA.md](IDEA.md) | سه ستون غیرقابل‌مذاکره: آفلاین، بدون حدس، فارسی/شمسی |
| [ARCHITECTURE.md](ARCHITECTURE.md) | گراف وابستگی ماژول‌ها (نقضش = بدهی فنی فوری) |
| [DECISIONS.md](DECISIONS.md) | ۱۴ تصمیم با دلیل؛ قبل از تغییرشان بخوانید |
| [ASSUMPTIONS.md](ASSUMPTIONS.md) | جاهایی که سند مبهم بود و انتخاب شده |

## ۱. قواعد سخت (اگر نقض شوند، پروژه شکست خورده)

1. **مبلغ = `Long` ریال.** هیچ `Double`/`Float` برای پول. تومان فقط در نمایش.
2. **هیچ حدسی در مبلغ و تاریخ.** پیامک نامطمئن → `needsReview = true`، نه مقدار تقریبی.
3. **fallback فقط وقتی نتیجه `UNKNOWN` است.** پارسر عمومی نباید پیامک شناخته‌شده را بازنویسی کند.
4. **قالب‌ها مبلغ نمی‌سازند.** قالب فقط شناساگر ناشر/نوع است؛ استخراج در پارسر نوع‌دار.
5. **OTP ذخیره/نمایش نمی‌شود.** نه در دیتابیس، نه در لاگ، نه در اعلان.
6. **هیچ درخواست شبکه‌ای در مسیر عادی.** اگر کدی `OkHttp`/`HttpURLConnection` اضافه
   می‌کند، باید پشت سوئیچ دستی کاربر و ماسک متن باشد.
7. **انتقال بین حساب‌های خود کاربر درآمد/هزینه نیست.**
8. **هر تغییر مالی → `AuditLog`.**
9. **هیچ مهاجرت مخربی.** `fallbackToDestructiveMigration` ممنوع.
10. **RTL و تاریخ شمسی پیش‌فرض.** هیچ رشته‌ای به‌صورت هاردکد انگلیسی در UI نماند.

## ۲. محیط

```bash
# JDK 17 و Android SDK 35 لازم است
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/Android/Sdk
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > local.properties
./gradlew --version   # باید 8.9 باشد
```

نسخه‌های قفل‌شده (تغییرشان = ریسک شکستن KSP/Room/Compose):
Gradle 8.9 · AGP 8.7.3 · Kotlin 2.0.21 · KSP 2.0.21-1.0.27 · Room 2.6.1 ·
Compose BOM 2024.10.01 · SQLCipher 4.6.1 · minSdk 26 · compile/target 35.

## ۳. ترتیب ساخت (همین ترتیب را رعایت کنید)

### گام ۱ — اسکلت
`settings.gradle.kts` با ۹ ماژول، `gradle/libs.versions.toml`، `gradle.properties`
(heap محدود: `-Xmx1600m`, `parallel=false`) و wrapper 8.9. **اول بیلد خالی را سبز کنید.**

### گام ۲ — `core-model` (Kotlin/JVM)
`Money` (parse/format، ارقام فارسی، ریال↔تومان)، `Digits`، `JalaliDate` (الگوریتم
۲۸۲۰ ساله + پل `java.time`)، `Zones.IRAN`، `Entities`، `Enums`، `Plans`، `Extraction`.
**تست‌های مرزی را همین‌جا بنویسید** (۱۴۰۴ کبیسه، اسفند ۱۴۰۳ = ۲۹ روز،
۱۴۰۵/۰۱/۰۱ = ۲۰۲۶-۰۳-۲۱).

### گام ۳ — `parser` (Kotlin/JVM)
ترتیب داخلی: `TextNormalizer` → `OtpDetector` → `SmsClassifier` → `TemplateRegistry`
→ `LearnedTemplate` → `BankSmsParser` / `BillSmsParser` / `PaymentSmsParser` →
`RuleBasedExtractor` (fallback) → `SmsPipeline` → `Dedup` → `LlmExtractionValidator`.
هر نمونه پیامک را به یک تست تبدیل کنید؛ این ماژول بیشترین تست را دارد (۴۰).

### گام ۴ — `rules-engine` و `forecast` (Kotlin/JVM)
دسته‌بندی کلیدواژه‌ای، انتقال داخلی، تطبیق قبض، تکرارشونده، پیشنهاد علت؛ بعد
پیش‌بینی موجودی و گزارش ماه. هر دو بدون اندروید تست می‌شوند.

### گام ۵ — `data` (Android library)
Room + SQLCipher + KSP. `DbPassphrase` با Keystore، `DaftarDatabase` با
`SupportOpenHelperFactory`، ۱۹ موجودیت، `Mappers`، DAOها، مخازن، `SeedData`،
`AuditLog`، `BackupRepository`، `SettingsRepository` (DataStore).

### گام ۶ — `notifications` و `sms-ingest`
کانال اعلان + اعلان «علت تراکنش» با اکشن، `NotificationActionReceiver` در manifest،
`SmsReceiver`، `SmsHistoryReader`، `SmsIngestionCoordinator`، Workerها، `IngestModule`.
مجوزها: `READ_SMS`، `RECEIVE_SMS`، `POST_NOTIFICATIONS`، `USE_BIOMETRIC`.

### گام ۷ — `ai` (اختیاری ولی موجود)
`LayeredExtractor` (محلی → قاعده → ابری)، `CloudMasker` قبل از هر ارسال،
`LlmPrompt`/`LlmRuntime`، و `LlmExtractionValidator` در `parser` برای رد کردن
خروجی نامعتبر مدل.

### گام ۸ — `ui` (application)
تم + فونت Vazirmatn، `AppViewModel` (StateFlow)، `AppRoot` (ناوبری + قفل)،
Screens (خانه/تراکنش‌ها/گزارش)، PlansScreen، MoreScreen، Sheets، Onboarding،
`PinStore`، `MainActivity`، manifest با deep link `daftar://` و آیکون.

### گام ۹ — سبز کردن و مستندسازی
`./gradlew test` → ۷۹ تست؛ `./gradlew :ui:assembleDebug` → APK. بعد README و
DECISIONS/ASSUMPTIONS را با **اعداد واقعی** بنویسید (نه وعده).

## ۴. دام‌های واقعی این استک (وقت شما را نجات می‌دهند)

| دام | نشانه | راه حل |
| --- | --- | --- |
| ترتیب پارامتر `modifier` در Composable | لاندا به آخرین پارامتر می‌چسبد و type mismatch | `modifier` را **قبل از** پارامتر لاندایی (`onClick`) بگذارید |
| `items(...)` در LazyColumn | `Unresolved reference: items` | `import androidx.compose.foundation.lazy.items` — نمی‌شود fully-qualified صدا زد |
| `viewModels()` | وابستگی `fragment-ktx` نیست | `ViewModelProvider(this)[AppViewModel::class.java]` |
| `data` بدون `api(room.runtime)` | `UNRESOLVED` در ماژول‌های بالادست | `api(libs.androidx.room.runtime)` + `api(libs.androidx.sqlite)` |
| نرمال‌سازی «آ» | `آ` به `ا` تبدیل می‌شود و نام بانک خراب می‌شود | «آ» را دست نزنید؛ فقط ارقام/فاصله/ی/ک عربی |
| اسلش تاریخ `۱۴۰۵/۰۹/۰۷` | با جداکننده مبلغ قاطی می‌شود | کاراکتر محافظ `\uE000` در `TextNormalizer` |
| URL داخل پیامک | با نرمال‌سازی خراب می‌شود | محافظ `\uE002` |
| تاریخ بدون سال در آینده | تراکنش به سال بعد می‌پرد | `SmsDateInference`: اگر نتیجه آینده بود، یک سال عقب |
| بیلد UI > ۵ دقیقه | تایم‌اوت ابزار | `nohup ./gradlew ... > /tmp/build.log 2>&1 &` و بعد grep روی لاگ |
| تست تکراری/حذف‌شده | شمارش اشتباه | فقط XMLهای `*/build/test-results/test/*.xml` را بشمارید |

## ۵. تعریف «تمام‌شده»

- [ ] `./gradlew test` سبز، با شمارش دقیق تست‌ها (الان ۷۹: core-model ۱۵، parser ۴۰، rules-engine ۱۴، forecast ۱۰).
- [ ] `./gradlew :ui:assembleDebug` سبز و `ui/build/outputs/apk/debug/ui-debug.apk` موجود.
- [ ] نمونه‌های پیامک سند نیازمندی همه در تست‌ها پوشش داده شده‌اند.
- [ ] `grep -rn "http" --include=*.kt` هیچ کلاینت شبکه‌ای در مسیر عادی نشان نمی‌دهد.
- [ ] هیچ رشته انگلیسی/کاراکتر غیرفارسی در UI نمانده (به‌جز نام‌های فنی).
- [ ] README/DECISIONS/ASSUMPTIONS با اعداد واقعی هم‌خوان‌اند.

## ۶. کاری که نکنید

- Hilt/Koin اضافه نکنید (دلیل: [DECISIONS ۱](DECISIONS.md)).
- کتابخانه تقویم اضافه نکنید؛ `JalaliDate` تست دارد.
- `fallbackToDestructiveMigration` نگذارید.
- تست‌ها را برای «سبز شدن» ضعیف نکنید؛ خطا را رفع کنید.
- APK یا `local.properties` یا keystore را commit نکنید.
- کلید API یا رمز را در کد/مخزن نگذارید.

## ۷. اگر ادامه می‌دهید

پیشنهادهای طبیعی بعدی (هرکدام یک PR جدا): تست instrumentation برای
`SmsReceiver`، پشتیبانی چند حساب با تطبیق خودکار شماره کارت، ویرایشگر قالب در UI
با پیش‌نمایش، و صادرات PDF گزارش ماه. پیش از هرکدام، این سند و DECISIONS را
به‌روز کنید.
