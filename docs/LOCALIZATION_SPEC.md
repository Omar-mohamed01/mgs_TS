# MGS: The Twin Snakes (`GGSEA4`) — 100% Localization Technical Specification

## 1. Disc Comparison (Disc 1 vs Disc 2)
- **GameID:** `GGSEA4` (USA, Rev 0)
- **Non-audio FST files:** 18 files total.
- **Byte-for-Byte Identical Across Disc 1 & Disc 2 (Localized Once, Shared):**
  - `/main.dol`: `1,988,864 B` (SHA-256 prefix: `4fd348550b3416da`)
  - `/shared/mgso.rel`: `5,729,024 B` (SHA-256 prefix: `1c121560acf0f212`)
  - `/shared/codec.dat`: `12,409,824 B` (SHA-256 prefix: `12b3791e68f79196`)
  - `/shared/vox.dat`: `97,419,264 B` (SHA-256 prefix: `40ac9a7ff71416e0`)
- **Per-Disc Differences (Localized Independently per Disc):**
  - `/demo.dat`: Disc 1 `493,955,072 B` | Disc 2 `585,379,840 B`
  - `/stage.dat`: Disc 1 `198,709,248 B` | Disc 2 `203,001,856 B`
  - Audio banks (`/audio/banks/bankXXX.spd/.spt`, `.sbas/Sync`) — no localization required.

## 2. Font & Text Rendering Architecture
- **Engine Font System:** `mgso.rel` uses Nintendo GameCube SDK `OSFont` (`OS_FONT_SIZE_ANSI = 0x10120`, 12 verified references).
- **8-Bit Encoding Support:** `codec.dat` and `stage.dat` already use `0x80..0xFF` bytes for European accented characters (French, German, Italian).
- **Arabic Font Strategy (`font_ansi.bin`):**
  - Replace/override Dolphin's `Sys/GC/font_ansi.bin` inside the custom `mgs_TS` Dolphin Android fork.
  - Preserve `0x20..0x7E` (ASCII digits, punctuation, `SOCOM`, `FAMAS`, `C4`, etc.).
  - Map all Arabic contextual glyph forms (Isolated, Initial, Medial, Final + `لا/لأ/لإ/لآ` ligatures) into the 128 extended slots (`0x80..0xFF`) with exact per-glyph pixel widths in `OSFontHeader.width[256]`.
  - Perform **contextual shaping + RTL visual reversal + bidirectional digit/ASCII preservation + line wrapping** offline at injection time.

## 3. All 5 Localization Layers (Zero-Leak Coverage)

### Layer 1: Codec Dialogue (`/shared/codec.dat`)
- **Format:** Little-endian `u32` pointer table (`0x80000000 | rel_offset`) immediately preceding null-terminated multi-language plaintext strings (`\n` line breaks).
- **Patching:** Rebuild pointer table & string pool (or Riivolution file/range replacement).

### Layer 2: Voiced Dialogue Subtitles (`/shared/vox.dat`)
- **Format:** Chunked stream. Subtitle containers use tag `0x00070004` (`be32` block size, `le32` payload size).
- **Subtitle Entry:** 16-byte LE header (`[0x00: unk][0x04: time/id][0x08: speaker/crc][0x0C: le32 entry_size]`) followed by null-terminated UTF-8/8-bit text, 4-byte aligned.

### Layer 3: Cutscene Subtitles (`/demo.dat` — Disc 1 & Disc 2)
- **Format:** Mixed stream containing `libVorbis` audio, raw-deflate (`wbits=-15`) cutscene binary blocks, and **uncompressed subtitle text blocks**.
- **Patching:** Locate all subtitle chunks per disc and apply Riivolution byte-range (`offset`, `length`, `resize="false"`) patches to avoid duplicating 494–585 MB containers.

### Layer 4: Stage Packages, Menus, Weapons & Items (`/stage.dat` — Disc 1 & Disc 2)
- **Format:** Sector-indexed archive (`2048 B` sectors; e.g., `r_cmmn`, `r_title`, `sna_nod`, `mrl_def`).
- **Text:** `zlib`-compressed (`0x78 0x9C`) blocks (e.g., `r_cmmn @0x000800`, `107,488 B` decompressed weapon/item descriptions & UI strings).
- **Graphics (`.tpl`):** `r_cmmn @0x009800` contains 29 TPLs (weapon/item labels, HUD/Codec/Radar UI); `r_title @0x000800` contains 52 `512x262 CMPR` title/menu graphics.

### Layer 5: Executables & System Graphics (`/main.dol`, `/shared/mgso.rel`, `/opening.bnr`)
- `/shared/mgso.rel`: Contains hardcoded weapon/system strings (e.g., `SOCOM`, `FAMAS`, `menu print`).
- `/main.dol @0x0e7660`: 11 TPL images (boot/60Hz/Progressive Scan prompts).
- `/opening.bnr`: GameCube banner title & description (`6,496 B`).
