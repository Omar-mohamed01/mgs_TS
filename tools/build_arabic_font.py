#!/usr/bin/env python3
"""Build GameCube OSFont ANSI (0x10120 bytes) with ASCII 0x20..0x7E + Arabic 0x80..0xFF."""

import struct
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, str(Path(__file__).parent))
from arabic_shaper import GLYPH_LIST

FONT_PATH = "/system/fonts/NotoNaskhArabicUI-Bold.ttf"
OUT_BIN = Path(__file__).resolve().parent.parent / "work" / "font_ansi.bin"
OUT_PNG = Path(__file__).resolve().parent.parent / "work" / "font_preview.png"

SHEET_W = 512
SHEET_H = 256
CELL_W = 22
CELL_H = 23
COLS = SHEET_W // CELL_W  # 23 cols * 11 rows = 253 cells >= 224


def encode_i4_tiled(img: Image.Image) -> bytes:
    """Encode 512x256 L-mode image into GameCube GX_TF_I4 (8x8 tiles, 4bpp)."""
    px = img.load()
    out = bytearray(SHEET_W * SHEET_H // 2)
    idx = 0
    for ty in range(0, SHEET_H, 8):
        for tx in range(0, SHEET_W, 8):
            for y in range(8):
                for x in range(0, 8, 2):
                    p0 = px[tx + x, ty + y] >> 4
                    p1 = px[tx + x + 1, ty + y] >> 4
                    out[idx] = (p0 << 4) | p1
                    idx += 1
    return bytes(out)


def main():
    font_ar = ImageFont.truetype(FONT_PATH, 18)
    import glob
    en_cands = glob.glob("/system/fonts/Roboto*.ttf") + glob.glob("/system/fonts/NotoSans-*.ttf") + [FONT_PATH]
    font_en = ImageFont.truetype(en_cands[0], 17)

    sheet = Image.new("L", (SHEET_W, SHEET_H), 0)
    draw = ImageDraw.Draw(sheet)
    widths = [0] * 256

    for code in range(0x20, 0x100):
        cell_idx = code - 0x20
        cx = (cell_idx % COLS) * CELL_W
        cy = (cell_idx // COLS) * CELL_H

        if code < 0x7F:
            ch = chr(code)
            fnt = font_en
        elif code == 0x7F:
            ch = " "
            fnt = font_en
        else:
            ch = GLYPH_LIST[code - 0x80]
            fnt = font_ar

        if ch == " ":
            widths[code] = 7
            continue

        bbox = draw.textbbox((0, 0), ch, font=fnt)
        gw = bbox[2] - bbox[0]
        gh = bbox[3] - bbox[1]
        ox = cx + max(0, (CELL_W - gw) // 2) - bbox[0]
        oy = cy + max(0, (CELL_H - gh) // 2) - bbox[1]
        draw.text((ox, oy), ch, fill=255, font=fnt)
        widths[code] = max(4, min(CELL_W, gw + 1))

    OUT_BIN.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(OUT_PNG)

    # Build OSFontHeader (0x24 bytes) + width table (0xFC bytes -> 0x120) + 0x10000 I4 image
    hdr = struct.pack(
        ">HHHHHHHHHHIHHHH",
        0,          # fontType = OS_FONT_ENCODE_ANSI
        0x20,       # firstChar
        0xFF,       # lastChar
        0x3F,       # invalChar ('?')
        18,         # ascent
        5,          # descent
        CELL_W,     # width
        CELL_H,     # leading
        CELL_W,     # cellWidth
        CELL_H,     # cellHeight
        0x10000,    # sheetSize
        0,          # sheetFormat = GX_TF_I4
        COLS,       # sheetColumn
        SHEET_H // CELL_H,  # sheetRow
        SHEET_W,    # sheetWidth
    ) + struct.pack(">HH", SHEET_H, 0x24)

    width_tbl = bytes(widths[0x20:0x100])
    pad = b"\x00" * (0x120 - len(hdr) - len(width_tbl))
    i4_data = encode_i4_tiled(sheet)

    blob = hdr + width_tbl + pad + i4_data
    assert len(blob) == 0x10120, f"Unexpected size: {len(blob)}"
    OUT_BIN.write_bytes(blob)
    print(f"Generated {OUT_BIN} ({len(blob):,} bytes) & {OUT_PNG}")


if __name__ == "__main__":
    main()
