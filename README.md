<div dir="rtl">

# دفتر — مدیریت هزینه با خواندن خودکار پیامک بانکی

</div>

<p align="center">
  <a href="https://github.com/ampl0/daftar-android/actions/workflows/android.yml"><img alt="CI" src="https://github.com/ampl0/daftar-android/actions/workflows/android.yml/badge.svg"></a>
  <img alt="tests" src="https://img.shields.io/badge/tests-79%20passing-brightgreen">
  <img alt="minSdk" src="https://img.shields.io/badge/minSdk-26-blue">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.0.21-7f52ff?logo=kotlin&logoColor=white">
  <img alt="Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285f4?logo=jetpackcompose&logoColor=white">
  <img alt="offline" src="https://img.shields.io/badge/offline-100%25-success">
  <img alt="license" src="https://img.shields.io/badge/license-MIT-lightgrey">
</p>

<p align="center">
  <b>هزینه‌ها را تایپ نکنید. دفتر خودش از پیامک بانک می‌خواند.</b><br>
  یک اپ اندروید کاملاً آفلاین، فارسی و راست‌به‌چپ، با تقویم شمسی — که تراکنش را از
  پیامک بانکی می‌سازد و فقط یک چیز از شما می‌پرسد: «این پول برای چه بود؟»
</p>

<p align="center">
  <a href="https://github.com/ampl0/daftar-android/releases/latest"><b>⬇️ دانلود آخرین APK</b></a>
  &nbsp;·&nbsp;
  <a href="#ساخت-و-نصب">ساخت از سورس</a>
  &nbsp;·&nbsp;
  <a href="docs/IDEA.md">ایده و مسیر ساخت</a>
  &nbsp;·&nbsp;
  <a href="docs/AI-AGENT-GUIDE.md">راهنمای بازتولید</a>
</p>

---

## چرا دفتر؟

هر تراکنش ایرانی با یک پیامک شروع می‌شود که مبلغ، مانده، تاریخ و نوع عملیات را دقیق
می‌گوید. اپ‌های موجود یا باید همه‌چیز را دستی تایپ کنید، یا پیامک بانکی شما را به
سرور می‌فرستند. دفتر این کار را روی همان گوشی انجام می‌دهد:

- **صفر تایپ.** پیامک بانکی معمولاً زیر ۵ ثانیه به یک تراکنش و یک اعلان تبدیل می‌شود.
- **صفر شبکه.** هیچ درخواست اینترنتی در مسیر عادی وجود ندارد. نه تحلیل، نه تبلیغ، نه حساب کاربری.
- **صفر حدس.** مبلغ و تاریخ هیچ‌وقت تخمین زده نمی‌شوند؛ پیامک نامطمئن به «صندوق بررسی» می‌رود.
- **ثبت علت از خود اعلان.** بدون باز کردن اپ، از روی اعلان می‌گویید پول برای چه بود.

> **توزیع:** این اپ برای **نصب مستقیم APK و استفاده شخصی** ساخته شده است. انتشار در
> Google Play به‌خاطر مجوز `READ_SMS` نیازمند سیاست SMS/Call Log گوگل و فرم
> declaration است؛ دفتر برای آن مسیر طراحی نشده است.

## قابلیت‌ها

| | |
| --- | --- |
| 📩 **خواندن خودکار پیامک** | دریافت زنده + ایمپورت تاریخچه؛ شناسایی بانک، قبض، پرداخت، بسته و اعتبار |
| 🧠 **قالب یادگرفته** | از یک پیامک نمونه، الگوی regex ساخته می‌شود؛ بانک جدید را خودتان اضافه می‌کنید، بدون LLM و بدون ارسال داده |
| 🔔 **اعلان «علت تراکنش»** | با دکمه ثبت، مستقیم از اعلان؛ دیپ‌لینک `daftar://` برای باز کردن جزئیات |
| 📊 **گزارش و نمودار** | نمودار ماهانه، سهم دسته‌ها، روند، صادرات CSV — نمودارها بدون کتابخانه شخص ثالث |
| 📅 **تقویم شمسی** | الگوریتم ۲۸۲۰ ساله، ارقام فارسی، RTL کامل، فونت وزیرمتن، تم روشن/تاریک |
| 💰 **ریال دقیق** | همه مبلغ‌ها `Long` ریال؛ تومان فقط واحد نمایش با سوئیچ |
| 🧾 **برنامه‌ها** | قبوض، پرداخت‌های تکرارشونده، اعتبار/بسته، بدهی و قسط، یادآور با AlarmManager |
| 🔍 **صندوق بررسی** | هر پیامک مطمئن‌نشده اینجا می‌ماند، با دلیل دقیقِ «چرا» |
| 🔒 **امنیت** | SQLCipher + کلید در Android Keystore، قفل PIN/بیومتریک، و OTP هرگز ذخیره نمی‌شود |
| 🧮 **حساب هوشمند** | انتقال بین حساب‌های خودتان درآمد/هزینه نیست؛ هر تغییر در AuditLog ثبت می‌شود |

