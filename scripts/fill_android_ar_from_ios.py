#!/usr/bin/env python3
from __future__ import annotations

import re
from pathlib import Path


IOS_HEADER_RE = re.compile(r"^\s*let\s+([a-z]{2})([A-Za-z0-9_]+)\s*:\s*\[String:\s*String\]\s*=\s*\[$")
IOS_ENTRY_RE = re.compile(r'^\s*"([^"]+)"\s*:\s*"(.*)"\s*,?\s*$')
ANDROID_RE = re.compile(r'^(\s*)<string name="([^"]+)"([^>]*)>(.*)</string>\s*$')


def parse_ios(path: Path) -> tuple[dict[str, str], dict[str, str]]:
    lines = path.read_text(encoding="utf-8").splitlines()
    en: dict[str, str] = {}
    ar: dict[str, str] = {}
    lang = None
    for line in lines:
        h = IOS_HEADER_RE.match(line)
        if h:
            lang = h.group(1)
            continue
        if lang and line.strip() == "]":
            lang = None
            continue
        if not lang:
            continue
        m = IOS_ENTRY_RE.match(line)
        if not m:
            continue
        k, v = m.group(1), m.group(2)
        if lang == "en":
            en[k] = v
        elif lang == "ar":
            ar[k] = v
    return en, ar


def looks_english(value: str) -> bool:
    return bool(re.search(r"[A-Za-z]", value)) and not bool(re.search(r"[\u0600-\u06FF]", value))


def main() -> int:
    repo = Path(__file__).resolve().parents[1]
    ios_file = repo / "DiveHub" / "Services" / "LocalizationService.swift"
    android_file = repo / "DiveHubAndroid" / "app" / "src" / "main" / "res" / "values-ar" / "strings.xml"

    en_map, ar_map = parse_ios(ios_file)
    key_map: dict[str, str] = {}
    phrase_map: dict[str, str] = {}
    for key, en_val in en_map.items():
        ar_val = ar_map.get(key)
        if not ar_val:
            continue
        if ar_val == en_val:
            continue
        if not re.search(r"[\u0600-\u06FF]", ar_val):
            continue
        key_map[key] = ar_val
        phrase_map[en_val] = ar_val

    lines = android_file.read_text(encoding="utf-8").splitlines()
    changed = 0
    out: list[str] = []
    for line in lines:
        m = ANDROID_RE.match(line)
        if not m:
            out.append(line)
            continue
        indent, key, attrs, value = m.groups()
        if 'translatable="false"' in attrs or not looks_english(value):
            out.append(line)
            continue
        replacement = key_map.get(key) or phrase_map.get(value)
        if replacement and replacement != value:
            out.append(f'{indent}<string name="{key}"{attrs}>{replacement}</string>')
            changed += 1
        else:
            out.append(line)

    android_file.write_text("\n".join(out) + "\n", encoding="utf-8")
    print(f"Updated from iOS Arabic map: {changed}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
