# إجابات نموذج Data safety (Play Console ← App content ← Data safety)
> مسودة مبنية على الكود الحالي بعد حذف Firebase Analytics. راجعها في النموذج نفسه، فالمسؤولية النهائية عليك.

## الأسئلة العامة
| السؤال | الجواب |
|---|---|
| هل يجمع التطبيق أو يشارك أنواع بيانات مستخدم؟ | نعم |
| هل كل البيانات مشفّرة أثناء النقل؟ | نعم (HTTPS) |
| هل يمكن للمستخدم طلب حذف بياناته؟ | نعم — داخل التطبيق + رابط: `.../delete-account.html` |

## أنواع البيانات
| النوع (في النموذج) | جمع | مشاركة | اختياري؟ | الغرض |
|---|---|---|---|---|
| Personal info ← Email address | نعم | لا | **اختياري** (فقط عند إنشاء حساب مزامنة) | App functionality, Account management |
| Personal info ← User IDs (uid، اسم مستخدم GitHub) | نعم | لا | اختياري | App functionality, Account management |
| Personal info ← Name (اسم المؤلف للـ commits) | نعم | لا | اختياري | App functionality |
| App activity ← Other user-generated content (المكتبة، أسماء المشاريع وروابطها) | نعم | لا | اختياري (مزامنة) | App functionality |
| Device or other IDs ← Advertising ID | نعم | **نعم** (Start.io) | لا (في إصدار الإعلانات) | Advertising |
| Location ← Approximate location (من IP، Start.io) | نعم | **نعم** (Start.io) | لا (في إصدار الإعلانات) | Advertising |
| App info and performance ← Diagnostics (Start.io/Firebase) | نعم | لا | لا | Analytics |

ملاحظات:
- **الـ Token**: يُرسل فقط إلى GitHub بطلب المستخدم (لا إلى خوادمنا). إن فعّل المستخدم «مزامنة الـ Token» يُرفع مشفّرًا لا نستطيع فكّه، والمشفّر الذي لا نملك مفتاحه لا يُعدّ «مجموعًا» حسب تعريف Google، لكن إن أردت التحفظ صرّح به ضمن «Other info».
- إرسال البيانات إلى GitHub بقرار المستخدم يُعدّ نقلًا بمبادرة المستخدم، وليس «مشاركة» حسب تعريف Google (مع إفصاح بارز في سياسة الخصوصية، وهو موجود).
- **إصدار بدون إعلانات** (إن نشرته): احذف صفوف Advertising ID والموقع التقريبي.
- لا تُصرّح بأنك لا تجمع بيانات إطلاقًا: هذا غير صحيح لوجود المزامنة والإعلانات.

## أسئلة App content الأخرى
- **Ads**: نعم يحتوي إعلانات (للإصدار الذي فيه Start.io).
- **Advertising ID**: نعم، للإعلانات.
- **Target audience**: 18 فما فوق (أو 13+، ولا تختر «الأطفال» حتى لا تدخل سياسة Families).
- **App access**: كل الميزات متاحة بلا حساب؛ المزامنة اختيارية. اكتب: «لا حاجة لحساب لتجربة التطبيق. ميزات GitHub تحتاج Token من المستخدم (يمكن للمراجع تجربة المشاريع المحلية بلا Token).»
- **Government / Financial / Health / News apps**: لا.
- **Content rating** (IARC): تطبيق أدوات، بلا عنف ولا محتوى حساس، مستخدمون يتفاعلون؟ لا (لا محتوى مستخدمين عامًا).
- **Declarations**: لا إعلان عن صلاحيات مقيّدة (حذفناها في نسخة Play).
