#!/usr/bin/env python3
"""
Автоматические скриншоты 2064×2752 для App Store (iPad Pro 13") с премиум-композицией.

Только экраны «приложение в работе» (без логина и сплэша).

Запуск:
  python3 AppStore/generate_ipad_13_appstore_screenshots.py
"""
from __future__ import annotations

import os
import shutil
import subprocess
import sys
import time
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
BUNDLE = "Dive-Hub.ru"
DERIVED = os.environ.get("DERIVED", "/tmp/DiveHubIpad13Screenshots")
DEVICE = os.environ.get("DEVICE", "iPad Pro 13-inch (M5)")
OUT_W, OUT_H = 2064, 2752
IPAD_FRAME = REPO / "AppStore" / "assets" / "device" / "device-frame-ipad.json"

Shot = tuple[str, dict[str, str], float, str, str, str, str]
SHOTS: list[Shot] = [
    (
        "01-explore-map",
        {
            "DH_APPSTORE_SCREENSHOTS": "1",
            "DH_APPSTORE_INITIAL_TAB": "0",
            "DH_APPSTORE_EXPLORE_MAP": "1",
        },
        5.5,
        "Карта дайв-сайтов по всему миру",
        "",
        "ocean-hero",
        "windy",
    ),
    (
        "02-explore-list",
        {"DH_APPSTORE_SCREENSHOTS": "1", "DH_APPSTORE_INITIAL_TAB": "0"},
        4.0,
        "Ищите сайты, центры и магазины",
        "",
        "coral-reef",
        "windy",
    ),
    (
        "03-logbook",
        {"DH_APPSTORE_SCREENSHOTS": "1", "DH_APPSTORE_INITIAL_TAB": "2"},
        3.0,
        "Электронный логбук погружений",
        "",
        "diver-depth",
        "windy",
    ),
    (
        "04-feed",
        {"DH_APPSTORE_SCREENSHOTS": "1", "DH_APPSTORE_INITIAL_TAB": "1"},
        3.5,
        "Лента дайв-сообщества",
        "",
        "underwater-wide",
        "windy",
    ),
    (
        "05-social",
        {"DH_APPSTORE_SCREENSHOTS": "1", "DH_APPSTORE_INITIAL_TAB": "3"},
        3.0,
        "Друзья и клубы дайверов",
        "",
        "coral-reef",
        "windy",
    ),
    (
        "06-photo-editor",
        {
            "DH_APPSTORE_SCREENSHOTS": "1",
            "DH_APPSTORE_INITIAL_TAB": "5",
            "DH_APPSTORE_OPEN_DIVE_EDITOR": "1",
        },
        4.5,
        "Яркие подводные фото",
        "",
        "underwater-wide",
        "windy",
    ),
    (
        "07-profile",
        {"DH_APPSTORE_SCREENSHOTS": "1", "DH_APPSTORE_INITIAL_TAB": "6"},
        3.0,
        "Профиль и достижения",
        "",
        "ocean-hero",
        "windy",
    ),
    (
        "08-chat",
        {"DH_APPSTORE_SCREENSHOTS": "1", "DH_APPSTORE_INITIAL_TAB": "4"},
        3.0,
        "Сообщения",
        "",
        "coastline",
        "windy",
    ),
]


def run(cmd: list[str], **kwargs) -> None:
    subprocess.run(cmd, check=True, **kwargs)


def simctl_boot() -> None:
    r = subprocess.run(
        ["xcrun", "simctl", "boot", DEVICE], capture_output=True, text=True
    )
    if r.returncode != 0 and "Booted" not in (r.stderr or ""):
        pass
    subprocess.run(["open", "-a", "Simulator"], check=False)


def build() -> Path:
    run(
        [
            "xcodebuild",
            "-project",
            str(REPO / "DiveHub.xcodeproj"),
            "-scheme",
            "DiveHub",
            "-destination",
            f"platform=iOS Simulator,name={DEVICE}",
            "-derivedDataPath",
            DERIVED,
            "build",
            "-quiet",
        ],
        cwd=str(REPO),
    )
    app = Path(DERIVED) / "Build/Products/Debug-iphonesimulator/DiveHub.app"
    if not app.is_dir():
        print(f"Не найден {app}", file=sys.stderr)
        sys.exit(1)
    return app


def install(app: Path) -> None:
    run(["xcrun", "simctl", "install", "booted", str(app)])


def terminate() -> None:
    subprocess.run(
        ["xcrun", "simctl", "terminate", "booted", BUNDLE],
        capture_output=True,
    )


def launch(env_child: dict[str, str]) -> None:
    environ = os.environ.copy()
    for k, v in env_child.items():
        environ[f"SIMCTL_CHILD_{k}"] = v
    run(["xcrun", "simctl", "launch", "booted", BUNDLE], env=environ)


def capture_raw(path: Path) -> None:
    run(["xcrun", "simctl", "io", "booted", "screenshot", str(path)])


def main() -> None:
    sys.path.insert(0, str(REPO / "AppStore"))
    from marketing_compose import decorate_png  # noqa: E402

    out_dir = REPO / "AppStore" / "ipad-13-inch-appstore-in-use"
    raw_dir = REPO / "AppStore" / "screenshots-raw-ipad13"
    shutil.rmtree(raw_dir, ignore_errors=True)
    out_dir.mkdir(parents=True, exist_ok=True)
    raw_dir.mkdir(parents=True, exist_ok=True)

    print("==> Загрузка симулятора iPad 13\"…")
    simctl_boot()
    print("==> Сборка DiveHub (DEBUG)…")
    app = build()
    print("==> Установка…")
    install(app)

    for key, env, sleep_s, title, subtitle, bg_key, layout in SHOTS:
        print(f"—— {key}…")
        terminate()
        launch(env)
        if sleep_s > 0:
            time.sleep(sleep_s)
        raw = raw_dir / f"{key}.png"
        capture_raw(raw)
        outp = out_dir / f"{key}-{OUT_W}x{OUT_H}-ru.png"
        decorate_png(
            raw,
            outp,
            title,
            subtitle,
            out_w=OUT_W,
            out_h=OUT_H,
            background_key=bg_key,
            layout=layout,
            frame_config_path=IPAD_FRAME,
        )
        print(f"    ✓ {outp.name}")

    # Google Play tablet slots (same assets, renamed dimensions in filename)
    for tablet_dir in (
        REPO / "AppStore" / "play-upload-tablet-10in",
        REPO / "AppStore" / "play-upload-tablet-7in",
    ):
        tablet_dir.mkdir(parents=True, exist_ok=True)
        for png in out_dir.glob("*.png"):
            shutil.copy2(png, tablet_dir / png.name)

    print(f"\nГотово:\n  {out_dir}")


if __name__ == "__main__":
    main()
