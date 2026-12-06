#!/usr/bin/env python3
"""Read-only deep string & container inspector for GGSEA4 RVZ images."""

import hashlib
import re
import struct
import subprocess

RVZ_MAGIC = 0x015A5652
DISC1 = "/sdcard/Mgs/Metal Gear Solid - The Twin Snakes (USA) (Disc 1).rvz"
DISC2 = "/sdcard/Mgs/Metal Gear Solid - The Twin Snakes (USA) (Disc 2).rvz"


def zstd_decompress(data: bytes) -> bytes:
    proc = subprocess.run(["zstd", "-d", "-c"], input=data, capture_output=True, check=True)
    return proc.stdout


def rvz_unpack_chunk(data: bytes) -> bytes:
    out = bytearray()
    pos = 0
    total = len(data)
    while pos < total:
        size_word = struct.unpack_from(">I", data, pos)[0]
        pos += 4
        if size_word & 0x80000000:
            nbytes = size_word & 0x7FFFFFFF
            pos += 68
            out.extend(b"\x00" * nbytes)
        else:
            out.extend(data[pos : pos + size_word])
            pos += size_word
    return bytes(out)


class RVZReader:
    def __init__(self, path: str):
        self.path = path
        self.f = open(path, "rb")
        h1 = self.f.read(0x48)
        magic_le = struct.unpack_from("<I", h1, 0)[0]
        assert magic_le == RVZ_MAGIC, "Not an RVZ file"
        _, _, h2_size = struct.unpack_from(">III", h1, 4)
        h2 = self.f.read(h2_size)
        self.disc_type, self.compr, _, self.chunk_size = struct.unpack_from(">IIiI", h2, 0)
        n_raw, raw_off, raw_sz = struct.unpack_from(">IQI", h2, 0xB4)
        _, grp_off, grp_sz = struct.unpack_from(">IQI", h2, 0xC4)

        self.f.seek(raw_off)
        raw_dec = zstd_decompress(self.f.read(raw_sz))
        self.raw0_off, self.raw0_sz, self.raw0_grp, self.raw0_ngrp = struct.unpack_from(">QQII", raw_dec, 0)
        self.f.seek(grp_off)
        self.grp_dec = zstd_decompress(self.f.read(grp_sz))
        self.files = self._parse_fst()

    def _read_group(self, gi: int) -> bytes:
        doff4, dsz_flag, packed_sz = struct.unpack_from(">III", self.grp_dec, gi * 12)
        is_comp = bool(dsz_flag & 0x80000000)
        dsz = dsz_flag & 0x7FFFFFFF
        if dsz == 0:
            return b"\x00" * self.chunk_size
        self.f.seek(doff4 * 4)
        chunk = self.f.read(dsz)
        if is_comp:
            chunk = zstd_decompress(chunk)
        if packed_sz:
            chunk = rvz_unpack_chunk(chunk)
        return chunk

    def read_range(self, start: int, length: int) -> bytes:
        g_start = start // self.chunk_size
        g_end = (start + length + self.chunk_size - 1) // self.chunk_size
        buf = bytearray()
        for gi in range(self.raw0_grp + g_start, self.raw0_grp + g_end):
            buf.extend(self._read_group(gi))
        rel_off = start - (g_start * self.chunk_size)
        return bytes(buf[rel_off : rel_off + length])

    def _parse_fst(self) -> dict[str, tuple[int, int]]:
        head = self.read_range(0, 0x500)
        dol_off, fst_off, fst_sz, _ = struct.unpack_from(">IIII", head, 0x420)
        fst = self.read_range(fst_off, fst_sz)
        total = struct.unpack_from(">I", fst, 8)[0]
        str_off = total * 12
        stack = [(total, "")]
        files = {"/main.dol": (dol_off, fst_off - dol_off)}
        for idx in range(1, total):
            while stack and idx >= stack[-1][0]:
                stack.pop()
            parent = stack[-1][1] if stack else ""
            entry = fst[idx * 12 : (idx + 1) * 12]
            is_dir = entry[0] == 1
            name_off = struct.unpack_from(">I", b"\x00" + entry[1:4])[0]
            v1, v2 = struct.unpack_from(">II", entry, 4)
            end_name = fst.find(b"\x00", str_off + name_off)
            name = fst[str_off + name_off : end_name].decode("ascii", "replace")
            full = f"{parent}/{name}" if parent else f"/{name}"
            if is_dir:
                stack.append((v2, full))
            else:
                files[full] = (v1, v2)
        return files

    def read_file(self, path: str, max_bytes: int | None = None) -> bytes:
        off, sz = self.files[path]
        if max_bytes is not None:
            sz = min(sz, max_bytes)
        return self.read_range(off, sz)


