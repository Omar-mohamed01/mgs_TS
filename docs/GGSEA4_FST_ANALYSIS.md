# تحليل البنية الملفية لـ Metal Gear Solid: The Twin Snakes (`GGSEA4`)

تم الفحص للقراءة فقط (Read-only) عبر [tools/inspect_rvz.py](../tools/inspect_rvz.py) مباشرة على نسختي المستخدم المحليتين:
- `/sdcard/Mgs/Metal Gear Solid - The Twin Snakes (USA) (Disc 1).rvz` (`/storage/emulated/0/Mgs/Metal Gear Solid - The Twin Snakes (USA) (Disc 1).rvz`)
- `/sdcard/Mgs/Metal Gear Solid - The Twin Snakes (USA) (Disc 2).rvz` (`/storage/emulated/0/Mgs/Metal Gear Solid - The Twin Snakes (USA) (Disc 2).rvz`)

## 1. البيانات التعريفية للقرصين (Disc Header)

| الحقل | Disc 1 | Disc 2 |
|---|---|---|
| `GameID` | **`GGSEA4`** | **`GGSEA4`** |
| `Disc` | `0` | `1` |
| `Revision` | `0` | `0` |
| `Title` | `METAL GEAR SOLID THE TWIN SNAKES` | `METAL GEAR SOLID THE TWIN SNAKES` |
| `Format` | RVZ (Zstd level 19, Chunk `131072` B) | RVZ (Zstd level 19, Chunk `131072` B) |
| حجم ISO المنطقي | `1,459,978,240` B | `1,459,978,240` B |
| حجم ملف RVZ | `1,214,568,276` B (~1.13 GiB) | `1,295,677,896` B (~1.21 GiB) |
| `main.dol` offset | `0x1f700` | `0x1f700` |
| `fst.bin` offset / size | `0x205000` / `0x71dc` | `0x205000` / `0x729c` |
| عدد مدخلات FST | `1663` (15 مجلداً، 1647 ملفاً) | `1673` (15 مجلداً، 1657 ملفاً) |

> **ملاحظة حاسمة:** المعرّف الفعلي في ترويسة القرص هو **`GGSEA4`** (رمز المطور `A4` الخاص بـ Konami، وليس `GGSE01`). لذلك يطابق [GGSE_AR.xml](../localization/ggse01/GGSE_AR.xml) السمة `game="GGSE"` و`developer="A4"`، كما تم توفير `GGSEA4.ini` بجانب `GGSE01.ini` في `controls/ggse01/`.

## 2. أين تتواجد النصوص والترجمة، القوائم والخطوط، والأصول الصوتية/المرئية؟

تم التحقق عبر فحص FST وترويسات الحاويات الداخلية في الذاكرة (Read-only):

1. **نصوص الحوارات والترجمة (Dialogue & Subtitles):**
   - `/shared/codec.dat` (`12,409,824` B، متطابق الحجم على القرصين): يحوي نصوص حوارات الراديو (Codec) مباشرة بعد ترويسته (رُصدت سلاسل مثل `Snake`, `What`, `are`, `you`, `doing`... في مطلع الملف).
   - `/shared/vox.dat` (`97,419,264` B، متطابق الحجم على القرصين): يحوي الحوارات الصوتية ومسارات الترجمة المصاحبة لها (رُصدت سلسلة `Missing subtitle` في بدايته).
   - `/demo.dat` (Disc 1: `493,955,072` B | Disc 2: `585,379,840` B): حاوية المشاهد السينمائية (Cutscenes).
2. **القوائم، الخطوط، وأصول المراحل (Menus, Fonts & Stage Assets):**
   - `/stage.dat` (Disc 1: `198,709,248` B | Disc 2: `203,001,856` B): يحوي فهرس المراحل والأصول المشتركة (`r_cmmn`, `r_title`, `r_sna`, `mrl_def`, `mrd_snk`, `palkeys`، وبنية `.cache` / `@cache.qar` / `stage.hzx` الظاهرة في `/shared/stage/preview/data.cnf`).
   - `main.dol` (`off=0x1f700`) و`/shared/mgso.rel` (`5,729,024` B): المنطق البرمجي للمحرك، جداول الخطوط، وإشارات القوائم والحاويات (`shared/codec.dat`, `shared/vox.dat`, `demo.dat`, `menu`, `CODECITP`).
   - `/shared/DebugImages.tpl` (`1,835,136` B)، `/shared/dummy.tpl` (`256` B)، `/shared/face.dat` (`7,034,880` B)، `/opening.bnr` (`6,496` B).
3. **الصوتيات والموسيقى:**
   - بنوك الصوت (`/audio/banks/*.spd`, `*.spt` و`/shared/audio/banks/*`) وبثوث الصوت (`/audio/stream/*L`/`*R` و`/shared/audio/stream/*`: `1,584` ملفاً بدون امتداد في Disc 1 و`1,592` في Disc 2).

## 3. استراتيجية التعريب غير التدميرية

- لأن `/demo.dat` (471–558 MiB) و`/stage.dat` (~190 MiB) ضخمان، يعتمد المسار على تصحيحات النطاقات البايتية في Riivolution (`<file disc="..." external="..." offset="0x..." length="0x..." resize="false" />`) عبر `DiscIO::DirectoryBlobReader` في Dolphin، ما يُبقي ملفي `.rvz` الأصليين سليمين بالكامل دون أي نسخ أو تعديل.
