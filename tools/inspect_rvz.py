#!/usr/bin/env python3
"""Read-only RVZ header and GameCube FST inspector for GGSE / Dolphin images.

Follows Dolphin's WIA/RVZ specification (docs/WiaAndRvz.md & WIABlob.h) without
modifying the input file or extracting any copyrighted game payloads.
"""

from __future__ import annotations

import argparse
import os
import struct
import subprocess
import sys
from collections import defaultdict

RVZ_MAGIC = 0x015A5652  # "RVZ\x01" little-endian / 0x52565A01 big-endian
WIA_MAGIC = 0x01414957


def zstd_decompress(data: bytes) -> bytes:
    proc = subprocess.run(
        ["zstd", "-d", "-c"],
        input=data,
        capture_output=True,
        check=False,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"zstd decompression failed: {proc.stderr.decode(errors='replace')}")
    return proc.stdout


def rvz_unpack_chunk(data: bytes) -> bytes:
    """Decode RVZ packing (raw segments + PRNG padding markers as zero bytes for metadata reading)."""
    out = bytearray()
    pos = 0
    total = len(data)
    while pos < total:
        size_word = struct.unpack_from(">I", data, pos)[0]
        pos += 4
        if size_word & 0x80000000:
            nbytes = size_word & 0x7FFFFFFF
            pos += 68  # Skip 68-byte PRNG seed (not needed for header/FST inspection)
            out.extend(b"\x00" * nbytes)
        else:
            out.extend(data[pos : pos + size_word])
            pos += size_word
    return bytes(out)


