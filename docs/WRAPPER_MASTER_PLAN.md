# الخطة المحدّثة لمشروع MGS: The Twin Snakes (Wrapper + Dynamic HUD + التعريب)

## 1. الرؤية النهائية
تطبيق أندرويد مخصص (**MGS**) مبني فوق Dolphin (`arm64-v8a`) بثيم MGS1 (أحمر + أبيض + رمادي داكن)، يتيح اختيار الإعدادات والدخول المباشر للعبة مع **HUD ديناميكي** يتغير حسب حالة اللاعب، ثم **التعريب الكامل**.

## 2. خطة العمل التدريجية (4 خطوات)
- [x] **الخطوة 1 — إصلاح الواجهة وإعادة ترتيب الأقسام:** (مُنفّذة محلياً)
  - إصلاح تداخل شريط الحالة (`fitsSystemWindows`) + عرض اسم الملف النظيف + تلوين المفاتيح بالأحمر.
  - `Graphics & performance`: Backend, Resolution (1x/2x/3x), FPS Limit, Screen Format (16:9 / 4:3), GPU Driver.
  - `Controls`: التبديل بين **Dynamic HUD** و**Static HUD**.
  - `Overlay`: إظهار **FPS** و**CPU / GPU / RAM**.
  - `Discs & saves`: اختيار **Disc 1** و**Disc 2** + أزرار **Export / Import Save**.
- [x] **الخطوة 2 — ربط الإعدادات بـ Dolphin INI وGPU Driver:** (مُنفّذة محلياً)
  - `WrapperIniWriter.kt` يكتب إعدادات الجرافيك والإحصائيات فعلياً في `Dolphin.ini` / `GFX.ini` قبل الإقلاع + ربط `WrapperGpuDriverHelper` لفتح إعدادات GPU Driver.
- [x] **الخطوة 3 — النسخ الاحتياطي للحفظ + قائمة اللعب الجانبية:** (مُنفّذة محلياً)
  - تنفيذ Export / Import Save (`MemoryCardA.USA.raw`) مع فحص الحجم وأخذ نسخة احتياطية `.bak` تلقائياً (`WrapperSaveManager.kt`).
  - إضافة خيار التبديل بين **Dynamic HUD** و**Static HUD** في القائمة الجانبية أثناء اللعب (`EmulationActivity`) مع مزامنة الحالة (`WrapperHudHelper.kt`).
- [ ] **الخطوة 4 — الـ Dynamic HUD ثم التعريب:**
  - استخراج Pointers ذاكرة `GGSEA4` (السلاح/الأداة/الحالة) وربطها بـ `InputOverlay`.
  - حسم لغز `font_japanese.bin` (`唖雨窺`) عبر سطر `MGS_TS_FONT_DIAG` واستكمال نصوص التعريب.
