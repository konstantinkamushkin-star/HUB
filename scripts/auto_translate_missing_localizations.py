#!/usr/bin/env python3
from __future__ import annotations

import re
from pathlib import Path

from deep_translator import GoogleTranslator


TARGET_LANGS = {
    "ru": "russian",
    "es": "spanish",
    "de": "german",
    "fr": "french",
    "zh": "chinese (simplified)",
    "ar": "arabic",
}

CRITICAL_PREFIXES = (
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

ANDROID_LINE_RE = re.compile(r'^(\s*)<string name="([^"]+)">(.*)</string>\s*$')
IOS_HEADER_RE = re.compile(r"^(\s*)let\s+([a-z]{2})([A-Za-z0-9_]+)\s*:\s*\[String:\s*String\]\s*=\s*\[$")
IOS_ENTRY_RE = re.compile(r'^(\s*)"([^"]+)"\s*:\s*"(.*)"\s*,?\s*$')
PLACEHOLDER_RE = re.compile(r"%\d+\$[sd]|%\d*d|%\d*s|\\\([^)]+\)")


def is_critical_key(key: str) -> bool:
    return key.startswith(CRITICAL_PREFIXES) or key.startswith("ui_")


def preserve_placeholders(source: str, translated: str) -> str:
    src = PLACEHOLDER_RE.findall(source)
    dst = PLACEHOLDER_RE.findall(translated)
    if src == dst:
        return translated
    out = translated
    for i, token in enumerate(dst):
        if i < len(src):
            out = out.replace(token, src[i], 1)
    return out


def build_translator(target_lang_name: str) -> GoogleTranslator:
    return GoogleTranslator(source="english", target=target_lang_name)


def translate_value(translator: GoogleTranslator, source: str) -> str:
    if not source.strip():
        return source
    translated = translator.translate(source)
    if not translated:
        return source
    return preserve_placeholders(source, translated)


def patch_android(repo: Path) -> int:
    res = repo / "DiveHubAndroid" / "app" / "src" / "main" / "res"
    base_file = res / "values" / "strings.xml"
    base_map: dict[str, str] = {}
    for line in base_file.read_text(encoding="utf-8").splitlines():
        m = ANDROID_LINE_RE.match(line)
        if m:
            base_map[m.group(2)] = m.group(3)

    updated = 0
    for lang, lang_name in TARGET_LANGS.items():
        tr = build_translator(lang_name)
        loc_file = res / f"values-{lang}" / "strings.xml"
        lines = loc_file.read_text(encoding="utf-8").splitlines()
        out: list[str] = []
        for line in lines:
            m = ANDROID_LINE_RE.match(line)
            if not m:
                out.append(line)
                continue
            indent, key, value = m.groups()
            en_value = base_map.get(key)
            if (
                en_value
                and value == en_value
                and is_critical_key(key)
                and re.search(r"[A-Za-z]", en_value)
            ):
                localized = translate_value(tr, en_value)
                out.append(f'{indent}<string name="{key}">{localized}</string>')
                updated += 1
            else:
                out.append(line)
        loc_file.write_text("\n".join(out) + "\n", encoding="utf-8")
    print(f"Android translated lines: {updated}")
    return updated


def patch_ios(repo: Path) -> int:
    path = repo / "DiveHub" / "Services" / "LocalizationService.swift"
    lines = path.read_text(encoding="utf-8").splitlines()
    translators = {lang: build_translator(name) for lang, name in TARGET_LANGS.items()}

    # First pass: collect english entries per table suffix.
    english: dict[str, dict[str, str]] = {}
    i = 0
    while i < len(lines):
        h = IOS_HEADER_RE.match(lines[i])
        if not h:
            i += 1
            continue
        _, lang, suffix = h.groups()
        i += 1
        entries: dict[str, str] = {}
        while i < len(lines) and lines[i].strip() != "]":
            m = IOS_ENTRY_RE.match(lines[i])
            if m:
                entries[m.group(2)] = m.group(3)
            i += 1
        if lang == "en":
            english[suffix] = entries
        i += 1

    updated = 0
    out = list(lines)
    i = 0
    while i < len(out):
        h = IOS_HEADER_RE.match(out[i])
        if not h:
            i += 1
            continue
        _, lang, suffix = h.groups()
        i += 1
        while i < len(out) and out[i].strip() != "]":
            m = IOS_ENTRY_RE.match(out[i])
            if m and lang in translators:
                indent, key, value = m.groups()
                en_value = english.get(suffix, {}).get(key)
                if (
                    en_value
                    and value == en_value
                    and is_critical_key(key)
                    and re.search(r"[A-Za-z]", en_value)
                ):
                    localized = translate_value(translators[lang], en_value)
                    comma = "," if out[i].rstrip().endswith(",") else ""
                    out[i] = f'{indent}"{key}": "{localized}"{comma}'
                    updated += 1
            i += 1
        i += 1

    path.write_text("\n".join(out) + "\n", encoding="utf-8")
    print(f"iOS translated lines: {updated}")
    return updated


def main() -> int:
    repo = Path(__file__).resolve().parents[1]
    a = patch_android(repo)
    b = patch_ios(repo)
    print(f"Total translated lines: {a + b}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
