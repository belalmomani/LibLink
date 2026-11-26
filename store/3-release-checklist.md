# قائمة الإصدار إلى Google Play

## أ) ما تغيّر في الكود (مُطبَّق في المجلد android/)
1. **حُذفت** من نسخة Play: `MANAGE_EXTERNAL_STORAGE` و`REQUEST_INSTALL_PACKAGES` و`READ/WRITE_EXTERNAL_STORAGE` — هذه صلاحيات مقيّدة؛ تثبيت الـ APK ليس من الاستخدامات المسموحة، والوصول لكل الملفات لا يُمنح لتطبيق Git. زر «تثبيت» في Play يصير «مشاركة الملف». المشاريع تُحفظ في مجلد التطبيق (الوضع اليدوي مخفي).
2. **حذف الحساب** داخل التطبيق (الإعدادات ← المزامنة السحابية) + صفحة ويب `docs/delete-account.html` — مطلوب لأي تطبيق ينشئ حسابات.
3. `allowBackup=false` + قواعد استخراج: لا يُنسخ الـ Token إلى Google Drive.
4. إعلانات: صلاحية `AD_ID` + نافذة موافقة على الإعلانات المخصّصة (Start.io تطلبها لمستخدمي أوروبا) + مفتاح في الإعدادات + إعلانات تجريبية مطفأة افتراضيًا في Play.
5. `targetSdk 36` (إلزامي الآن لأي تطبيق/تحديث جديد منذ 31 أغسطس 2026) + `enableEdgeToEdge()`.
6. حذف Firebase Analytics (غير مستخدم).

## ب) خطوات يدوية (بالترتيب)
1. انسخ محتوى `android/` فوق مشروع الأندرويد، ثم طبّق `ci/APP_BUILD_GRADLE_CHANGES.md` وانسخ `ci/play-release.yml` إلى `.github/workflows/`.
2. **مفتاح التوقيع — قرار مهم**
   - المفتاح الحالي `liblink.keystore` وكلمة سره مكتوبتان داخل المستودع. إن كان المستودع **عامًا** فالمفتاح مكشوف: اجعله خاصًا فورًا.
   - تفعّل Play **App Signing**؛ تحتاج «مفتاح رفع» جديدًا سريًّا:
     `keytool -genkeypair -v -storetype PKCS12 -keystore upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000`
     ثم `base64 -w0 upload.jks` وضعه في أسرار المستودع: `UPLOAD_KEYSTORE_BASE64` و`UPLOAD_KEYSTORE_PASSWORD` و`UPLOAD_KEY_ALIAS` و`UPLOAD_KEY_PASSWORD`. احتفظ بنسخة من `upload.jks` خارج GitHub.
   - **التحديث فوق النسخة المثبّتة يدويًا:** نسخة Play توقّعها Google بمفتاح مختلف عن `liblink.keystore`، فمن ثبّت APK من GitHub سيحتاج إلغاء التثبيت قبل نسخة Play. إن أردت إبقاء نفس المفتاح، اختر عند أول رفع «Upload an existing app signing key» (أداة PEPK) — لكن لا تفعل ذلك إلا بعد تغيير كلمات سر المفتاح ما دام كان مكشوفًا.
3. شغّل Actions ← **Play Release (AAB)** وحمّل `LibLink-play-aab`.
4. أنشئ حساب مطوّر Play (رسم تسجيل لمرة واحدة 25$). **إن كان حسابك شخصيًا** أُنشئ بعد نوفمبر 2023: Google تطلب اختبارًا مغلقًا بعدد محدد من المختبرين لمدة 14 يومًا قبل الإنتاج — تحقق من الشرط الحالي داخل Play Console لأنه تغيّر سابقًا.
5. فعّل **GitHub Pages** من مجلد `docs/` (Settings ← Pages ← Branch: main، Folder: /docs). استبدل `PUT-YOUR-EMAIL-HERE` و`PUT-YOUR-NAME-HERE` في `docs/privacy.html` و`docs/delete-account.html`. الروابط: `https://<user>.github.io/<repo>/privacy.html` و`.../delete-account.html`.
   - لا تضع الـ docs في مستودع خاص (Pages المجانية تتطلب مستودعًا عامًا): افتح مستودعًا عامًا صغيرًا للسياسة فقط.
6. في Play Console: Create app ← أكمل Store listing (`1-store-listing.md`) ← App content (`2-data-safety.md`) ← ارفع AAB على Internal testing أولًا ثم Closed/Production.
7. اختبر النسخة على هاتف حقيقي: الدخول، الاستنساخ، البناء، الإشعار، **حذف الحساب**، رفض موافقة الإعلانات.

## ج) أسباب رفض شائعة تجنّبناها / عليك الانتباه لها
- وصف أو أيقونة يوحيان بأنه تطبيق GitHub الرسمي ← أضفنا إخلاء الاستقلالية ولا تستخدم شعار GitHub (Octocat) في الأيقونة أو اللقطات.
- سياسة خصوصية لا تطابق الكود ← إن أضفت SDK جديدًا حدّث السياسة وData safety قبل الرفع.
- Start.io: تأكد أن مفتاحك في Start.io مفعّل وأن التطبيق مسجّل هناك بحزمة `com.liblink.app` قبل الرفع، وأن الإعلانات التجريبية غير ظاهرة.
- 16 KB page size: يُشترط للتطبيقات المستهدفة لأندرويد 15+؛ تطبيقك Kotlin/Java ومكتباته بلا مكتبات native على الأغلب، لكن افحص تقرير Play Console بعد رفع أول AAB.
- لقطات تُظهر Token أو بريدًا شخصيًا.
