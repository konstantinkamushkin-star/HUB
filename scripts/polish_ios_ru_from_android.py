#!/usr/bin/env python3
from __future__ import annotations

import re
from pathlib import Path


IOS_HEADER_RE = re.compile(r"^(\s*)let\s+ru([A-Za-z0-9_]+)\s*:\s*\[String:\s*String\]\s*=\s*\[$")
IOS_ENTRY_RE = re.compile(r'^(\s*)"([^"]+)"\s*:\s*"(.*)"\s*(,?)\s*$')
ANDROID_RE = re.compile(r'\s*<string name="([^"]+)">(.*)</string>')
CRITICAL_PREFIXES = (
    "ui_",
    "auth_",
    "booking_",
    "explore_",
    "profile_",
    "help_",
    "admin_",
    "trip_",
    "support_",
    "onboarding_",
)


def load_android_ru(path: Path) -> dict[str, str]:
    out: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        m = ANDROID_RE.match(line)
        if m:
            out[m.group(1)] = m.group(2)
    return out


def looks_english(value: str) -> bool:
    return bool(re.search(r"[A-Za-z]", value)) and not bool(re.search(r"[А-Яа-яЁё]", value))


def main() -> int:
    repo = Path(__file__).resolve().parents[1]
    ios = repo / "DiveHub" / "Services" / "LocalizationService.swift"
    android_ru = repo / "DiveHubAndroid" / "app" / "src" / "main" / "res" / "values-ru" / "strings.xml"
    ru_map = load_android_ru(android_ru)

    lines = ios.read_text(encoding="utf-8").splitlines()
    inside_ru = False
    changed = 0
    for i, line in enumerate(lines):
        if IOS_HEADER_RE.match(line):
            inside_ru = True
            continue
        if inside_ru and line.strip() == "]":
            inside_ru = False
            continue
        if not inside_ru:
            continue
        m = IOS_ENTRY_RE.match(line)
        if not m:
            continue
        indent, key, value, comma = m.groups()
        if not key.startswith(CRITICAL_PREFIXES):
            continue
        if not looks_english(value):
            continue
        replacement = ru_map.get(key)
        if not replacement or replacement == value:
            continue
        lines[i] = f'{indent}"{key}": "{replacement}"{comma}'
        changed += 1

    ios.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Updated iOS ru from Android map: {changed}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
