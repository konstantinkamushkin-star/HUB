#!/usr/bin/env python3
from __future__ import annotations

import argparse
import re
from pathlib import Path

from deep_translator import GoogleTranslator


HEADER_RE = re.compile(r"^(\s*)let\s+([a-z]{2})([A-Za-z0-9_]+)\s*:\s*\[String:\s*String\]\s*=\s*\[$")
ENTRY_RE = re.compile(r'^(\s*)"([^"]+)"\s*:\s*"(.*)"\s*(,?)\s*$')
TOKEN_RE = re.compile(r"%\d+\$[sd]|%\d+\.\d+f|%\d*d|%\d*s|\\\([^)]+\)|\{[A-Za-z0-9_]+\}")
TARGET = {"ru": "russian", "zh": "chinese (simplified)", "ar": "arabic"}


def has_script(locale: str, text: str) -> bool:
    if locale == "ru":
        return bool(re.search(r"[А-Яа-яЁё]", text))
    if locale == "zh":
        return bool(re.search(r"[\u4e00-\u9fff]", text))
    if locale == "ar":
        return bool(re.search(r"[\u0600-\u06FF]", text))
    return False


def should_translate(locale: str, value: str) -> bool:
    if not re.search(r"[A-Za-z]", value):
        return False
    if has_script(locale, value):
        return False
    if value.startswith("http://") or value.startswith("https://"):
        return False
    if "@" in value and "." in value:
        return False
    if re.fullmatch(r"[A-Za-z0-9._:/?&=%+\\-]+", value):
        return False
    return True


def protect_tokens(text: str) -> tuple[str, dict[str, str]]:
    out = text
    mapping = {}
    for i, tok in enumerate(TOKEN_RE.findall(text)):
        marker = f"__TOK{i}__"
        mapping[marker] = tok
        out = out.replace(tok, marker, 1)
    return out, mapping


def restore_tokens(text: str, mapping: dict[str, str]) -> str:
    out = text
    for marker, tok in mapping.items():
        out = out.replace(marker, tok)
    return out


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--locale", required=True, choices=list(TARGET))
    parser.add_argument("--max", type=int, default=120)
    args = parser.parse_args()

    path = Path(__file__).resolve().parents[1] / "DiveHub" / "Services" / "LocalizationService.swift"
    lines = path.read_text(encoding="utf-8").splitlines()

    candidates = []
    current_lang = None
    for idx, line in enumerate(lines):
        h = HEADER_RE.match(line)
        if h:
            current_lang = h.group(2)
            continue
        if current_lang and line.strip() == "]":
            current_lang = None
            continue
        if current_lang != args.locale:
            continue
        m = ENTRY_RE.match(line)
        if not m:
            continue
        indent, key, value, comma = m.groups()
        if should_translate(args.locale, value):
            src, mapping = protect_tokens(value)
            candidates.append((idx, indent, key, value, comma, src, mapping))
            if len(candidates) >= args.max:
                break

    if not candidates:
        print(f"{args.locale}: no candidates")
        return 0

    tr = GoogleTranslator(source="english", target=TARGET[args.locale])
    uniq, seen = [], set()
    for _, _, _, _, _, src, _ in candidates:
        if src not in seen:
            seen.add(src)
            uniq.append(src)

    cache = {}
    for i in range(0, len(uniq), 15):
        batch = uniq[i : i + 15]
        try:
            translated = tr.translate_batch(batch)
        except Exception:
            translated = [tr.translate(x) or x for x in batch]
        for src, dst in zip(batch, translated):
            cache[src] = dst or src

    updated = 0
    for idx, indent, key, old, comma, src, mapping in candidates:
        new_val = restore_tokens(cache.get(src, src), mapping)
        if new_val != old:
            lines[idx] = f'{indent}"{key}": "{new_val}"{comma}'
            updated += 1

    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"{args.locale}: updated {updated} of {len(candidates)} candidates")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
