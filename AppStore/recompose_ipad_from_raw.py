#!/usr/bin/env python3
"""Пересобрать iPad marketing PNG из raw-скринов."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "AppStore"))

from generate_ipad_13_appstore_screenshots import (  # noqa: E402
    IPAD_FRAME,
    OUT_H,
    OUT_W,
    SHOTS,
)
from marketing_compose import decorate_png  # noqa: E402

RAW = REPO / "AppStore" / "screenshots-raw-ipad13"
OUT = REPO / "AppStore" / "ipad-13-inch-appstore-in-use"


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
            frame_config_path=IPAD_FRAME,
        )
        print(f"✓ {out.name}")

    for tablet_dir in (
        REPO / "AppStore" / "play-upload-tablet-10in",
        REPO / "AppStore" / "play-upload-tablet-7in",
    ):
        tablet_dir.mkdir(parents=True, exist_ok=True)
        for png in OUT.glob("*.png"):
            shutil.copy2(png, tablet_dir / png.name)


if __name__ == "__main__":
    main()
