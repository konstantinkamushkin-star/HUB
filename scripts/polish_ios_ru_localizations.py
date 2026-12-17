#!/usr/bin/env python3
from __future__ import annotations

import re
from pathlib import Path

from deep_translator import GoogleTranslator


HEADER_RE = re.compile(r"^(\s*)let\s+ru([A-Za-z0-9_]+)\s*:\s*\[String:\s*String\]\s*=\s*\[$")
ENTRY_RE = re.compile(r'^(\s*)"([^"]+)"\s*:\s*"(.*)"\s*(,?)\s*$')
PLACEHOLDER_RE = re.compile(r"%\d+\$[sd]|%\d*d|%\d*s|\\\([^)]+\)")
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


def should_translate(key: str, value: str) -> bool:
    if not key.startswith(CRITICAL_PREFIXES):
        return False
    if re.search(r"[А-Яа-яЁё]", value):
        return False
    if not re.search(r"[A-Za-z]", value):
        return False
    if value.startswith("http://") or value.startswith("https://"):
        return False
    if value.startswith("@") or value.endswith("@example.com"):
        return False
    return True


def restore_placeholders(source: str, target: str) -> str:
    src = PLACEHOLDER_RE.findall(source)
    dst = PLACEHOLDER_RE.findall(target)
    out = target
    for i, token in enumerate(dst):
        if i < len(src):
            out = out.replace(token, src[i], 1)
    return out


def main() -> int:
    path = Path(__file__).resolve().parents[1] / "DiveHub" / "Services" / "LocalizationService.swift"
    lines = path.read_text(encoding="utf-8").splitlines()
    tr = GoogleTranslator(source="english", target="russian")

    inside_ru = False
    changed = 0
    for idx, line in enumerate(lines):
        if HEADER_RE.match(line):
            inside_ru = True
            continue
        if inside_ru and line.strip() == "]":
            inside_ru = False
            continue
        if not inside_ru:
            continue
        m = ENTRY_RE.match(line)
        if not m:
            continue
        indent, key, value, comma = m.groups()
        if not should_translate(key, value):
            continue
        translated = tr.translate(value) or value
        translated = restore_placeholders(value, translated)
        if translated == value:
            continue
        lines[idx] = f'{indent}"{key}": "{translated}"{comma}'
        changed += 1

    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Updated iOS ru entries: {changed}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