## دانلود و نصب

۱. آخرین APK را از [صفحه Releases](https://github.com/ampl0/daftar-android/releases/latest) دانلود کنید
   (`daftar-1.0.1-debug.apk`).
۲. در گوشی، «نصب از منابع نامشخص» را برای فایل‌منیجر یا مرورگر فعال کنید.
۳. نصب و اجرا. آنبوردینگ چهار قدمی مجوز `READ_SMS` می‌گیرد؛ بدون آن اپ کار می‌کند
   ولی پیامکی خوانده نمی‌شود.

نیاز: اندروید ۸.۰ (API 26) یا بالاتر · حجم ~۳۴ مگابایت · بدون دسترسی اینترنت در مسیر عادی.

## ساخت و نصب

```bash
# پیش‌نیاز: JDK 17 + Android SDK 35 + build-tools 35.0.0
cp local.properties.example local.properties   # و sdk.dir را ست کنید

./gradlew test :ui:assembleDebug
# خروجی: ui/build/outputs/apk/debug/ui-debug.apk
adb install -r ui/build/outputs/apk/debug/ui-debug.apk
```

نسخه‌های قفل‌شده: Gradle 8.9 · AGP 8.7.3 · Kotlin 2.0.21 · KSP 2.0.21-1.0.27 ·
Room 2.6.1 · Compose BOM 2024.10.01 · SQLCipher 4.6.1.
جزئیات بیشتر (release، امضا، CI، عیب‌یابی): [docs/BUILD-AND-RELEASE.md](docs/BUILD-AND-RELEASE.md).

## معماری

```
core-model   مدل دامنه، پول (Long ریال)، تاریخ شمسی       pure Kotlin JVM
parser       استخراج از پیامک + قالب یادگرفته               pure Kotlin JVM
rules-engine دسته‌بندی، انتقال داخلی، تکرارشونده             pure Kotlin JVM
forecast     پیش‌بینی موجودی و گزارش ماه                   pure Kotlin JVM
data         Room + SQLCipher، مخازن، پشتیبان‌گیری           Android library
notifications اعلان «علت تراکنش» و یادآورها                  Android library
sms-ingest   Receiver، تاریخچه، WorkManager، IngestModule  Android library
ai           استخراج لایه‌ای؛ ابری فقط دستی و ماسک‌شده        Android library
ui           اپ Compose (Material 3، RTL، Vazirmatn)       Android application
```

چهار ماژول اول **JVM خالص** هستند تا منطق حساس بدون امولاتور و در چند ثانیه تست شود.
جریان داده:

```
SmsReceiver → SmsIngestionCoordinator → SmsPipeline → LedgerRepository → اعلان «علت تراکنش»
              (نرمال‌سازی، OTP، تبلیغ، قالب ناشر، قالب یادگرفته، fallback، dedup)
```

توضیح کامل: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) ·
پارس پیامک: [docs/SMS-PARSING.md](docs/SMS-PARSING.md).

## تست

```bash
./gradlew test    # ۷۹ تست JVM، بدون نیاز به دستگاه یا امولاتور
```

| ماژول | تست | چه چیزی را قفل می‌کند |
| --- | --- | --- |
| `core-model` | ۱۵ | تاریخ شمسی (کبیسه ۱۴۰۴، اسفند ۱۴۰۳)، فرمت و پارس پول |
| `parser` | ۴۰ | نمونه‌های پیامک سند، مرزها، OTP/تبلیغ، قالب یادگرفته، اعتبارسنجی LLM |
| `rules-engine` | ۱۴ | دسته‌بندی، انتقال داخلی، قبض، تکرارشونده |
| `forecast` | ۱۰ | پیش‌بینی موجودی و گزارش ماه |