def hexdump(data: bytes, limit: int = 128) -> str:
    lines = []
    for i in range(0, min(len(data), limit), 16):
        chunk = data[i : i + 16]
        hex_p = " ".join(f"{b:02x}" for b in chunk)
        asc_p = "".join(chr(b) if 32 <= b < 127 else "." for b in chunk)
        lines.append(f"{i:04x}: {hex_p:<47}  {asc_p}")
    return "\n".join(lines)


def main():
    print("[1/3] Loading Disc 1 & Disc 2 FSTs...")
    r1 = RVZReader(DISC1)
    r2 = RVZReader(DISC2)
    print(f"Disc 1 files: {len(r1.files)} | Disc 2 files: {len(r2.files)}")

    k1, k2 = set(r1.files), set(r2.files)
    only1 = sorted(k1 - k2)
    only2 = sorted(k2 - k1)
    diff_sz = sorted(k for k in (k1 & k2) if r1.files[k][1] != r2.files[k][1])
    print(f"Only in Disc 1 ({len(only1)}):", only1[:15])
    print(f"Only in Disc 2 ({len(only2)}):", only2[:15])
    print(f"Different sizes ({len(diff_sz)}):")
    for k in diff_sz[:25]:
        print(f"  {k}: D1={r1.files[k][1]:,} B | D2={r2.files[k][1]:,} B")

    print("\n[2/3] Checking SHA-256 of shared key files...")
    for path in ["/main.dol", "/shared/mgso.rel", "/shared/codec.dat", "/shared/vox.dat"]:
        if path in r1.files and path in r2.files:
            h1 = hashlib.sha256(r1.read_file(path)).hexdigest()[:16]
            h2 = hashlib.sha256(r2.read_file(path)).hexdigest()[:16]
            print(f"  {path} ({r1.files[path][1]:,} B): D1={h1} | D2={h2} | match={h1==h2}")

    print("\n[3/3] Inspecting codec.dat, vox.dat headers & mgso.rel strings...")
    for path in ["/shared/codec.dat", "/shared/vox.dat"]:
        hdr = r1.read_file(path, 256)
        print(f"\n--- {path} header (first 128 B) ---")
        print(hexdump(hdr, 128))
        u32s = struct.unpack_from(">16I", hdr, 0)
        print("u32[0..15]:", [f"0x{x:08x}" for x in u32s])

    codec_sample = r1.read_file("/shared/codec.dat", 512 * 1024)
    c_strs = re.findall(rb"[ -~]{12,}", codec_sample)
    print(f"\ncodec.dat (first 512KB) ASCII strings >=12 chars: {len(c_strs)}")
    for s in c_strs[:15]:
        print(" ", s.decode("ascii", "replace")[:100])

    rel = r1.read_file("/shared/mgso.rel")
    rel_strs = re.findall(rb"[ -~]{4,}", rel)
    kw = re.compile(rb"(font|kanji|ascii|sjis|utf|\.tpl|codec|vox|sub|msg|menu|hud|stage)", re.I)
    hits = [s.decode("ascii", "replace") for s in rel_strs if kw.search(s)]
    print(f"\nmgso.rel total ASCII strings: {len(rel_strs)} | keyword hits: {len(hits)}")
    for s in hits[:40]:
        print(" ", s[:100])


if __name__ == "__main__":
    main()
