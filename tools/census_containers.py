#!/usr/bin/env python3
import re, struct, sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent))
from inspect_strings import RVZReader, DISC1, hexdump

r = RVZReader(DISC1)

print("=== 1. NON-AUDIO FST FILES ===")
non_audio = [(k, sz) for k, (_, sz) in sorted(r.files.items()) if not k.startswith("/audio/")]
print(f"Count: {len(non_audio)}")
for k, sz in non_audio[:40]:
    print(f"  {k}: {sz:,} B")

print("\n=== 2. CODEC.DAT STRUCTURE ===")
c_head = r.read_file("/shared/codec.dat", 512 * 1024)
m = re.search(rb"Snake!", c_head)
if m:
    off = m.start()
    print(f"First 'Snake!' at offset 0x{off:x}")
    print(hexdump(c_head[max(0, off - 64) : off + 128], 192))

print("\n=== 3. VOX.DAT SUBTITLE CHUNK ===")
v_head = r.read_file("/shared/vox.dat", 256 * 1024)
for m in re.finditer(rb"subtitle", v_head):
    off = m.start()
    print(f"'subtitle' at 0x{off:x}:")
    print(hexdump(v_head[max(0, off - 16) : off + 160], 176))
    break

print("\n=== 4. DEMO.DAT & STAGE.DAT HEADERS ===")
for p in ["/demo.dat", "/stage.dat"]:
    h = r.read_file(p, 256)
    print(f"--- {p} ---")
    print(hexdump(h, 128))

print("\n=== 5. UI / WEAPON / FONT PROBE IN MAIN.DOL & MGSO.REL ===")
terms = [b"SOCOM", b"FAMAS", b"Ration", b"NEW GAME", b"CONTINUE", b"Cardboard", b"GAME OVER", b"font", b"Font", b"FONT"]
for p in ["/main.dol", "/shared/mgso.rel"]:
    data = r.read_file(p)
    found = [t.decode() for t in terms if t in data]
    print(f"  {p}: {found}")
