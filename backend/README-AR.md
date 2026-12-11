# Fennec Remote Playlist QR — حزمة المصدر

هذه الحزمة مبنية على فحص مستودع `tayebi7/FennecPlayer` الحالي. الحزمة الفعلية هي `com.tayebi7.fennecplayer`، وملفات القائمة الحالية هي `Playlist`, `PlaylistStore`, و`Repo`. لا تستبدل هذه الملفات؛ الإضافة تستخدمها مباشرة.

## محتويات الحزمة
- `backend/`: API بـ Node.js + Express + PostgreSQL، وصفحة هاتف عربية لإرسال M3U أو Xtream.
- `android/`: شاشة Kotlin تعرض QR ورمز ربط مؤقت، وتنتظر الطلب، ثم تطلب موافقة المستخدم على التلفزيون، وتتحقق من القائمة عبر `Repo.verify` وتحفظها في `PlaylistStore`.
- `backend/.env.example`: متغيرات التشغيل.

## النشر
1. ارفع مجلد `backend` إلى GitHub (داخل المستودع نفسه أو مستودع منفصل).
2. أنشئ PostgreSQL مستضافاً، وضع رابط الاتصال في `DATABASE_URL` (ملف `render.yaml` يعرّف قاعدة Render عند استخدام Blueprint).
3. أنشئ مفتاح تشفير Base64 بطول 32 بايت بالأمر:
   `node -e "console.log(require('crypto').randomBytes(32).toString('base64'))"`
4. عيّن الناتج في `PLAYLIST_ENCRYPTION_KEY`، وعين رابط الخدمة في `PUBLIC_BASE_URL`.
5. انشر المستودع على Render باستخدام ملف `render.yaml` الموجود في الجذر، وأدخل `PLAYLIST_ENCRYPTION_KEY` في إعدادات الخدمة. Render يمرر `RENDER_EXTERNAL_URL` تلقائياً. لا تستخدم GitHub Pages لتشغيل API.
6. افتح `https://YOUR-SERVICE/health` وتأكد من ظهور `{"ok":true,...}`.
7. اتبع `android/README-INTEGRATION.md` لإضافة شاشة Kotlin وربط عنوان API في Gradle.

## تدفق الأمان
- QR يحمل رابط صفحة الربط ورمزاً مؤقتاً من 8 أرقام فقط، ولا يحمل بيانات IPTV.
- رمز الربط صالح 10 دقائق.
- الخادم يخزن تجزئة رمز الربط ورمز جهاز التلفزيون، ويشفر بيانات الاشتراك AES-256-GCM في PostgreSQL.
- التلفزيون يعرض اسم القائمة ونوعها ويطلب موافقة صريحة قبل استلام بياناتها.
- لا تسجل الخادم أجسام الطلبات، ولا تضع بيانات الاشتراك في سجلات التطبيق.

## تنبيه قبل الإنتاج
هذه حزمة مصدر أولية للتكامل وليست APK مبنياً أو خدمة منشورة. يجب تعيين عنوان API الحقيقي ومفتاح التشفير وقاعدة البيانات، ثم تشغيل بناء GitHub Actions واختبار الربط على تلفزيون فعلي. استخدم فقط قوائم IPTV التي تملك حق الوصول إليها.
