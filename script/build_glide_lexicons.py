#!/usr/bin/env python3
"""Swipe-typing lexicons for Rime schemas on the letter keys.

phah_taibun.dict.yaml -> assets/taigi/glide_lexicon.tsv
    toneless, separator-free spellings with summed dictionary weights.
openxiami_TCJP.dict.yaml -> assets/liur/glide_lexicon.tsv
    3-4 letter 嘸蝦米 codes, weighted by how many characters share the code.
terra_pinyin.dict.yaml + essay.txt -> assets/zhuyin/glide_lexicon.tsv
    toneless 大千 key strings (what Rime's bopomofo_tw receives) of words, weighted by essay.txt.

Run after script/sync_taigi_assets.sh.
"""

import re
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/assets/shared/phah_taibun.dict.yaml"
DST = ROOT / "app/src/main/assets/taigi/glide_lexicon.tsv"
LIUR_SRC = ROOT / "app/src/main/assets/shared/openxiami_TCJP.dict.yaml"
LIUR_DST = ROOT / "app/src/main/assets/liur/glide_lexicon.tsv"
MIN_LEN, MAX_LEN = 3, 24

weights: Counter[str] = Counter()
in_body = False
for line in SRC.read_text(encoding="utf-8").splitlines():
    if not in_body:
        in_body = line == "..."
        continue
    fields = line.split("\t")
    if len(fields) < 3 or fields[0].startswith("#"):
        continue
    spelling = re.sub(r"[\d\s\-]", "", fields[1]).lower()
    if not re.fullmatch(r"[a-z]+", spelling) or not MIN_LEN <= len(spelling) <= MAX_LEN:
        continue
    try:
        weights[spelling] += int(fields[2])
    except ValueError:
        continue

DST.parent.mkdir(parents=True, exist_ok=True)
with DST.open("w", encoding="utf-8") as out:
    for spelling, weight in sorted(weights.items(), key=lambda kv: (-kv[1], kv[0])):
        out.write(f"{spelling}\t{weight}\n")
print(f"{len(weights)} spellings -> {DST}", file=sys.stderr)


liur: Counter[str] = Counter()
in_body = False
for line in LIUR_SRC.read_text(encoding="utf-8").splitlines():
    if not in_body:
        in_body = line == "..."
        continue
    fields = line.split("\t")
    if len(fields) < 2 or fields[0].startswith("#"):
        continue
    code = fields[1].strip().lower()
    if re.fullmatch(r"[a-z]{3,4}", code):
        liur[code] += 1

LIUR_DST.parent.mkdir(parents=True, exist_ok=True)
with LIUR_DST.open("w", encoding="utf-8") as out:
    for code, count in sorted(liur.items()):
        out.write(f"{code}\t{count}\n")
print(f"{len(liur)} liur codes -> {LIUR_DST}", file=sys.stderr)


# --- 注音 (大千): toneless key strings of Mandarin words ------------------------------------------------

ZHUYIN_YAML = ROOT / "app/src/main/assets/shared/zhuyin.yaml"
TERRA_SRC = ROOT / "app/src/main/assets/shared/terra_pinyin.dict.yaml"
ESSAY_SRC = ROOT / "app/src/main/assets/shared/essay.txt"
ZHUYIN_DST = ROOT / "app/src/main/assets/zhuyin/glide_lexicon.tsv"
ZHUYIN_MAX_BYTES = 3_000_000
ZHUYIN_MIN_KEYS = 3
ZHUYIN_MAX_SYLLABLES = 4
ZHUYIN_MIN_WEIGHT = 100  # terra_pinyin.dict.yaml's min_phrase_weight


def load_zhuyin_tables(path: Path = ZHUYIN_YAML):
    """The pinyin->zhuyin spelling rules and the 大千 key map, read from the schema's own zhuyin.yaml."""
    rules: list[tuple[re.Pattern[str], str]] = []
    keymap: dict[str, str] = {}
    section = ""
    for line in path.read_text(encoding="utf-8").splitlines():
        if line and not line[0].isspace():
            section = line.rstrip(":")
            continue
        if section == "pinyin_to_zhuyin":
            m = re.match(r"\s*- xform/([^/]*)/([^/]*)/", line)
            if m:
                rules.append((re.compile(m.group(1)), re.sub(r"\$(\d)", r"\\\1", m.group(2))))
        elif section == "keymap_bopomofo":
            m = re.match(r"\s*- 'xlit\|([^|]*)\|([^|]*)\|'", line)
            if m:
                keymap = dict(zip(m.group(1), m.group(2)))
    if not rules or not keymap:
        raise SystemExit(f"{path}: pinyin_to_zhuyin / keymap_bopomofo not found")
    return rules, keymap


