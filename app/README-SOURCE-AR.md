# إنجاز كير — السورس (إصدار 1.89)

تطبيق أندرويد (WebView) لكشف حساب الأدوية والمستلزمات الطبية — مستشفى قنا العام.
Package: `eg.enjaz.next`

## المحتويات
- `src/` — كود Java (MainActivity، PdfTools، EnjazApi، PdfProvider، CrashLog).
- `assets/` — واجهة التطبيق (HTML/JS/CSS) والخطوط والشعارات.
- `res/` — أيقونة التطبيق.
- `AndroidManifest.xml` — إعدادات التطبيق (versionCode 90، versionName 1.89).
- `build.sh` — سكربت بناء يوضح الخطوات (aapt2 → javac → d8 → zipalign).

## ملاحظات
- ملف `assets/prices-server-config.js` غير مضمّن. انسخ `assets/prices-server-config.example.js`
  إلى `prices-server-config.js` وضع `projectId` و`apiKey` بتاع مشروع Firebase بتاعك.
- لا يوجد في هذا الأرشيف أي كيه ستور أو كلمات سر أو مفاتيح توقيع.
- التوقيع بيتم بمفتاحك الخاص قبل التثبيت.
