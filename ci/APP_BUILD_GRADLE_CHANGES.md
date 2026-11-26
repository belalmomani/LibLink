# تعديلات `app/build.gradle.kts` (يدويًا — لأن ملفك فيه flavors لا أراها)

افتح `app/build.gradle.kts` وطبّق هذه التعديلات الخمسة فقط:

1) في `android { ... }` غيّر الرقمين:
```kotlin
compileSdk = 36
...
targetSdk = 36
```

2) داخل `defaultConfig { ... }` أضف سطرًا (القيمة الافتراضية لكل الإصدارات):
```kotlin
buildConfigField("boolean", "PLAY", "false")
```

3) داخل `signingConfigs { ... }` أضف مفتاح الرفع (من أسرار GitHub، لا يُكتب في الملف):
```kotlin
create("upload") {
    val ks = System.getenv("UPLOAD_KEYSTORE_PATH")
    if (ks != null) {
        storeFile = file(ks)
        storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
        keyAlias = System.getenv("UPLOAD_KEY_ALIAS")
        keyPassword = System.getenv("UPLOAD_KEY_PASSWORD")
    }
}
```

4) داخل `buildTypes { ... }` أضف نوع بناء جديدًا (لا يغيّر debug/release):
```kotlin
create("play") {
    initWith(getByName("release"))
    buildConfigField("boolean", "PLAY", "true")
    signingConfig = signingConfigs.getByName("upload")
    matchingFallbacks += listOf("release")
}
```

5) في `dependencies` احذف سطر Firebase Analytics (غير مستخدم، وحذفه يبسّط إفصاح الخصوصية):
```kotlin
implementation("com.google.firebase:firebase-analytics")   // احذف هذا السطر
```

ثم في ملف `.github/workflows/build.yml` غيّر سطر `gradle-version: 8.7` إلى `gradle-version: 8.11.1`
(مطلوب لأن `build.gradle.kts` في الجذر صار يستخدم AGP 8.9.1).

أسماء مهام البناء بعدها: `:app:bundleAdsPlay` أو `:app:bundleNoadsPlay`.
