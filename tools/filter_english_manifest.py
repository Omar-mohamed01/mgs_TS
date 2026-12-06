#!/usr/bin/env python3
"""Filter translation_manifest.json down to clean English translatable strings."""

import json
import re
from pathlib import Path

WORK = Path(__file__).resolve().parent.parent / "work"
SRC = WORK / "translation_manifest.json"
DST = WORK / "english_manifest.json"

EU_CHARS_RE = re.compile(r"[\u00c0-\u00ff]")
EU_WORDS_RE = re.compile(
    r"\b(vous|avec|dans|pour|une|sur|pas|est|les|des|c'est|qu'il|qui|que|"
    r"der|die|das|und|ist|ein|eine|mit|auf|nicht|sie|ich|wir|du|zu|"
    r"che|per|con|non|una|sono|della|gli|questo|cosa|sta|stai|"
    r"para|los|las|por|como|pero|más|está|eres|esto|todo|hacer)\b",
    re.I,
)
DEBUG_RE = re.compile(r"(%[0-9.\-*]*[sdixXufpc]|Alloc|Failed|Error|Warning|Assert|Dolphin|DVD|GX|OS[A-Z]|__|_t$|::)", re.I)


def is_english(text: str) -> bool:
    if EU_CHARS_RE.search(text):
        return False
    hits = len(EU_WORDS_RE.findall(text))
    words = max(1, len(text.split()))
    if hits >= 2 or (hits == 1 and words <= 5):
        return False
    return True


def main():
    data = json.loads(SRC.read_text())
    entries = data["entries"]

    kept = []
    counts = {}
    skipped_eu = 0
    skipped_dbg = 0

    for e in entries:
        txt = e["source_text"]
        if e["layer"] in ("codec", "stage", "demo", "vox") and not is_english(txt):
            skipped_eu += 1
            continue
        if e["layer"] == "exec" and DEBUG_RE.search(txt):
            skipped_dbg += 1
            continue
        kept.append(e)
        p = e["id"].rsplit("_", 1)[0]
        counts[p] = counts.get(p, 0) + 1

    unique_texts = len(set(e["source_text"] for e in kept))
    DST.write_text(json.dumps({"game_id": "GGSEA4", "counts": counts, "total": len(kept), "unique_texts": unique_texts, "entries": kept}, ensure_ascii=False, indent=2))

    print("=== ENGLISH MANIFEST SUMMARY ===")
    for k, v in sorted(counts.items()):
        print(f"  {k}: {v:,}")
    print(f"  TOTAL ENTRIES: {len(kept):,} (Unique strings: {unique_texts:,})")
    print(f"  Filtered out: EU={skipped_eu:,}, Debug/Code={skipped_dbg:,}")


if __name__ == "__main__":
    main()
