# LibLink (Android) — جاهز لـ Google Play
- بناء Play: من تبويب Actions شغّل "Play Release (AAB)" فينتج ملف .aab (المهمة :app:bundlePlay).
- يستخدم أسرارك: ANDROID_KEYSTORE_BASE64 و ANDROID_KEYSTORE_PASSWORD و ANDROID_KEY_PASSWORD (الاسم المستعار liblink).
- في build.yml العادي غيّر gradle-version من 8.7 إلى 8.11.1 (مطلوب لـ AGP 8.9.1).
