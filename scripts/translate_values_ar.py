#!/usr/bin/env python3
from __future__ import annotations

import re
from pathlib import Path

from deep_translator import GoogleTranslator


LINE_RE = re.compile(r'^(\s*)<string name="([^"]+)"([^>]*)>(.*)</string>\s*$')
TOKEN_RE = re.compile(r"%\d+\$[sd]|%\d*d|%\d*s|\{[A-Za-z0-9_]+\}|\\n")


def should_skip(value: str, attrs: str) -> bool:
    v = value.strip()
    if 'translatable="false"' in attrs:
        return True
    if not re.search(r"[A-Za-z]", v):
        return True
    if re.search(r"[\u0600-\u06FF]", v):
        return True
    if v.startswith("http://") or v.startswith("https://"):
        return True
    if "@" in v and "." in v:
        return True
    if re.fullmatch(r"[A-Za-z0-9._:/?&=%+\\-]+", v):
        return True
    return False


def protect_tokens(text: str) -> tuple[str, dict[str, str]]:
    mapping: dict[str, str] = {}
    out = text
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
    path = Path(__file__).resolve().parents[1] / "DiveHubAndroid" / "app" / "src" / "main" / "res" / "values-ar" / "strings.xml"
    lines = path.read_text(encoding="utf-8").splitlines()
    tr = GoogleTranslator(source="en", target="ar")

    work: list[tuple[int, str, str, str, str, str, dict[str, str]]] = []
    skipped = 0
    for idx, line in enumerate(lines):
        m = LINE_RE.match(line)
        if not m:
            continue
        indent, key, attrs, value = m.groups()
        if should_skip(value, attrs):
            skipped += 1
            continue
        src, mapping = protect_tokens(value)
        work.append((idx, indent, key, attrs, value, src, mapping))

    cache: dict[str, str] = {}
    unique = []
    seen = set()
    for _, _, _, _, _, src, _ in work:
        if src not in seen:
            seen.add(src)
            unique.append(src)

    batch_size = 20
    for i in range(0, len(unique), batch_size):
        batch = unique[i : i + batch_size]
        try:
            translated_batch = tr.translate_batch(batch)
        except Exception:
            translated_batch = []
            for item in batch:
                try:
                    translated_batch.append(tr.translate(item))
                except Exception:
                    translated_batch.append(item)
        for src, translated in zip(batch, translated_batch):
            cache[src] = translated or src

    changed = 0
    out = list(lines)
    for idx, indent, key, attrs, value, src, mapping in work:
        translated = cache.get(src, src)
        translated = restore_tokens(translated, mapping)
        if translated != value:
            out[idx] = f'{indent}<string name="{key}"{attrs}>{translated}</string>'
            changed += 1
    path.write_text("\n".join(out) + "\n", encoding="utf-8")
    print(f"Translated: {changed}, skipped: {skipped}, candidates: {len(work)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