> اجرای اپ روی دستگاه واقعی در محیط ساخت بررسی نشده است (دستگاه/امولاتور موجود نبود).
> این محدودیت در [docs/ASSUMPTIONS.md](docs/ASSUMPTIONS.md#فنی) ثبت شده است.

## حریم خصوصی

- **۱۰۰٪ آفلاین.** هیچ SDK تحلیلی، تبلیغ یا سروری وجود ندارد. لایه ابری فقط با
  فعال‌سازی دستی و با ماسک کردن متن کار می‌کند.
- **OTP هرگز ذخیره یا نمایش داده نمی‌شود**؛ کدها حتی در پیامک‌های عادی ماسک می‌شوند.
- **لینک داخل پیامک هرگز خودکار باز نمی‌شود** (فقط پرچم هشدار).
- **پیامک تبلیغی** پیش‌فرض نادیده گرفته می‌شود.
- دیتابیس با **SQLCipher** رمزنگاری شده؛ کلید تصادفی در **Android Keystore** بسته‌بندی می‌شود.
- هر تغییر مالی در **AuditLog** ثبت می‌شود.

## مستندات

| فایل | محتوا |
| --- | --- |
| [docs/IDEA.md](docs/IDEA.md) | ایده، مسئله، سه ستون طراحی و مسیر هفت‌گامی رسیدن به این کد |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | گراف ماژول‌ها، جریان پیامک، مدل داده، امنیت، نقاط توسعه |
| [docs/SMS-PARSING.md](docs/SMS-PARSING.md) | لوله پارس، نمونه واقعی، افزودن بانک جدید، قواعد سخت |
| [docs/BUILD-AND-RELEASE.md](docs/BUILD-AND-RELEASE.md) | محیط، بیلد، release، امضا، CI، عیب‌یابی |
| [docs/AI-AGENT-GUIDE.md](docs/AI-AGENT-GUIDE.md) | راهنمای عامل هوش مصنوعی برای بازتولید پروژه از صفر |
| [docs/DECISIONS.md](docs/DECISIONS.md) | ۱۴ تصمیم معماری با دلیل |
| [docs/ASSUMPTIONS.md](docs/ASSUMPTIONS.md) | فرض‌ها و جاهایی که سند مبهم بود |
| [CHANGELOG.md](CHANGELOG.md) | تاریخچه نسخه‌ها |
| [CONTRIBUTING.md](CONTRIBUTING.md) | چطور مشارکت کنید |
| [SECURITY.md](SECURITY.md) | گزارش آسیب‌پذیری و مدل تهدید |

## ساختار مخزن

```
.
├── core-model/   parser/   rules-engine/   forecast/    ← Kotlin/JVM خالص
├── data/         sms-ingest/  ai/  notifications/       ← Android library
├── ui/                                                  ← اپ (APK از اینجا)
├── docs/                                                ← مستندات کامل
└── .github/workflows/android.yml                        ← CI: test + APK
```

## مشارکت

Issue و Pull Request خوش‌آمدند. پیش از تغییر منطق پارس،
[docs/SMS-PARSING.md](docs/SMS-PARSING.md#چیزهایی-که-هرگز-انجام-نمیشود) و
[docs/AI-AGENT-GUIDE.md](docs/AI-AGENT-GUIDE.md#۱-قواعد-سخت-اگر-نقض-شوند-پروژه-شکست-خورده)
را بخوانید — چند قاعده در این پروژه غیرقابل‌مذاکره‌اند.

## مجوز

[MIT](LICENSE) — استفاده، تغییر و توزیع آزاد است.

---

<div dir="rtl">

**کلیدواژه‌ها:** مدیریت هزینه، اپ فارسی اندروید، پیامک بانکی، حسابداری شخصی، تقویم
شمسی، جلالی، ریال، تومان، آفلاین، حریم خصوصی، Kotlin، Jetpack Compose، Material 3،
Room، SQLCipher، RTL، Vazirmatn، اعلان، صندوق بررسی، پیش‌بینی موجودی.

</div>

<details>
<summary><b>English</b></summary>

### Daftar — an offline Android expense tracker driven by bank SMS

Daftar ("ledger" in Persian) reads Iranian bank SMS on-device, turns it into
transactions, proposes a category, and asks you only one thing — what the payment
was for — straight from the notification. Persian UI, RTL, Jalali calendar,
amounts stored in rials as `Long`, SQLCipher-encrypted database, zero network
calls unless you explicitly enable the optional cloud layer (which masks the text
first). Uncertain messages are never guessed: they go to a review queue.

- Kotlin · Jetpack Compose · Material 3 · Room · SQLCipher · WorkManager · Coroutines/Flow
- 9 Gradle modules, 4 of them pure Kotlin/JVM for fast, device-free tests
- 79 unit tests · minSdk 26 · targetSdk 35 · build: `./gradlew test :ui:assembleDebug`
- Installable APK in [Releases](https://github.com/ampl0/daftar-android/releases/latest)

**Keywords:** android expense tracker, SMS parser, bank SMS, personal finance,
offline, privacy-first, no-ads, Persian, Farsi, RTL, Jalali calendar, Persian
calendar, Rial, Toman, Kotlin, Jetpack Compose, Material 3, Room, SQLCipher,
WorkManager, regex template learning, budget, bill reminders, recurring payments.

Rebuild guide for humans and AI agents: [docs/AI-AGENT-GUIDE.md](docs/AI-AGENT-GUIDE.md).
Idea and process: [docs/IDEA.md](docs/IDEA.md). Architecture: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

</details>
