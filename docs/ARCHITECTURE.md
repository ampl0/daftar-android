# معماری

## نگاه کلی

```
┌──────────────────────────────────────────────────────────────────────────┐
│                                  ui                                       │
│  Compose + Material 3 + RTL  ·  AppViewModel (StateFlow)  ·  Screens      │
└───────────────┬───────────────────────────┬───────────────────────────────┘
                │                           │
        ┌───────▼────────┐          ┌───────▼───────┐        ┌───────────────┐
        │  sms-ingest    │          │      ai       │        │ notifications │
        │ Receiver/Worker│          │ local + cloud │        │ اعلان + اکشن  │
        │  IngestModule  │          │   (masking)   │        │  AlarmManager │
        └───────┬────────┘          └───────┬───────┘        └───────┬───────┘
                │                           │                        │
                └───────────────┬───────────┴────────────────────────┘
                                │
                        ┌───────▼────────┐
                        │      data      │
                        │ Room+SQLCipher │  repos · audit log · backup
                        └───────┬────────┘
        ┌───────────────┬───────┴────────────────┐
        │               │                        │
┌───────▼──────┐ ┌──────▼───────┐        ┌───────▼──────┐  ┌──────────────┐
│  core-model  │ │    parser    │───────▶│ rules-engine │─▶│   forecast   │
│ پول/تاریخ/مدل │ │  استخراج پیامک│        │ دسته و تکرار │  │ پیش‌بینی موجودی│
└──────────────┘ └──────────────┘        └──────────────┘  └──────────────┘
        ▲                 ▲
        └─── چهار ماژول Kotlin/JVM خالص، بدون وابستگی اندروید ───┘
```

## ماژول‌ها

| ماژول | نوع | وابستگی‌ها | مسئولیت |
| --- | --- | --- | --- |
| `core-model` | Kotlin/JVM | — | موجودیت‌ها، enumها، `Money` (Long ریال)، `JalaliDate`، `Zones`، نرمال‌سازی ارقام |
| `parser` | Kotlin/JVM | core-model | نرمال‌سازی متن، تشخیص OTP/تبلیغ، قالب‌های ناشر، قالب یادگرفته، پارسرهای نوع‌دار، dedup، استنتاج تاریخ |
| `rules-engine` | Kotlin/JVM | core-model, parser | دسته‌بندی کلیدواژه‌ای، تشخیص انتقال داخلی، تطبیق قبض، موتور پرداخت‌های تکرارشونده، پیشنهاد علت |
| `forecast` | Kotlin/JVM | core-model, rules-engine | پیش‌بینی موجودی پایان ماه، تحلیل ماه، گزارش دسته‌ها |
| `data` | Android library | core-model, parser, rules-engine, forecast | Room + SQLCipher، DAOها، مخازن، Seed، AuditLog، پشتیبان‌گیری، DataStore تنظیمات |
| `notifications` | Android library | core-model, data, rules-engine | کانال‌ها، اعلان «علت تراکنش»، `NotificationActionReceiver`، `AlarmManager` برای یادآورها |
| `sms-ingest` | Android library | data (+parser/rules/forecast/notifications) | `SmsReceiver`، خواندن تاریخچه، coordinator، WorkManager، `IngestModule` |
| `ai` | Android library | core-model, parser (+data) | استخراج لایه‌ای: محلی → قاعده → ابری اختیاری با ماسک کردن متن |
| `ui` | Android **application** | همه | Compose، ناوبری، ViewModel، تم، آنبوردینگ، قفل PIN/بیومتریک |

**قاعده وابستگی:** فلش‌ها یک‌طرفه‌اند و هیچ ماژول پایینی به ماژول بالایی وابسته نیست.
`data` چیزی از `ui` یا `sms-ingest` نمی‌شناسد؛ `core-model` به هیچ‌چیز وابسته نیست.
اگر روزی لازم شد `parser` چیزی از اندروید بداند، جای درستش `data` یا `sms-ingest` است.

## جریان یک پیامک (مسیر طلایی)

```
۱. SmsReceiver  ── روی پیامک زنده، بدون باز کردن اپ
۲. SmsIngestionCoordinator
۳. SmsPipeline.process()
     ├─ TextNormalizer: یک‌خطی‌کردن، ارقام فارسی→لاتین، محافظت از URL و اسلش تاریخ
     ├─ OtpDetector: اگر OTP است → placeholder، هیچ رکوردی ذخیره نمی‌شود
     ├─ SmsClassifier: تبلیغ / بانکی / قبض / پرداخت / بسته / ناشناخته
     ├─ TemplateRegistry.recognize(): شناساگر ناشر + boost اطمینان
     ├─ LearnedTemplateExtractor: قالب ساخته‌شده توسط خود کاربر
     ├─ پارسر نوع‌دار (Bank/Bill/Payment) — تنها جایی که مبلغ ساخته می‌شود
     ├─ RuleBasedExtractor fallback: فقط برای UNKNOWN
     └─ Dedup: dedupKey = sha256(provider, address, receivedAt, text)
۴. LedgerRepository: تراکنش/قبض/بسته + AuditLog (در یک تراکنش دیتابیس)
۵. DaftarNotifier: اعلان «علت این تراکنش چه بود؟» با دکمه ثبت
۶. NotificationActionReceiver: ثبت علت بدون باز کردن Activity
```

