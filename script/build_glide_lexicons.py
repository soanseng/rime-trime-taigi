#!/usr/bin/env python3
"""Swipe-typing lexicons for Rime schemas on the letter keys.

phah_taibun.dict.yaml -> assets/taigi/glide_lexicon.tsv
    toneless, separator-free spellings with summed dictionary weights.
openxiami_TCJP.dict.yaml -> assets/liur/glide_lexicon.tsv
    3-4 letter 嘸蝦米 codes, weighted by how many characters share the code.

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
