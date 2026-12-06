#!/usr/bin/env python3
"""5-Layer Full-Disc String Census & Manifest Builder for GGSEA4."""

import json
import re
import struct
import sys
import zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from inspect_strings import RVZReader, DISC1, DISC2

OUT_PATH = Path(__file__).resolve().parent.parent / "work" / "translation_manifest.json"
PRINTABLE_RE = re.compile(rb"[\x20-\x7e\x80-\xff\n\r\t]{4,}")
HAS_WORD_RE = re.compile(r"[A-Za-z]{2,}")


def clean_str(raw: bytes) -> str:
    return raw.decode("latin-1", errors="replace").strip("\x00\r")


def is_meaningful_text(s: str) -> bool:
    if len(s) < 3 or not HAS_WORD_RE.search(s):
        return False
    bad = sum(1 for c in s if ord(c) < 32 and c not in "\n\t")
    if bad > 0:
        return False
    alpha = sum(1 for c in s if c.isalpha() or c == " ")
    return alpha / len(s) >= 0.55


def add_entry(entries: list, counts: dict, prefix: str, layer: str, disc: str, loc: dict, text: str):
    idx = counts.get(prefix, 0) + 1
    counts[prefix] = idx
    entries.append({
        "id": f"{prefix}_{idx:05d}",
        "layer": layer,
        "disc": disc,
        "location": loc,
        "source_text": text,
        "arabic_text": "",
        "status": "untranslated",
    })


def scan_codec(r: RVZReader, entries: list, counts: dict):
    print("[1/5] Scanning /shared/codec.dat...", flush=True)
    data = r.read_file("/shared/codec.dat")
    pos = 0
    n = len(data)
    while pos < n:
        if 0x20 <= data[pos] <= 0x7E or data[pos] >= 0xC0:
            end = data.find(b"\x00", pos)
            if end != -1 and 3 <= (end - pos) <= 1024:
                raw = data[pos:end]
                s = clean_str(raw)
                if is_meaningful_text(s) and (" " in s or len(s) >= 6):
                    add_entry(entries, counts, "L1_CODEC", "codec", "shared",
                              {"file": "/shared/codec.dat", "offset": pos, "max_bytes": end - pos}, s)
                pos = end + 1
                continue
        pos += 1


def scan_vox(r: RVZReader, entries: list, counts: dict):
    print("[2/5] Scanning /shared/vox.dat (0x00070004 subtitle blocks)...", flush=True)
    off, sz = r.files["/shared/vox.dat"]
    chunk_sz = 16 * 1024 * 1024
    overlap = 64 * 1024
    seen_offs = set()
    cur = 0
    while cur < sz:
        rd_len = min(chunk_sz + overlap, sz - cur)
        buf = r.read_range(off + cur, rd_len)
        for m in re.finditer(rb"\x00\x07\x00\x04", buf):
            abs_pos = cur + m.start()
            if abs_pos in seen_offs or m.start() + 16 > len(buf):
                continue
            seen_offs.add(abs_pos)
            sub_flag, blk_sz = struct.unpack_from(">II", buf, m.start() + 4)
            if sub_flag == 0x00000040 and m.start() + 40 <= len(buf):
                s_end = buf.find(b"\x00", m.start() + 24, m.start() + 64)
                if s_end != -1:
                    s = clean_str(buf[m.start() + 24 : s_end])
                    if s and s != "Missing subtitle" and is_meaningful_text(s):
                        add_entry(entries, counts, "L2_VOX", "vox", "shared",
                                  {"file": "/shared/vox.dat", "offset": abs_pos + 24, "max_bytes": s_end - (m.start() + 24)}, s)
            elif sub_flag == 0x00010004 and 24 <= blk_sz <= 65536 and m.start() + blk_sz <= len(buf):
                epos = m.start() + 24
                limit = m.start() + blk_sz
                while epos + 16 < limit:
                    _, _, _, esz = struct.unpack_from("<IIII", buf, epos)
                    if esz < 16 or epos + esz > limit:
                        break
                    s_end = buf.find(b"\x00", epos + 16, epos + esz)
                    if s_end != -1:
                        s = clean_str(buf[epos + 16 : s_end])
                        if s and is_meaningful_text(s):
                            add_entry(entries, counts, "L2_VOX", "vox", "shared",
                                      {"file": "/shared/vox.dat", "offset": cur + epos + 16, "entry_size": esz}, s)
                    epos += esz
        if cur + rd_len >= sz:
            break
        cur += chunk_sz


def scan_demo(r: RVZReader, disc_label: str, entries: list, counts: dict):
    print(f"[3/5] Scanning /demo.dat ({disc_label})...", flush=True)
    off, sz = r.files["/demo.dat"]
    chunk_sz = 16 * 1024 * 1024
    overlap = 4096
    seen = set()
    cur = 0
    dlg_re = re.compile(rb"[A-Za-z][A-Za-z0-9 ,.'!?\-:;\n]{7,}\x00")
    while cur < sz:
        rd_len = min(chunk_sz + overlap, sz - cur)
        buf = r.read_range(off + cur, rd_len)
        for m in dlg_re.finditer(buf):
            abs_pos = cur + m.start()
            if abs_pos in seen:
                continue
            seen.add(abs_pos)
            s = clean_str(m.group(0)[:-1])
            if "libVorbis" in s or "vorbis" in s.lower():
                continue
            if is_meaningful_text(s) and " " in s:
                add_entry(entries, counts, f"L3_DEMO_{disc_label.upper()}", "demo", disc_label,
                          {"file": "/demo.dat", "offset": abs_pos, "max_bytes": len(m.group(0)) - 1}, s)
        if cur + rd_len >= sz:
            break
        cur += chunk_sz


