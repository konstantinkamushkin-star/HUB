#!/usr/bin/env python3
from __future__ import annotations

import re
from pathlib import Path


IOS_HEADER_RE = re.compile(r"^\s*let\s+([a-z]{2})([A-Za-z0-9_]+)\s*:\s*\[String:\s*String\]\s*=\s*\[$")
IOS_ENTRY_RE = re.compile(r'^\s*"([^"]+)"\s*:\s*"(.*)"\s*,?\s*$')
ANDROID_RE = re.compile(r'^(\s*)<string name="([^"]+)"([^>]*)>(.*)</string>\s*$')
LOCALES = ("ru", "es", "de", "fr", "zh", "ar")


def parse_ios(path: Path) -> tuple[dict[str, str], dict[str, dict[str, str]]]:
    lines = path.read_text(encoding="utf-8").splitlines()
    en: dict[str, str] = {}
    loc: dict[str, dict[str, str]] = {k: {} for k in LOCALES}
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
        elif lang in loc:
            loc[lang][k] = v
    return en, loc


def main() -> int:
    repo = Path(__file__).resolve().parents[1]
    ios_file = repo / "DiveHub" / "Services" / "LocalizationService.swift"
    res_dir = repo / "DiveHubAndroid" / "app" / "src" / "main" / "res"
    en_map, locale_map = parse_ios(ios_file)

    for lang in LOCALES:
        target = locale_map[lang]
        phrase_map = {}
        for key, en_val in en_map.items():
            t = target.get(key)
            if t and t != en_val:
                phrase_map[en_val] = t

        file_path = res_dir / f"values-{lang}" / "strings.xml"
        lines = file_path.read_text(encoding="utf-8").splitlines()
        changed = 0
        out = []
        for line in lines:
            m = ANDROID_RE.match(line)
            if not m:
                out.append(line)
                continue
            indent, key, attrs, value = m.groups()
            if 'translatable="false"' in attrs:
                out.append(line)
                continue

            replacement = None
            en_value = en_map.get(key)
            target_value = target.get(key)
            if en_value and target_value and value == en_value and target_value != en_value:
                replacement = target_value
            elif value in phrase_map:
                replacement = phrase_map[value]

            if replacement and replacement != value:
                out.append(f'{indent}<string name="{key}"{attrs}>{replacement}</string>')
                changed += 1
            else:
                out.append(line)

        file_path.write_text("\n".join(out) + "\n", encoding="utf-8")
        print(f"{lang}: updated {changed}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