ZHUYIN_RULES, ZHUYIN_KEYMAP = load_zhuyin_tables()


def pinyin_to_keys(syllable: str) -> str:
    """One terra_pinyin syllable (`ni3`) -> its toneless 大千 keys (`su`)."""
    for pattern, replacement in ZHUYIN_RULES:
        syllable = pattern.sub(replacement, syllable)
    syllable = re.sub(r"\d$", "", syllable)
    return "".join(ZHUYIN_KEYMAP[c] for c in syllable)


def _zhuyin_self_check() -> None:
    """Pairs worked out by hand from the 大千 map (ㄋ=s ㄧ=u ㄏ=c ㄠ=l ㄓ=5 ㄨ=j ㄩ=m ㄝ=, ㄡ=. ㄥ=/ ㄦ=- ...)."""
    known = {
        "ni3": "su", "hao3": "cl", "zhi1": "5", "shi4": "g", "chi1": "t", "ri4": "b", "ci4": "h", "si4": "n",
        "er2": "-", "wo3": "ji", "wu3": "j", "yi1": "u", "yu3": "m", "ju1": "rm", "qu4": "fm", "xue2": "vm,",
        "yue4": "m,", "lve4": "xm,", "yuan2": "m0", "yun2": "mp", "you3": "u.", "liu2": "xu.", "jiu3": "ru.",
        "dui4": "2jo", "bian1": "1u0", "ying1": "u/", "xiong1": "vm/", "zhong1": "5j/", "zhuang4": "5j;",
        "weng1": "j/", "ong1": "j/", "wen2": "jp", "m2": "aj",
    }
    for pinyin, keys in known.items():
        got = pinyin_to_keys(pinyin)
        assert got == keys, (pinyin, got, keys)
    # 你好: ㄋㄧ ㄏㄠ
    assert pinyin_to_keys("ni3") + pinyin_to_keys("hao3") == "sucl"


_zhuyin_self_check()


def zhuyin_lexicon() -> Counter[str]:
    essay: dict[str, int] = {}
    for line in ESSAY_SRC.read_text(encoding="utf-8").splitlines():
        word, _, weight = line.partition("\t")
        if weight.isdigit():
            essay[word] = int(weight)

    totals: Counter[str] = Counter()
    in_body = False
    for line in TERRA_SRC.read_text(encoding="utf-8").splitlines():
        if not in_body:
            in_body = line == "..."
            continue
        fields = line.split("\t")
        if len(fields) < 2 or fields[0].startswith("#"):
            continue
        weight = essay.get(fields[0], 0)
        if weight < ZHUYIN_MIN_WEIGHT:
            continue
        syllables = fields[1].split()
        if not 1 <= len(syllables) <= ZHUYIN_MAX_SYLLABLES:
            continue
        share = float(fields[2].rstrip("%")) / 100 if len(fields) > 2 and fields[2].endswith("%") else 1.0
        try:
            keys = "".join(pinyin_to_keys(s) for s in syllables)
        except KeyError:
            continue
        if len(keys) >= ZHUYIN_MIN_KEYS:
            totals[keys] += round(weight * share)
    return totals


def write_zhuyin_lexicon() -> None:
    totals = zhuyin_lexicon()
    ZHUYIN_DST.parent.mkdir(parents=True, exist_ok=True)
    written = size = 0
    with ZHUYIN_DST.open("w", encoding="utf-8") as out:
        for keys, weight in sorted(totals.items(), key=lambda kv: (-kv[1], kv[0])):
            if weight <= 0:
                continue
            line = f"{keys}\t{weight}\n"
            size += len(line)
            if size > ZHUYIN_MAX_BYTES:
                break
            out.write(line)
            written += 1
    print(f"{written}/{len(totals)} zhuyin key strings ({size} bytes) -> {ZHUYIN_DST}", file=sys.stderr)


write_zhuyin_lexicon()
