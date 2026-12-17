#!/usr/bin/env python3
from __future__ import annotations

import re
from dataclasses import dataclass
from pathlib import Path


LANG_ORDER = ("en", "ru", "es", "de", "fr", "zh", "ar")
HEADER_RE = re.compile(r"^(\s*)let\s+([a-z]{2})([A-Za-z0-9_]+)\s*:\s*\[String:\s*String\]\s*=\s*\[$")
ENTRY_RE = re.compile(r'^(\s*)"([^"]+)"\s*:\s*"(.*)"\s*,?\s*$')


@dataclass
class Block:
    start: int
    end: int
    indent: str
    lang: str
    suffix: str
    lines: list[str]

    def keys(self) -> set[str]:
        out: set[str] = set()
        for line in self.lines:
            m = ENTRY_RE.match(line)
            if m:
                out.add(m.group(2))
        return out

    def entries_by_key(self) -> dict[str, str]:
        out: dict[str, str] = {}
        for line in self.lines:
            m = ENTRY_RE.match(line)
            if m:
                out[m.group(2)] = m.group(3)
        return out


def parse_blocks(lines: list[str]) -> list[Block]:
    blocks: list[Block] = []
    i = 0
    while i < len(lines):
        h = HEADER_RE.match(lines[i])
        if not h:
            i += 1
            continue
        indent, lang, suffix = h.group(1), h.group(2), h.group(3)
        start = i
        i += 1
        body_start = i
        while i < len(lines) and lines[i].strip() != "]":
            i += 1
        end = i
        blocks.append(
            Block(
                start=start,
                end=end,
                indent=indent,
                lang=lang,
                suffix=suffix,
                lines=lines[body_start:end],
            )
        )
        i += 1
    return blocks


def sync_file(path: Path) -> int:
    lines = path.read_text(encoding="utf-8").splitlines()
    blocks = parse_blocks(lines)
    by_suffix: dict[str, dict[str, Block]] = {}
    for b in blocks:
        by_suffix.setdefault(b.suffix, {})[b.lang] = b

    updates: list[tuple[int, int, list[str]]] = []
    patched = 0
    for suffix, lang_map in by_suffix.items():
        en = lang_map.get("en")
        if not en:
            continue
        en_values = en.entries_by_key()
        en_keys = set(en_values)
        for lang in LANG_ORDER:
            if lang == "en" or lang not in lang_map:
                continue
            block = lang_map[lang]
            current_keys = block.keys()
            missing = sorted(en_keys - current_keys)
            if not missing:
                continue
            patched += len(missing)
            body = list(block.lines)
            if body:
                last = body[-1]
                if ENTRY_RE.match(last) and not last.rstrip().endswith(","):
                    body[-1] = f"{last},"
            entry_indent = None
            for ln in body:
                m = ENTRY_RE.match(ln)
                if m:
                    entry_indent = m.group(1)
                    break
            if entry_indent is None:
                entry_indent = f"{block.indent}    "
            for key in missing:
                en_val = en_values[key]
                body.append(f'{entry_indent}"{key}": "{en_val}",')
            if body:
                body[-1] = body[-1].rstrip(",")
            updates.append((block.start + 1, block.end, body))

    if not updates:
        print("No missing iOS keys found.")
        return 0

    for start, end, new_body in sorted(updates, key=lambda x: x[0], reverse=True):
        lines[start:end] = new_body
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Patched iOS missing keys: {patched}")
    return patched


def main() -> int:
    repo = Path(__file__).resolve().parents[1]
    loc_path = repo / "DiveHub" / "Services" / "LocalizationService.swift"
    sync_file(loc_path)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
