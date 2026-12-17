#!/usr/bin/env python3
"""Copy iPhone marketing PNGs into Google Play phone upload folder."""
from __future__ import annotations

import shutil
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
SRC = REPO / "AppStore" / "iphone-6_5-marketing-ru"
DST = REPO / "AppStore" / "play-upload-android-phone"


def main() -> None:
    if not SRC.is_dir():
        raise SystemExit(f"Missing {SRC} — run generate_appstore_screenshots.py first")
    DST.mkdir(parents=True, exist_ok=True)
    for png in SRC.glob("*.png"):
        shutil.copy2(png, DST / png.name)
    print(f"Copied {len(list(SRC.glob('*.png')))} files → {DST}")


if __name__ == "__main__":
    main()