هر جا اطمینان کافی نبود، `needsReview = true` و پیامک در **صندوق بررسی** می‌ماند.

## لایه‌بندی درون ماژول‌ها

- **مدل**: `core-model` تنها منبع موجودیت‌هاست؛ `data` موجودیت‌های Room را دارد و
  با `Mappers.kt` به مدل دامنه تبدیل می‌کند. UI هرگز `*Entity` نمی‌بیند.
- **مخزن**: تنها راه دسترسی به داده. `LedgerRepository` تراکنش‌ها و موجودی،
  `PlanRepository` قبض/قسط/اعتبار/تکرارشونده، `SmsRepository` پیامک خام و نتایج
  پارس، `SettingsRepository` تنظیمات DataStore، `BackupRepository` خروجی/ورودی JSON.
- **ViewModel**: `AppViewModel` یک `UiState` با `StateFlow` می‌سازد و همه اکشن‌های
  UI را به مخازن ترجمه می‌کند. هیچ کوئری‌ای در Composable نیست.
- **DI**: `object IngestModule` (service locator دستی). دلیلش در
  [DECISIONS.md](DECISIONS.md#۱-بدون-hilt-تزریق-دستی-با-ingestmodule).

## مدل داده

۱۹ جدول در `DaftarDatabase`:

| گروه | جدول‌ها |
| --- | --- |
| حساب و دسته | `accounts`, `categories`, `counterparties` |
| دفتر | `transactions`, `transaction_splits` |
| پیامک | `sms_raw`, `parse_results`, `sms_sources`, `template_rules`, `learned_rules` |
| برنامه‌ها | `bills`, `recurring_rules`, `recurring_occurrences`, `obligations`, `credits`, `packages`, `reminders` |
| شفافیت | `audit_log`, `entry_templates` |

نکات کلیدی:

- همه مبلغ‌ها `Long` **ریال**. `feeRial` جدا از `amountRial` است.
- `transactions.deletedAt` حذف نرم است؛ موجودی از تراکنش‌های زنده محاسبه می‌شود.
- `sms_raw.dedupKey` ایندکس **یونیک** دارد → دریافت دوباره یک پیامک هرگز رکورد
  دوم نمی‌سازد (و خطای درج مدیریت می‌شود، نه اینکه کرش کند).
- `transactions.reviewFlagsJson` و `parse_results.reviewReasonsJson` دلایل نیاز به
  بررسی را نگه می‌دارند تا صندوق بررسی بتواند توضیح بدهد «چرا اینجا آمده».
- `audit_log` برای هر تغییر مالی نوشته می‌شود (`AuditAction`).
- **تبدیل‌گرها**: `Converters.kt` تاریخ‌های شمسی و enumها را به نوع‌های قابل ذخیره تبدیل
  می‌کند.

## امنیت

| موضوع | پیاده‌سازی |
| --- | --- |
| رمزنگاری دیتابیس | SQLCipher 4.6.1 با `SupportOpenHelperFactory` |
| کلید | passphrase تصادفی ۳۲ بایتی، رمزشده با AES/GCM در Android Keystore (`DbPassphrase`) |
| مهاجرت | فقط صریح؛ `fallbackToDestructiveMigration` استفاده نشده |
| قفل اپ | PIN هش‌شده در DataStore + `BiometricPrompt` اختیاری (`PinStore`) |
| OTP | در `SmsPipeline` تشخیص و دور ریخته می‌شود؛ متن جایگزین ذخیره می‌شود |
| لینک پیامک | هرگز خودکار باز نمی‌شود؛ فقط به‌عنوان پرچم بررسی ثبت می‌شود |
| شبکه | هیچ مجوز/کلاینتی در مسیر عادی؛ `ai` فقط با فعال‌سازی دستی و ماسک کردن متن |

## نقاط توسعه

| می‌خواهید… | جایش |
| --- | --- |
| بانک جدید را پشتیبانی کنید | `parser/TemplateRegistry.kt` یا از داخل اپ «قالب یادگرفته» بسازید |
| قاعده دسته‌بندی اضافه کنید | `rules-engine/ReasonSuggester.kt` + جدول `learned_rules` |
| صفحه جدید اضافه کنید | `ui/AppRoot.kt` (مسیر) + `Screens.kt` + اکشن در `AppViewModel` |
| ستون جدید در دیتابیس | `data/db/Entities.kt` + `Mappers.kt` + `DaftarDatabase` با migration صریح و بالا بردن `version` |
| اعلان جدید | `notifications/DaftarNotifier.kt` + کانال در `ensureChannels()` |
| کار دوره‌ای جدید | `sms-ingest/Workers.kt` + زمان‌بندی در `IngestModule`/`DaftarApp` |