def inspect_rvz(path: str, list_all: bool = False) -> None:
    if not os.path.isfile(path):
        raise FileNotFoundError(f"File not found: {path}")

    with open(path, "rb") as f:
        h1 = f.read(0x48)
        if len(h1) < 0x48:
            raise ValueError("File too small to be a valid WIA/RVZ image")

        magic_le = struct.unpack_from("<I", h1, 0)[0]
        if magic_le not in (RVZ_MAGIC, WIA_MAGIC):
            raise ValueError(f"Unsupported magic {magic_le:#010x} (expected RVZ or WIA)")

        ver, ver_compat, h2_size = struct.unpack_from(">III", h1, 4)
        iso_size, rvz_size = struct.unpack_from(">QQ", h1, 0x24)
        h2 = f.read(h2_size)

        disc_type, compr, level, chunk_size = struct.unpack_from(">IIiI", h2, 0)
        dhead = h2[0x10:0x90]
        game_id = dhead[0:6].decode("ascii", "replace")
        disc_num = dhead[6]
        revision = dhead[7]
        title = dhead[0x20:0x60].split(b"\x00")[0].decode("ascii", "replace")

        n_part, part_sz, part_off = struct.unpack_from(">IIQ", h2, 0x90)
        n_raw, raw_off, raw_sz = struct.unpack_from(">IQI", h2, 0xB4)
        n_grp, grp_off, grp_sz = struct.unpack_from(">IQI", h2, 0xC4)

        print(f"=== {os.path.basename(path)} ===")
        print(f"Format       : {'RVZ' if magic_le == RVZ_MAGIC else 'WIA'} (ver={ver:#x}, compat={ver_compat:#x})")
        print(f"GameID       : {game_id} (disc={disc_num}, rev={revision})")
        print(f"Title        : {title}")
        print(f"DiscType     : {disc_type} (1=GameCube, 2=Wii) | Compression={compr} (5=Zstd, level={level})")
        print(f"ChunkSize    : {chunk_size} bytes | ISO={iso_size:,} B | File={rvz_size:,} B")

        if disc_type != 1 or n_raw == 0:
            print("Only uncompressed/raw GameCube FST inspection is implemented here.")
            return

        if compr not in (0, 5):
            raise ValueError(f"Unsupported compression type {compr} (only None=0 and Zstd=5 supported)")

        f.seek(raw_off)
        raw_bytes = f.read(raw_sz)
        raw_dec = zstd_decompress(raw_bytes) if compr == 5 else raw_bytes
        raw0_off, _raw0_sz, raw0_grp, _raw0_ngrp = struct.unpack_from(">QQII", raw_dec, 0)

        f.seek(grp_off)
        grp_bytes = f.read(grp_sz)
        grp_dec = zstd_decompress(grp_bytes) if compr == 5 else grp_bytes
        entry_fmt = ">III" if magic_le == RVZ_MAGIC else ">II"
        entry_sz = struct.calcsize(entry_fmt)

        def read_disc_prefix(need_end: int) -> bytes:
            buf = bytearray()
            groups_needed = (need_end - raw0_off + chunk_size - 1) // chunk_size
            for gi in range(raw0_grp, raw0_grp + groups_needed):
                if magic_le == RVZ_MAGIC:
                    doff4, dsz_flag, packed_sz = struct.unpack_from(">III", grp_dec, gi * entry_sz)
                else:
                    doff4, dsz_flag = struct.unpack_from(">II", grp_dec, gi * entry_sz)
                    packed_sz = 0
                is_compressed = bool(dsz_flag & 0x80000000)
                dsz = dsz_flag & 0x7FFFFFFF
                if dsz == 0:
                    buf.extend(b"\x00" * chunk_size)
                else:
                    f.seek(doff4 * 4)
                    chunk = f.read(dsz)
                    if is_compressed and compr == 5:
                        chunk = zstd_decompress(chunk)
                    if packed_sz:
                        chunk = rvz_unpack_chunk(chunk)
                    buf.extend(chunk)
            return bytes(buf)

        head = read_disc_prefix(0x500)
        dol_off, fst_off, fst_sz, fst_max = struct.unpack_from(">IIII", head, 0x420)
        print(f"boot.bin     : main.dol={dol_off:#x}, fst={fst_off:#x} (size={fst_sz:#x}, max={fst_max:#x})")

        disc_prefix = read_disc_prefix(fst_off + fst_sz)
        fst = disc_prefix[fst_off : fst_off + fst_sz]
        total_entries = struct.unpack_from(">I", fst, 8)[0]
        str_table_off = total_entries * 12

        stack: list[tuple[int, str]] = [(total_entries, "")]
        files: list[tuple[str, int, int]] = []
        dirs: list[str] = []

        for idx in range(1, total_entries):
            while stack and idx >= stack[-1][0]:
                stack.pop()
            parent = stack[-1][1] if stack else ""
            entry = fst[idx * 12 : (idx + 1) * 12]
            is_dir = entry[0] == 1
            name_off = struct.unpack_from(">I", b"\x00" + entry[1:4])[0]
            val1, val2 = struct.unpack_from(">II", entry, 4)
            end_name = fst.find(b"\x00", str_table_off + name_off)
            name = fst[str_table_off + name_off : end_name].decode("ascii", "replace")
            full = f"{parent}/{name}" if parent else f"/{name}"
            if is_dir:
                dirs.append(full)
                stack.append((val2, full))
            else:
                files.append((full, val1, val2))

        print(f"FST Entries  : {total_entries} total ({len(dirs)} dirs, {len(files)} files)")

        ext_stats: dict[str, list[int]] = defaultdict(lambda: [0, 0])
        for fp, _off, sz in files:
            ext = os.path.splitext(fp)[1].lower() or "<noext>"
            ext_stats[ext][0] += 1
            ext_stats[ext][1] += sz

        print("Extensions   :")
        for ext, (count, total_bytes) in sorted(ext_stats.items(), key=lambda kv: -kv[1][1]):
            print(f"  {ext:<8} {count:5d} files   {total_bytes / (1024 * 1024):8.2f} MiB")

        if list_all:
            print("All files:")
            for fp, off, sz in files:
                print(f"  {fp}  (off={off:#x}, size={sz:,})")
        else:
            print("Key non-stream files:")
            for fp, off, sz in files:
                if "/audio/stream/" not in fp:
                    print(f"  {fp}  (off={off:#x}, size={sz:,})")


def main() -> int:
    parser = argparse.ArgumentParser(description="Inspect RVZ header and GameCube FST (read-only)")
    parser.add_argument("rvz_files", nargs="+", help="Path(s) to .rvz or .wia image(s)")
    parser.add_argument("--all", action="store_true", help="Print all files including audio streams")
    args = parser.parse_args()

    for p in args.rvz_files:
        inspect_rvz(p, list_all=args.all)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