def parse_stage_index(r: RVZReader) -> list[tuple[str, int, int]]:
    s_off, s_sz = r.files["/stage.dat"]
    hdr = r.read_range(s_off, 16384)
    total_secs = s_sz // 2048
    stages = []
    pos = 16
    while pos + 12 <= len(hdr):
        name_raw = hdr[pos : pos + 8]
        if name_raw[0] == 0 or not all(32 <= b < 127 or b == 0 for b in name_raw):
            break
        name = name_raw.split(b"\x00", 1)[0].decode("ascii", "replace")
        sec = struct.unpack_from(">I", hdr, pos + 8)[0]
        if not name or sec >= total_secs or (stages and sec < stages[-1][1]):
            break
        stages.append((name, sec))
        pos += 12
    out = []
    for i, (name, sec) in enumerate(stages):
        next_sec = stages[i + 1][1] if i + 1 < len(stages) else total_secs
        if next_sec > sec:
            out.append((name, sec, next_sec))
    return out


def scan_stage(r: RVZReader, disc_label: str, entries: list, counts: dict):
    print(f"[4/5] Scanning /stage.dat ({disc_label})...", flush=True)
    s_off, _ = r.files["/stage.dat"]
    stages = parse_stage_index(r)
    print(f"  Found {len(stages)} stage packages in {disc_label}", flush=True)
    tpl_total = 0
    for name, sec_a, sec_b in stages:
        data = r.read_range(s_off + sec_a * 2048, (sec_b - sec_a) * 2048)
        for m in re.finditer(rb"\x78\x9c|\x78\xda", data):
            z_off = m.start()
            try:
                dec = zlib.decompressobj().decompress(data[z_off:])
            except Exception:
                continue
            tpl_total += len(re.findall(rb"\x00\x20\xaf\x30", dec))
            for sm in re.finditer(rb"[A-Za-z][A-Za-z0-9 ,.'!?\-:;/()%\x80-\xff\n]{5,}\x00", dec):
                s = clean_str(sm.group(0)[:-1])
                if is_meaningful_text(s) and (" " in s or name == "r_cmmn"):
                    add_entry(entries, counts, f"L4_STAGE_{disc_label.upper()}", "stage", disc_label,
                              {"file": "/stage.dat", "stage": name, "zlib_offset": z_off, "dec_offset": sm.start()}, s)
    print(f"  Total TPL headers across {disc_label} stages: {tpl_total}", flush=True)


def scan_exec_and_banner(r: RVZReader, entries: list, counts: dict):
    print("[5/5] Scanning /main.dol, /shared/mgso.rel, /opening.bnr...", flush=True)
    bnr = r.read_file("/opening.bnr")
    if len(bnr) >= 0x1960:
        title = clean_str(bnr[0x1820:0x1860].split(b"\x00", 1)[0])
        desc = clean_str(bnr[0x18A0:0x1960].split(b"\x00", 1)[0])
        if title:
            add_entry(entries, counts, "L5_BNR", "banner", "shared", {"file": "/opening.bnr", "offset": 0x1820}, title)
        if desc:
            add_entry(entries, counts, "L5_BNR", "banner", "shared", {"file": "/opening.bnr", "offset": 0x18A0}, desc)

    for path, prefix in [("/main.dol", "L5_DOL"), ("/shared/mgso.rel", "L5_REL")]:
        d = r.read_file(path)
        for m in re.finditer(rb"[A-Za-z0-9][A-Za-z0-9 ,.'!?\-:;/()%]{4,}\x00", d):
            s = clean_str(m.group(0)[:-1])
            if is_meaningful_text(s) and not s.startswith(("http", "c:\\", "d:\\", "/")):
                add_entry(entries, counts, prefix, "exec", "shared",
                          {"file": path, "offset": m.start(), "max_bytes": len(m.group(0)) - 1}, s)


def main():
    r1 = RVZReader(DISC1)
    r2 = RVZReader(DISC2)
    entries: list = []
    counts: dict = {}

    scan_codec(r1, entries, counts)
    scan_vox(r1, entries, counts)
    scan_demo(r1, "disc1", entries, counts)
    scan_demo(r2, "disc2", entries, counts)
    scan_stage(r1, "disc1", entries, counts)
    scan_stage(r2, "disc2", entries, counts)
    scan_exec_and_banner(r1, entries, counts)

    OUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUT_PATH.write_text(json.dumps({"game_id": "GGSEA4", "counts": counts, "total": len(entries), "entries": entries}, ensure_ascii=False, indent=2))

    print("\n=== CENSUS COMPLETE ===")
    for k, v in sorted(counts.items()):
        print(f"  {k}: {v:,}")
    print(f"  TOTAL STRINGS: {len(entries):,}")
    print(f"  Saved to: {OUT_PATH}")


if __name__ == "__main__":
    main()
