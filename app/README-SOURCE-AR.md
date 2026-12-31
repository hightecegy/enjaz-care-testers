# إنجاز كير — السورس (إصدار 2.0.65، versionCode 160)

تطبيق أندرويد (WebView) لكشف حساب الأدوية والمستلزمات الطبية — مستشفى قنا العام.
Package: `eg.enjaz.next`

## المحتويات
- `src/` — كود Java (MainActivity، PdfTools، EnjazApi، PdfProvider، CrashLog،
  InvoiceUploader، SmcPortalActivity، Switch، UpdateCheck، …).
- `assets/` — واجهة التطبيق (HTML/JS/CSS) والخطوط والشعارات.
- `res/` — أيقونة التطبيق.
- `AndroidManifest.xml` — إعدادات التطبيق (versionCode 160، versionName 2.0.65).
- `build.sh` — سكربت البناء الأصلي؛ و`build-ci.sh` هو اللي بيستخدمه الـ CI
  (بناء debug + توقيع debug على الـ runner).

## نسخة الاختبار — اللي اتغيّر عن السورس الأصلي (وبس)
1. **تصوير الشاشة مسموح**: في `MainActivity.onCreate` اتشال
   `getWindow().setFlags(8192, 8192)` و`screenCaptureAllowed` بقى `true`،
   عشان المجرّبين يقدروا يشوفوا الشاشة. النسخة الحقيقية بتفضل مانعة التصوير
   افتراضيًا.
2. **الأسعار وهمية**: كل الـ 432 سعر في `assets/index.html`
   (`seedDb` / `supplySeed` / `cathSeed`) اتبدّلوا بقيم من 1.25 لـ 50.00 جنيه.
3. **التوقيع debug** بس. مفيش كيه ستور ولا مفتاح توقيع ولا كلمة سر هنا.

## ملاحظات
- لا يوجد في هذا الأرشيف أي كيه ستور أو كلمات سر أو مفاتيح توقيع.
- التوقيع الحقيقي بيتم بمفتاحك الخاص قبل التثبيت.
