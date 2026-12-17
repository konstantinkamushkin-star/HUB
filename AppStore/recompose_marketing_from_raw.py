#!/usr/bin/env python3
"""Пересобрать marketing PNG из уже снятых raw-скринов (без симулятора)."""
from __future__ import annotations

import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "AppStore"))

from generate_appstore_screenshots import OUT_H, OUT_W, SHOTS  # noqa: E402
from marketing_compose import decorate_png  # noqa: E402

RAW = REPO / "AppStore" / "screenshots-raw-batch"
OUT = REPO / "AppStore" / "iphone-6_5-marketing-ru"


def main() -> None:
    for key, _env, _sleep, title, subtitle, bg_key, layout in SHOTS:
        raw = RAW / f"{key}.png"
        if not raw.is_file():
            print(f"skip (no raw): {key}")
            continue
        out = OUT / f"{key}-{OUT_W}x{OUT_H}-ru.png"
        decorate_png(
            raw,
            out,
            title,
            subtitle,
            out_w=OUT_W,
            out_h=OUT_H,
            background_key=bg_key,
            layout=layout,
        )
        print(f"✓ {out.name}")


if __name__ == "__main__":
    main()
