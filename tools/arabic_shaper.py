#!/usr/bin/env python3
"""Arabic contextual shaper + RTL visual order encoder for GGSEA4 (0x80..0xFF)."""

import re

# 128 glyphs mapped exactly to 0x80..0xFF:
# - 12 non-connecting-left letters (iso, fin) = 24
# - hamza (iso) = 1
# - 23 connecting letters (iso, fin, init, med) = 92
# - 4 lam-alef ligatures (iso, fin) = 8
# - 3 Arabic punctuation marks = 3
# Total = 128 (0x80..0xFF)

FORMS = {
    "\u0627": ("\uFE8D", "\uFE8E"),  # ا
    "\u0623": ("\uFE83", "\uFE84"),  # أ
    "\u0625": ("\uFE87", "\uFE88"),  # إ
    "\u0622": ("\uFE81", "\uFE82"),  # آ
    "\u0624": ("\uFE85", "\uFE86"),  # ؤ
    "\u0629": ("\uFE93", "\uFE94"),  # ة
    "\u0649": ("\uFEEF", "\uFEF0"),  # ى
    "\u062F": ("\uFEA9", "\uFEAA"),  # د
    "\u0630": ("\uFEAB", "\uFEAC"),  # ذ
    "\u0631": ("\uFEAD", "\uFEAE"),  # ر
    "\u0632": ("\uFEAF", "\uFEB0"),  # ز
    "\u0648": ("\uFEED", "\uFEEE"),  # و
    "\u0621": ("\uFE80",),           # ء
    "\u0628": ("\uFE8F", "\uFE90", "\uFE91", "\uFE92"),  # ب
    "\u062A": ("\uFE95", "\uFE96", "\uFE97", "\uFE98"),  # ت
    "\u062B": ("\uFE99", "\uFE9A", "\uFE9B", "\uFE9C"),  # ث
    "\u062C": ("\uFE9D", "\uFE9E", "\uFE9F", "\uFEA0"),  # ج
    "\u062D": ("\uFEA1", "\uFEA2", "\uFEA3", "\uFEA4"),  # ح
    "\u062E": ("\uFEA5", "\uFEA6", "\uFEA7", "\uFEA8"),  # خ
    "\u0633": ("\uFEB1", "\uFEB2", "\uFEB3", "\uFEB4"),  # س
    "\u0634": ("\uFEB5", "\uFEB6", "\uFEB7", "\uFEB8"),  # ش
    "\u0635": ("\uFEB9", "\uFEBA", "\uFEBB", "\uFEBC"),  # ص
    "\u0636": ("\uFEBD", "\uFEBE", "\uFEBF", "\uFEC0"),  # ض
    "\u0637": ("\uFEC1", "\uFEC2", "\uFEC3", "\uFEC4"),  # ط
    "\u0638": ("\uFEC5", "\uFEC6", "\uFEC7", "\uFEC8"),  # ظ
    "\u0639": ("\uFEC9", "\uFECA", "\uFECB", "\uFECC"),  # ع
    "\u063A": ("\uFECD", "\uFECE", "\uFECF", "\uFED0"),  # غ
    "\u0641": ("\uFED1", "\uFED2", "\uFED3", "\uFED4"),  # ف
    "\u0642": ("\uFED5", "\uFED6", "\uFED7", "\uFED8"),  # ق
    "\u0643": ("\uFED9", "\uFEDA", "\uFEDB", "\uFEDC"),  # ك
    "\u0644": ("\uFEDD", "\uFEDE", "\uFEDF", "\uFEE0"),  # ل
    "\u0645": ("\uFEE1", "\uFEE2", "\uFEE3", "\uFEE4"),  # م
    "\u0646": ("\uFEE5", "\uFEE6", "\uFEE7", "\uFEE8"),  # ن
    "\u0647": ("\uFEE9", "\uFEEA", "\uFEEB", "\uFEEC"),  # ه
    "\u064A": ("\uFEF1", "\uFEF2", "\uFEF3", "\uFEF4"),  # ي
    "\u0626": ("\uFE89", "\uFE8A", "\uFE8B", "\uFE8C"),  # ئ
}

