#!/usr/bin/env python3
from __future__ import annotations

import argparse
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path


IOS_LANGS = ("en", "ru", "es", "de", "fr", "zh", "ar")
IOS_TABLE_RE = re.compile(r"let\s+([a-z]{2})([A-Za-z0-9_]+)\s*:\s*\[String:\s*String\]\s*=\s*\[")
IOS_ENTRY_RE = re.compile(r'^\s*"([^"]+)"\s*:\s*"(.*)"\s*,?\s*$')
ANDROID_NAME_RE = re.compile(r'<string\s+name="([^"]+)"')
ANDROID_VALUE_RE = re.compile(r'<string\s+name="([^"]+)">(.*?)</string>')


@dataclass
class IosTable:
    lang_to_entries: dict[str, dict[str, str]] = field(default_factory=dict)


def parse_ios_localization(path: Path) -> dict[str, IosTable]:
    lines = path.read_text(encoding="utf-8").splitlines()
    out: dict[str, IosTable] = {}
    i = 0
    while i < len(lines):
        header = IOS_TABLE_RE.search(lines[i])
        if not header:
            i += 1
            continue

        lang = header.group(1)
        suffix = header.group(2)
        table_name = suffix[0].lower() + suffix[1:]
        entries: dict[str, str] = {}
        i += 1
        while i < len(lines):
            line = lines[i]
            if line.strip() == "]":
                break
            m = IOS_ENTRY_RE.match(line)
            if m:
                entries[m.group(1)] = m.group(2)
            i += 1
        table = out.setdefault(table_name, IosTable())
        table.lang_to_entries[lang] = entries
        i += 1
    return out


def score_script_issues(lang: str, value: str) -> bool:
    # Ignore formatting-only templates and technical placeholders.
    scrubbed = re.sub(r"%\d+\$[sd]|%\d+\.\d+f|%\d*d|%\d*s|\\\([^)]+\)|\{[A-Za-z0-9_]+\}", "", value)
    scrubbed = re.sub(r"[\s\-\–—·•:;,.()/%+_]+", "", scrubbed)
    if not scrubbed:
        return False

    has_cyrillic = bool(re.search(r"[А-Яа-яЁё]", value))
    has_arabic = bool(re.search(r"[\u0600-\u06FF]", value))
    has_han = bool(re.search(r"[\u4e00-\u9fff]", value))
    has_latin = bool(re.search(r"[A-Za-z]", scrubbed))
    if lang == "ru" and has_latin and not has_cyrillic:
        return True
    if lang == "ar" and has_latin and not has_arabic:
        return True
    if lang == "zh" and has_latin and not has_han:
        return True
    return False


def placeholder_tokens(text: str) -> set[str]:
    return set(re.findall(r"%\d+\$[sd]|%\d*d|%\d*s", text))


def audit_ios(path: Path) -> int:
    tables = parse_ios_localization(path)
    failed = False
    print(f"iOS: audited {len(tables)} tables in {path}")
    for table_name in sorted(tables):
        table = tables[table_name]
        base = table.lang_to_entries.get("en", {})
        if not base:
            print(f"[iOS][{table_name}] missing en base table")
            failed = True
            continue
        base_keys = set(base.keys())
        for lang in IOS_LANGS:
            entries = table.lang_to_entries.get(lang, {})
            missing = sorted(base_keys - set(entries.keys()))
            if missing:
                failed = True
                print(f"[iOS][{table_name}][{lang}] missing keys: {len(missing)}")
            placeholder_mismatch = 0
            script_suspects = 0
            for key, en_value in base.items():
                if key not in entries:
                    continue
                value = entries[key]
                if placeholder_tokens(en_value) != placeholder_tokens(value):
                    placeholder_mismatch += 1
                if lang != "en" and score_script_issues(lang, value):
                    script_suspects += 1
            if placeholder_mismatch:
                failed = True
                print(f"[iOS][{table_name}][{lang}] placeholder mismatch: {placeholder_mismatch}")
            if script_suspects:
                print(f"[iOS][{table_name}][{lang}] script suspects: {script_suspects}")
    return 1 if failed else 0


def audit_android(res_dir: Path) -> int:
    base_path = res_dir / "values" / "strings.xml"
    base_text = base_path.read_text(encoding="utf-8")
    base = dict(ANDROID_VALUE_RE.findall(base_text))
    base_keys = set(base.keys())
    failed = False
    print(f"Android: base keys = {len(base_keys)} ({base_path})")
    for values_dir in sorted(res_dir.glob("values-*")):
        loc_file = values_dir / "strings.xml"
        if not loc_file.exists():
            continue
        text = loc_file.read_text(encoding="utf-8")
        values = dict(ANDROID_VALUE_RE.findall(text))
        keys = set(values.keys())
        missing = sorted(base_keys - keys)
        if missing:
            failed = True
            print(f"[Android][{values_dir.name}] missing keys: {len(missing)}")
        mismatch = 0
        suspects = 0
        lang = values_dir.name.split("-", 1)[1]
        for key in base_keys & keys:
            if placeholder_tokens(base[key]) != placeholder_tokens(values[key]):
                mismatch += 1
            if score_script_issues(lang, values[key]):
                suspects += 1
        if mismatch:
            failed = True
            print(f"[Android][{values_dir.name}] placeholder mismatch: {mismatch}")
        if suspects:
            print(f"[Android][{values_dir.name}] script suspects: {suspects}")
    return 1 if failed else 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Localization parity and quality audit")
    parser.add_argument(
        "--repo-root",
        type=Path,
        default=Path(__file__).resolve().parents[1],
        help="Repository root path",
    )
    args = parser.parse_args()

    ios_path = args.repo_root / "DiveHub" / "Services" / "LocalizationService.swift"
    android_res = args.repo_root / "DiveHubAndroid" / "app" / "src" / "main" / "res"

    ios_rc = audit_ios(ios_path)
    android_rc = audit_android(android_res)
    if ios_rc or android_rc:
        print("\nLocalization audit FAILED")
        return 1
    print("\nLocalization audit OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
