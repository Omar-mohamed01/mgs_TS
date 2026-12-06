#!/usr/bin/env python3
"""Patch upstream font_japanese.bin with 128 Arabic glyphs at idx 796 (0x889F) and Yay0-compress."""

import struct
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parent))
from arabic_shaper import GLYPH_LIST

ROOT = Path(__file__).resolve().parent.parent
IN_DEC = ROOT / "work" / "upstream_font_japanese_dec.bin"
OUT_YAY0 = ROOT / "localization" / "ggse01" / "font_japanese.bin"
OUT_PREVIEW = ROOT / "work" / "font_japanese_arabic_preview.png"
FONT_PATH = "/system/fonts/NotoNaskhArabicUI-Bold.ttf"

START_IDX = 796          # 0x889F ('亜') verified empirically
WIDTH_TABLE_OFF = 0x0030
SHEET_OFFSET = 0x0EE4
SHEET_BYTES = 512 * 512 // 4
CELLS_PER_ROW = 21       # 21x21 = 441 cells per sheet
CELL_SIZE = 24


def write_cell_2bpp(data: bytearray, idx: int, cell_img: Image.Image) -> None:
    sheet = idx // 441
    in_sheet = idx % 441
    cx = in_sheet % CELLS_PER_ROW
    cy = in_sheet // CELLS_PER_ROW
    base = SHEET_OFFSET + sheet * SHEET_BYTES
    px_map = cell_img.load()

    for py in range(CELL_SIZE):
        y = cy * CELL_SIZE + py
        ty, iy = y // 8, y % 8
        for px in range(CELL_SIZE):
            x = cx * CELL_SIZE + px
            tx, ix = x // 8, x % 8
            gray = px_map[px, py]
            val = min(3, (gray + 42) // 85)  # Quantize 0..255 -> 0..3 ([0x0,0x5,0xA,0xF])
            byte_off = base + (ty * 64 + tx) * 16 + iy * 2 + (ix // 4)
            shift = (3 - (ix % 4)) * 2
            data[byte_off] = (data[byte_off] & ~(0x3 << shift)) | (val << shift)


def yay0_compress(src: bytes) -> bytes:
    n = len(src)
    masks = []
    links = bytearray()
    chunks = bytearray()
    cur_mask = 0
    bit_pos = 31
    head: dict[bytes, list[int]] = {}
    i = 0

    while i < n:
        best_len = 0
        best_dist = 0
        if i + 3 <= n:
            key = src[i:i + 3]
            cands = head.get(key)
            if cands:
                for pos in reversed(cands[-32:]):
                    dist = i - pos
                    if dist > 4096:
                        break
                    max_l = min(273, n - i)
                    l = 3
                    while l < max_l and src[pos + l] == src[i + l]:
                        l += 1
                    if l > best_len:
                        best_len = l
                        best_dist = dist
                        if best_len == 273:
                            break

        if best_len >= 3:
            d = best_dist - 1
            if best_len >= 18:
                links.extend(struct.pack(">H", d))
                chunks.append(best_len - 18)
            else:
                links.extend(struct.pack(">H", ((best_len - 2) << 12) | d))
            for k in range(i, min(i + best_len, n - 2)):
                lst = head.setdefault(src[k:k + 3], [])
                lst.append(k)
                if len(lst) > 64:
                    del lst[:-32]
            i += best_len
        else:
            cur_mask |= (1 << bit_pos)
            chunks.append(src[i])
            if i + 3 <= n:
                lst = head.setdefault(src[i:i + 3], [])
                lst.append(i)
                if len(lst) > 64:
                    del lst[:-32]
            i += 1

        bit_pos -= 1
        if bit_pos < 0:
            masks.append(cur_mask)
            cur_mask = 0
            bit_pos = 31

    if bit_pos != 31:
        masks.append(cur_mask)

    mask_bytes = struct.pack(f">{len(masks)}I", *masks)
    link_offset = 16 + len(mask_bytes)
    chunk_offset = link_offset + len(links)
    hdr = struct.pack(">4sIII", b"Yay0", n, link_offset, chunk_offset)
    return hdr + mask_bytes + bytes(links) + bytes(chunks)


def yay0_decompress(blob: bytes) -> bytes:
    magic, size, link_off, chunk_off = struct.unpack(">4sIII", blob[:16])
    assert magic == b"Yay0"
    out = bytearray()
    mask_pos = 16
    bit_idx = 0
    cur_mask = 0
    while len(out) < size:
        if bit_idx == 0:
            cur_mask = struct.unpack(">I", blob[mask_pos:mask_pos + 4])[0]
            mask_pos += 4
            bit_idx = 32
        bit_idx -= 1
        if (cur_mask >> bit_idx) & 1:
            out.append(blob[chunk_off])
            chunk_off += 1
        else:
            entry = struct.unpack(">H", blob[link_off:link_off + 2])[0]
            link_off += 2
            dist = (entry & 0xFFF) + 1
            count = (entry >> 12) & 0xF
            if count == 0:
                count = blob[chunk_off] + 18
                chunk_off += 1
            else:
                count += 2
            for _ in range(count):
                out.append(out[-dist])
    return bytes(out)


def main():
    assert IN_DEC.exists(), f"Missing {IN_DEC}"
    data = bytearray(IN_DEC.read_bytes())
    font_ar = ImageFont.truetype(FONT_PATH, 18)

    preview = Image.new("L", (16 * CELL_SIZE, 8 * CELL_SIZE), 0)
    for i, ch in enumerate(GLYPH_LIST):
        cell = Image.new("L", (CELL_SIZE, CELL_SIZE), 0)
        draw = ImageDraw.Draw(cell)
        bbox = draw.textbbox((0, 0), ch, font=font_ar, anchor="ls")
        gw = bbox[2] - bbox[0]
        ox = 1 - bbox[0] if gw <= 22 else max(0, (CELL_SIZE - gw) // 2 - bbox[0])
        draw.text((ox, 18), ch, fill=255, font=font_ar, anchor="ls")

        font_idx = START_IDX + i
        write_cell_2bpp(data, font_idx, cell)
        data[WIDTH_TABLE_OFF + font_idx] = max(4, min(CELL_SIZE, gw + 1))

        px = (i % 16) * CELL_SIZE
        py = (i // 16) * CELL_SIZE
        preview.paste(cell, (px, py))

    OUT_PREVIEW.parent.mkdir(parents=True, exist_ok=True)
    preview.save(OUT_PREVIEW)

    compressed = yay0_compress(bytes(data))
    assert yay0_decompress(compressed) == bytes(data), "Yay0 round-trip mismatch!"
    OUT_YAY0.parent.mkdir(parents=True, exist_ok=True)
    OUT_YAY0.write_bytes(compressed)
    print(f"Patched {len(GLYPH_LIST)} glyphs -> {OUT_YAY0} ({len(compressed):,} bytes)")
    print(f"Preview saved -> {OUT_PREVIEW}")


if __name__ == "__main__":
    main()
