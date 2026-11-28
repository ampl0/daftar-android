# ساخت، تست و انتشار

## پیش‌نیازها

| ابزار | نسخه |
| --- | --- |
| JDK | 17 |
| Android SDK Platform | 35 (`platforms;android-35`) |
| Android Build Tools | 35.0.0 |
| Gradle | 8.9 (از طریق `gradlew`، نصب جدا لازم نیست) |
| RAM پیشنهادی | حداقل ۳ گیگابایت آزاد برای بیلد UI |

مسیر SDK در فایل `local.properties` (که commit نمی‌شود) تنظیم می‌شود:

```properties
sdk.dir=/path/to/Android/Sdk
```

نمونه فایل برای کپی: `local.properties.example`.

## بیلد و تست

```bash
# همه تست‌های واحد + APK دیباگ
./gradlew test :ui:assembleDebug

# فقط تست‌ها (سریع، بدون اندروید SDK هم اجرا می‌شود چون JVM خالص‌اند)
./gradlew test
```

خروجی APK:

```
ui/build/outputs/apk/debug/ui-debug.apk
```

`applicationId` در دیباگ `ir.daftar.app.debug` و در release `ir.daftar.app` است، بنابراین
می‌توانید هر دو را هم‌زمان روی یک گوشی نصب کنید.

## نصب روی گوشی

```bash
adb install -r ui/build/outputs/apk/debug/ui-debug.apk
```

یا فایل APK را کپی کنید و «نصب از منابع نامشخص» را برای فایل‌منیجر فعال کنید. اولین
اجرا آنبوردینگ و درخواست مجوز `READ_SMS` را نشان می‌دهد.

## بیلد release

```bash
./gradlew :ui:assembleRelease
# خروجی: ui/build/outputs/apk/release/ui-release-unsigned.apk
```

**مهم:** در وضعیت فعلی `signingConfig = signingConfigs.getByName("debug")` است تا
کاربر بدون keystore هم بتواند نسخه release (با R8/minify) بسازد. پیش از هر انتشار
عمومی، keystore خودتان را بسازید و در `ui/build.gradle.kts` جایگزین کنید:

```bash
keytool -genkeypair -v -keystore daftar-release.jks -alias daftar \
        -keyalg RSA -keysize 4096 -validity 10000
```

کلید و رمزها را در `keystore.properties` (که در `.gitignore` هست) نگه دارید و در
`build.gradle.kts` از آن بخوانید. **هرگز keystore را commit نکنید.**

## CI (GitHub Actions)

`.github/workflows/android.yml` روی هر push و pull request این‌ها را اجرا می‌کند:

1. راه‌اندازی JDK 17 و Android SDK
2. `./gradlew test`
3. `./gradlew :ui:assembleDebug`
4. آپلود APK به‌عنوان artifact با نام `daftar-debug-apk`

هیچ secret یا کلیدی در CI لازم نیست؛ تست‌ها و بیلد دیباگ کاملاً آفلاین‌اند.

## انتشار نسخه (Release)

برای هر نسخه:

1. `versionCode` و `versionName` را در `ui/build.gradle.kts` بالا ببرید.
2. `CHANGELOG.md` را به‌روز کنید.
3. `./gradlew test :ui:assembleDebug` را سبز کنید.
4. تگ بزنید و APK را به release بچسبانید:

```bash
git tag -a v1.0.0 -m "Daftar 1.0.0"
git push origin main --tags
gh release create v1.0.0 ui/build/outputs/apk/debug/ui-debug.apk \
   --title "دفتر 1.0.0" --notes-file CHANGELOG.md
```

> در این مخزن، نسخه `v1.0.0` با همین APK دیباگ منتشر شده است. نام فایل روی release
> `daftar-1.0.0-debug.apk` است تا کاربر بتواند مستقیم دانلود و نصب کند.

## عیب‌یابی

| نشانه | علت رایج | راه حل |
| --- | --- | --- |
| `SDK location not found` | `local.properties` نیست | `sdk.dir` را تنظیم کنید |
| `Unsupported class file major version` | JDK قدیمی/جدید | JDK 17 را با `JAVA_HOME` ست کنید |
| بیلد UI طولانی یا `OutOfMemoryError` | heap گریدل | `org.gradle.jvmargs=-Xmx1600m` در `gradle.properties` (پیش‌فرض همین است) |
| `Room` + `KSP` خطای نسخه | ناسازگاری KSP با Kotlin | نسخه‌های قفل‌شده در [DECISIONS.md#۱۳](DECISIONS.md) را نگه دارید |
| نصب APK رد می‌شود | نسخه بالاتر نصب است | `adb uninstall ir.daftar.app.debug` |
