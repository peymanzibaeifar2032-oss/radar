# RADAR — مرکز فرماندهی شخصی / Personal command center

نسخه فعلی / Current version: **1.6.1** — همگام‌سازی تحقیق بین اندروید و آیفون با ورود گوگل. — نصب جدید خالی با راهنمای سه‌مرحله‌ای؛ صفحهٔ خانه ساده‌تر؛ پشتیبان با اشتراک و ادغام؛ دنبال‌کردن موضوع تحقیق. — جواب مستقیم با سطح اطمینان بالای گزارش؛ پرسش و پاسخ روی همان تحقیق (سؤال بعدی بپرس). تحقیق با ادامهٔ خودکار وقتی سهمیه یک سرویس تمام شود؛ ترجمهٔ فارسی منابع؛ باز شدن یوتیوب/کروم بیرون از اپ.

**فارسی:** رادار یک اپ اندروید (Kotlin + Jetpack Compose) برای مدیریت پروژه‌ها، کارها، فرصت‌ها، اهداف، حافظه و امور مالی شخصی است. همهٔ اطلاعات فقط روی گوشی ذخیره می‌شود. بخش «تحقیق رادار» (اختیاری) با سرور سایت kasbokarapp.com از اینترنت منبع و تحلیل فارسی پیدا می‌کند. هیچ کلید یا رمزی داخل این کد یا APK نیست.

**English:** RADAR is an offline-first Android app (Kotlin, Jetpack Compose, Room, WorkManager) for projects, tasks, opportunities, goals, notes and personal finance, with an optional online "Research" feature backed by kasbokarapp.com. No API keys or secrets are in this repo or the APK.

- دانلود / Download: https://kasbokarapp.com/radar/
- نسخهٔ وب (آیفون) / Web app (iPhone): https://kasbokarapp.com/radar-web/

## ساخت / Build

Requirements: JDK 17, Android SDK 34.

```bash
./gradlew assembleDebug testDebugUnitTest     # debug build + unit tests
```

Release signing (optional): create an untracked `keystore.properties` in the project root (or point `RADAR_KEY_PROPS` to one):

```properties
storeFile=/path/to/your-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

then run `./gradlew assembleRelease`. Without it, the release build is unsigned. Official APKs are signed with the owner's private key, which is not part of this repository.

Fonts: Vazirmatn (SIL Open Font License, see `OFL.txt`).
