#!/usr/bin/env python3
"""Warn when UI screens still use Material chrome patterns (iOS parity gate)."""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
UI_ROOT = ROOT / "app/src/main/java/com/divehub/app/ui"

# Full visual parity: diver + partner/admin/inventory + auth/booking/editor.
SCAN_DIRS = [
    UI_ROOT / "explore",
    UI_ROOT / "feed",
    UI_ROOT / "logbook",
    UI_ROOT / "social",
    UI_ROOT / "chat",
    UI_ROOT / "profile",
    UI_ROOT / "main",
    UI_ROOT / "trips",
    UI_ROOT / "map",
    UI_ROOT / "auth",
    UI_ROOT / "booking",
    UI_ROOT / "diveeditor",
    UI_ROOT / "inventory",
    UI_ROOT / "admin",
    UI_ROOT / "partner",
    UI_ROOT / "centers",
    UI_ROOT / "shops",
    UI_ROOT / "onboarding",
    UI_ROOT / "splash",
    UI_ROOT / "components",
    UI_ROOT / "notifications",
    UI_ROOT / "statistics",
    UI_ROOT / "achievements",
    UI_ROOT / "search",
    UI_ROOT / "help",
]

PATTERNS = {
    "TopAppBar": re.compile(r"\bTopAppBar\b"),
    "CenterAlignedTopAppBar": re.compile(r"\bCenterAlignedTopAppBar\b"),
    "FloatingActionButton": re.compile(r"\bFloatingActionButton\b"),
    "AssistChip": re.compile(r"\bAssistChip\b"),
    "FilterChip": re.compile(r"\bFilterChip\b"),
    "OutlinedButton": re.compile(r"\bOutlinedButton\b"),
    "ElevatedCard": re.compile(r"cardElevation\(defaultElevation = [1-9]"),
}

# Docs / comments mentioning Material names are fine when not used as code.
# Allowlist files that intentionally keep Material chrome (none by default).
ALLOWLIST: set[str] = set()

# Comment-only mentions of banned tokens (e.g. "replaces Material TopAppBar").
COMMENT_OK = re.compile(r"^\s*(//|/\*|\*|/\*\*)")


def line_is_code(line: str) -> bool:
    stripped = line.lstrip()
    return not (
        stripped.startswith("//")
        or stripped.startswith("*")
        or stripped.startswith("/*")
        or stripped.startswith("/**")
    )


def main() -> int:
    violations: list[str] = []
    for d in SCAN_DIRS:
        if not d.is_dir():
            continue
        for path in sorted(d.rglob("*.kt")):
            if path.name in ALLOWLIST:
                continue
            text = path.read_text(encoding="utf-8")
            lines = text.splitlines()
            for name, pat in PATTERNS.items():
                for i, line in enumerate(lines, start=1):
                    if not line_is_code(line):
                        continue
                    if pat.search(line):
                        rel = path.relative_to(ROOT)
                        violations.append(f"{rel}:{i}: {name}")

    if violations:
        print("iOS chrome check FAILED (Material patterns still present):\n")
        for v in violations:
            print(f"  - {v}")
        return 1

    print("iOS chrome check passed (no Material chrome patterns in scanned UI dirs).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
