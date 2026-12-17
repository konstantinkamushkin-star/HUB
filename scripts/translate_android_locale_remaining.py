#!/usr/bin/env python3
from __future__ import annotations

import argparse
import re
from pathlib import Path

from deep_translator import GoogleTranslator


LINE_RE = re.compile(r'^(\s*)<string name="([^"]+)"([^>]*)>(.*)</string>\s*$')
TOKEN_RE = re.compile(r"%\d+\$[sd]|%\d+\.\d+f|%\d*d|%\d*s|\{[A-Za-z0-9_]+\}|\\n")

LANG_TARGET = {
    "ru": "russian",
    "es": "spanish",
    "de": "german",
    "fr": "french",
    "zh": "chinese (simplified)",
    "ar": "arabic",
}


def contains_script(locale: str, text: str) -> bool:
    if locale == "ru":
        return bool(re.search(r"[А-Яа-яЁё]", text))
    if locale == "zh":
        return bool(re.search(r"[\u4e00-\u9fff]", text))
    if locale == "ar":
        return bool(re.search(r"[\u0600-\u06FF]", text))
    return False


def should_translate(locale: str, attrs: str, value: str) -> bool:
    if 'translatable="false"' in attrs:
        return False
    if not re.search(r"[A-Za-z]", value):
        return False
    if value.startswith("http://") or value.startswith("https://"):
        return False
    if "@" in value and "." in value:
        return False
    if re.fullmatch(r"[A-Za-z0-9._:/?&=%+\\-]+", value):
        return False
    if locale in ("ru", "zh", "ar"):
        if not contains_script(locale, value):
            return True
        # Mixed-script line: translate if it still contains several English words.
        latin_words = re.findall(r"[A-Za-z]{3,}", value)
        allow = {"ios", "api", "pro", "url", "ai", "google", "apple", "divehub"}
        strong_words = [w for w in latin_words if w.lower() not in allow]
        return len(strong_words) >= 2
    # For latin locales, translate only clearly English-like phrases.
    return bool(
        re.search(
            r"\b(the|and|open|save|edit|loading|error|help|profile|settings|notification|language|appearance|units|book|trip|dive|search|add|remove|create|confirm|cancel)\b",
            value.lower(),
        )
    )


def protect_tokens(text: str) -> tuple[str, dict[str, str]]:
    out = text
    mapping: dict[str, str] = {}
    for i, token in enumerate(TOKEN_RE.findall(text)):
        marker = f"__TOK{i}__"
        mapping[marker] = token
        out = out.replace(token, marker, 1)
    return out, mapping


def restore_tokens(text: str, mapping: dict[str, str]) -> str:
    out = text
    for marker, token in mapping.items():
        out = out.replace(marker, token)
    return out


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--locale", required=True, choices=LANG_TARGET.keys())
    parser.add_argument("--max", type=int, default=200)
    args = parser.parse_args()

    file_path = (
        Path(__file__).resolve().parents[1]
        / "DiveHubAndroid"
        / "app"
        / "src"
        / "main"
        / "res"
        / f"values-{args.locale}"
        / "strings.xml"
    )
    lines = file_path.read_text(encoding="utf-8").splitlines()

    candidates: list[tuple[int, str, str, str, str, str, dict[str, str]]] = []
    for idx, line in enumerate(lines):
        m = LINE_RE.match(line)
        if not m:
            continue
        indent, key, attrs, value = m.groups()
        if should_translate(args.locale, attrs, value):
            src, mapping = protect_tokens(value)
            candidates.append((idx, indent, key, attrs, value, src, mapping))
        if len(candidates) >= args.max:
            break

    if not candidates:
        print(f"{args.locale}: no candidates")
        return 0

    unique = []
    seen = set()
    for _, _, _, _, _, src, _ in candidates:
        if src not in seen:
            seen.add(src)
            unique.append(src)

    translator = GoogleTranslator(source="english", target=LANG_TARGET[args.locale])
    cache: dict[str, str] = {}
    batch_size = 15
    for i in range(0, len(unique), batch_size):
        batch = unique[i : i + batch_size]
        try:
            translated = translator.translate_batch(batch)
        except Exception:
            translated = [translator.translate(x) or x for x in batch]
        for src, dst in zip(batch, translated):
            cache[src] = dst or src

    updated = 0
    for idx, indent, key, attrs, old_value, src, mapping in candidates:
        new_value = restore_tokens(cache.get(src, src), mapping)
        if new_value != old_value:
            lines[idx] = f'{indent}<string name="{key}"{attrs}>{new_value}</string>'
            updated += 1

    file_path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"{args.locale}: updated {updated} of {len(candidates)} candidates")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