LAM_ALEF = {
    "\u0627": ("\uFEFB", "\uFEFC"),  # لا
    "\u0623": ("\uFEF7", "\uFEF8"),  # لأ
    "\u0625": ("\uFEF9", "\uFEFA"),  # لإ
    "\u0622": ("\uFEF5", "\uFEF6"),  # لآ
}

PUNCT = ["\u060C", "\u061F", "\u061B"]  # ، ؟ ؛
HARAKAT_RE = re.compile(r"[\u064B-\u065F\u0670\u0640]")

GLYPH_LIST: list[str] = []
for ch, tpl in FORMS.items():
    GLYPH_LIST.extend(tpl)
for ch, tpl in LAM_ALEF.items():
    GLYPH_LIST.extend(tpl)
GLYPH_LIST.extend(PUNCT)

assert len(GLYPH_LIST) == 128, f"Expected 128 glyphs, got {len(GLYPH_LIST)}"
def _sjis_for_index(i: int) -> bytes:
    if i < 94:
        return bytes((0x88, 0x9F + i))
    return bytes((0x89, 0x40 + (i - 94)))


GLYPH_TO_SJIS = {g: _sjis_for_index(i) for i, g in enumerate(GLYPH_LIST)}
GLYPH_TO_BYTE = {g: 0x80 + i for i, g in enumerate(GLYPH_LIST)}


def shape_word_or_run(text: str) -> str:
    text = HARAKAT_RE.sub("", text)
    # Collapse lam + alef ligatures
    tokens = []
    i = 0
    while i < len(text):
        if text[i] == "\u0644" and i + 1 < len(text) and text[i + 1] in LAM_ALEF:
            tokens.append(("LA", text[i + 1]))
            i += 2
        else:
            tokens.append(("CH", text[i]))
            i += 1

    out = []
    for idx, (kind, ch) in enumerate(tokens):
        prev_conn = False
        if idx > 0:
            pk, pch = tokens[idx - 1]
            if pk == "CH" and pch in FORMS and len(FORMS[pch]) == 4:
                prev_conn = True

        next_conn = False
        if idx + 1 < len(tokens):
            nk, nch = tokens[idx + 1]
            if nk == "LA" or (nk == "CH" and nch in FORMS):
                next_conn = True

        if kind == "LA":
            out.append(LAM_ALEF[ch][1 if prev_conn else 0])
        elif ch in FORMS:
            tpl = FORMS[ch]
            if len(tpl) == 1:
                out.append(tpl[0])
            elif len(tpl) == 2:
                out.append(tpl[1 if prev_conn else 0])
            else:
                if prev_conn and next_conn:
                    out.append(tpl[3])
                elif prev_conn:
                    out.append(tpl[1])
                elif next_conn:
                    out.append(tpl[2])
                else:
                    out.append(tpl[0])
        else:
            out.append(ch)
    return "".join(out)


def encode_arabic_rtl(text: str) -> bytes:
    """Shape Arabic text and reverse visual order per line, keeping LTR runs (digits/English) intact."""
    lines_out = []
    for line in text.split("\n"):
        shaped = shape_word_or_run(line)
        # Split into Arabic/neutral vs LTR (ASCII letters/digits) runs
        runs = re.findall(r"[A-Za-z0-9]+(?:[./_-][A-Za-z0-9]+)*|[^A-Za-z0-9]+", shaped)
        vis_parts = []
        for run in reversed(runs):
            if re.match(r"^[A-Za-z0-9]", run):
                vis_parts.append(run)
            else:
                vis_parts.append(run[::-1])
        vis = "".join(vis_parts)
        buf = bytearray()
        for ch in vis:
            if ch in GLYPH_TO_SJIS:
                buf.extend(GLYPH_TO_SJIS[ch])
            elif ord(ch) < 0x80:
                buf.append(ord(ch))
            else:
                buf.append(ord("?"))
        lines_out.append(bytes(buf))
    return b"\n".join(lines_out)


if __name__ == "__main__":
    sample = "سنيك! استخدم سلاح SOCOM رقم 12 فوراً."
    enc = encode_arabic_rtl(sample)
    print("Sample:", sample)
    print("Encoded bytes:", len(enc), enc.hex(" "))
