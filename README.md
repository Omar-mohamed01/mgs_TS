# mgs_TS — بيئة تعريب وتخصيص MGS: The Twin Snakes على Dolphin Android

مشروع هندسي مخصص لتهيئة وتشغيل وتعريب **Metal Gear Solid: The Twin Snakes** (`GGSEA4`) على أجهزة Android (`arm64-v8a`) بطريقة **غير تدميرية (Non-destructive)** عبر **Riivolution / GameModDescriptor** وخط بناء آلي عبر **GitHub Actions** لنسخة Dolphin Android الرسمية.

راجع [PROJECT_CHARTER.md](./PROJECT_CHARTER.md) للاطلاع على القواعد الصارمة وضوابط حقوق النشر وترخيص **GPLv2**.

## هيكل المستودع

- `PROJECT_CHARTER.md` — ميثاق المشروع والقواعد الصارمة.
- `.github/workflows/build-android.yml` — خط GitHub Actions CI لبناء Dolphin Android (`arm64-v8a`) باستخدام NDK `30.0.15729638`.
- `dolphin-patches/` — رقع `*.patch` نظيفة (`GPL-2.0-or-later`) تُطبَّق على `dolphin-emu/dolphin` أثناء CI.
- `localization/ggse01/` — ملفات التعريب غير التدميري (`GGSE_AR.xml`، قالب `mgs_ts_ar.dolphin.json.template`، ومساحة عمل محلية متجاهلة في Git).
- `controls/ggse01/` — قوالب إعدادات اللعبة (`GGSE01.ini` / `GGSEA4.ini`) وتخصيصات تخطيط اللمس (`touch_overlay_preset.json`).
- `tools/inspect_rvz.py` — أداة فحص للقراءة فقط (Read-only) لترويسة وهيكل ملفات RVZ دون المساس بالنسخ الأصلية.
- `tools/verify_env.sh` — فحص نظافة المستودع ومساحة التخزين والأدوات.
- `docs/GGSEA4_FST_ANALYSIS.md` — التحليل التقني لهيكل ملفات القرصين (`GGSEA4`) واستراتيجية التعريب.

## التحقق السريع محلياً

```bash
./tools/verify_env.sh
python3 tools/inspect_rvz.py "/sdcard/Mgs/Metal Gear Solid - The Twin Snakes (USA) (Disc 1).rvz"
```
