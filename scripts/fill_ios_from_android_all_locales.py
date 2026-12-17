#!/usr/bin/env python3
from __future__ import annotations

import re
from pathlib import Path


IOS_HEADER_RE = re.compile(r"^(\s*)let\s+([a-z]{2})([A-Za-z0-9_]+)\s*:\s*\[String:\s*String\]\s*=\s*\[$")
IOS_ENTRY_RE = re.compile(r'^(\s*)"([^"]+)"\s*:\s*"(.*)"\s*(,?)\s*$')
ANDROID_RE = re.compile(r'\s*<string name="([^"]+)"(?:[^>]*)>(.*?)</string>')
LOCALES = ("ru", "es", "de", "fr", "zh", "ar")


def load_android_locale(path: Path) -> dict[str, str]:
    out: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        m = ANDROID_RE.match(line)
        if m:
            out[m.group(1)] = m.group(2)
    return out


def parse_ios_english(lines: list[str]) -> dict[str, str]:
    en: dict[str, str] = {}
    lang = None
    for line in lines:
        h = IOS_HEADER_RE.match(line)
        if h:
            lang = h.group(2)
            continue
        if lang and line.strip() == "]":
            lang = None
            continue
        if lang != "en":
            continue
        m = IOS_ENTRY_RE.match(line)
        if m:
            en[m.group(2)] = m.group(3)
    return en


def main() -> int:
    repo = Path(__file__).resolve().parents[1]
    ios_file = repo / "DiveHub" / "Services" / "LocalizationService.swift"
    res_dir = repo / "DiveHubAndroid" / "app" / "src" / "main" / "res"
    lines = ios_file.read_text(encoding="utf-8").splitlines()
    en_map = parse_ios_english(lines)
    android_maps = {lang: load_android_locale(res_dir / f"values-{lang}" / "strings.xml") for lang in LOCALES}

    current_lang = None
    updated = {lang: 0 for lang in LOCALES}
    for idx, line in enumerate(lines):
        h = IOS_HEADER_RE.match(line)
        if h:
            current_lang = h.group(2)
            continue
        if current_lang and line.strip() == "]":
            current_lang = None
            continue
        if current_lang not in LOCALES:
            continue
        m = IOS_ENTRY_RE.match(line)
        if not m:
            continue
        indent, key, value, comma = m.groups()
        en_value = en_map.get(key)
        if not en_value or value != en_value:
            continue
        candidate = android_maps[current_lang].get(key)
        if not candidate or candidate == en_value:
            continue
        lines[idx] = f'{indent}"{key}": "{candidate}"{comma}'
        updated[current_lang] += 1

    ios_file.write_text("\n".join(lines) + "\n", encoding="utf-8")
    for lang in LOCALES:
        print(f"{lang}: updated {updated[lang]}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
