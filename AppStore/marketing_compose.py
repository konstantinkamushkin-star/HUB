"""
App Store screenshot composition — стиль Windy:
  • фото-фон на весь кадр
  • наклонённый iPhone с UI внутри
  • крупный заголовок снизу
"""
from __future__ import annotations

import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ASSETS = Path(__file__).resolve().parent / "assets"
BACKGROUNDS = ASSETS / "backgrounds"
DEVICE_JSON = ASSETS / "device" / "device-frame.json"

BRAND_RGB = (0, 128, 204)


def _font(size: int, bold: bool = True) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    candidates = (
        [
            "/System/Library/Fonts/SFNS.ttf",
            "/System/Library/Fonts/Supplemental/Arial Bold.ttf",
            "/System/Library/Fonts/Supplemental/Arial Unicode.ttf",
            "/Library/Fonts/Arial.ttf",
        ]
        if bold
        else [
            "/System/Library/Fonts/Supplemental/Arial.ttf",
            "/System/Library/Fonts/Supplemental/Arial Unicode.ttf",
        ]
    )
    for fp in candidates:
        p = Path(fp)
        if p.is_file():
            try:
                return ImageFont.truetype(str(p), size=size)
            except OSError:
                continue
    return ImageFont.load_default()


def _load_frame_config(path: Path | None) -> dict:
    cfg_path = path or DEVICE_JSON
    if cfg_path.is_file():
        return json.loads(cfg_path.read_text(encoding="utf-8"))
    return {
        "phoneWidth": 960,
        "phoneHeight": 1960,
        "screenInsetX": 42,
        "screenInsetY": 42,
        "screenCornerRadius": 55,
        "bezelColor": [14, 16, 20],
        "placement": {
            "centerX": 0.50,
            "centerY": 0.40,
            "scale": 0.88,
            "rotationDeg": -14,
        },
        "headline": {"padBottom": 96, "padX": 52, "titleSize": 76},
    }


def _wrap_text(draw: ImageDraw.ImageDraw, text: str, font: ImageFont.ImageFont, max_w: int) -> list[str]:
    words = text.replace("\n", " ").split()
    if not words:
        return []
    lines: list[str] = []
    cur: list[str] = []
    for w in words:
        trial = (" ".join(cur + [w])).strip()
        if draw.textlength(trial, font=font) <= max_w or not cur:
            cur.append(w)
        else:
            lines.append(" ".join(cur))
            cur = [w]
    if cur:
        lines.append(" ".join(cur))
    return lines


def _cover_background(
    path: Path | None,
    out_w: int,
    out_h: int,
    *,
    solid: tuple[int, int, int] | None = None,
    darken: float = 0.22,
) -> Image.Image:
    if solid is not None:
        base = Image.new("RGB", (out_w, out_h), solid)
    elif path and path.is_file():
        src = Image.open(path).convert("RGB")
        sw, sh = src.size
        scale = max(out_w / sw, out_h / sh)
        nw, nh = int(sw * scale), int(sh * scale)
        src = src.resize((nw, nh), Image.Resampling.LANCZOS)
        left = (nw - out_w) // 2
        top = (nh - out_h) // 2
        base = src.crop((left, top, left + out_w, top + out_h))
    else:
        base = Image.new("RGB", (out_w, out_h), BRAND_RGB)

    if darken > 0:
        overlay = Image.new("RGBA", (out_w, out_h), (0, 0, 0, int(255 * darken)))
        base = Image.alpha_composite(base.convert("RGBA"), overlay)
    return base.convert("RGBA")


def _bottom_text_scrim(w: int, h: int, *, frac: float = 0.32) -> Image.Image:
    """Затемнение снизу под заголовок (как Windy)."""
    bar_h = int(h * frac)
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = layer.load()
    for y in range(bar_h):
        t = (y / max(bar_h - 1, 1)) ** 1.1
        a = int(200 * t)
        yy = h - bar_h + y
        for x in range(w):
            px[x, yy] = (0, 0, 0, a)
    return layer


def _rounded_mask(size: tuple[int, int], radius: int) -> Image.Image:
    w, h = size
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, w - 1, h - 1), radius=radius, fill=255)
    return mask


def _build_phone_frame(cfg: dict, screen_img: Image.Image) -> Image.Image:
    pw = int(cfg["phoneWidth"])
    ph = int(cfg["phoneHeight"])
    inset_x = int(cfg["screenInsetX"])
    inset_y = int(cfg["screenInsetY"])
    radius = int(cfg["screenCornerRadius"])
    bezel = tuple(cfg.get("bezelColor", [14, 16, 20]))

    sw = pw - inset_x * 2
    sh = ph - inset_y * 2
    screen = screen_img.resize((sw, sh), Image.Resampling.LANCZOS)
    screen_mask = _rounded_mask((sw, sh), radius)

    frame = Image.new("RGBA", (pw, ph), (0, 0, 0, 0))
    draw = ImageDraw.Draw(frame)
    draw.rounded_rectangle((0, 0, pw - 1, ph - 1), radius=radius + 16, fill=(*bezel, 255))

    island_w = int(sw * 0.34)
    island_h = max(int(sh * 0.026), 10)
    ix = (pw - island_w) // 2
    iy = inset_y + int(sh * 0.01)
    draw.rounded_rectangle(
        (ix, iy, ix + island_w, iy + island_h),
        radius=island_h // 2,
        fill=(0, 0, 0, 255),
    )

    frame.paste(screen.convert("RGBA"), (inset_x, inset_y), screen_mask)
    return frame


def _phone_shadow(w: int, h: int) -> Image.Image:
    sh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(sh)
    draw.ellipse((w * 0.08, h * 0.55, w * 0.92, h * 0.92), fill=(0, 0, 0, 110))
    return sh.filter(ImageFilter.GaussianBlur(radius=max(w // 18, 12)))


def _compose_windy(
    raw_screenshot: Image.Image,
    *,
    out_w: int,
    out_h: int,
    title: str,
    background_key: str,
    frame_config_path: Path | None,
) -> Image.Image:
    cfg = _load_frame_config(frame_config_path)
    placement = cfg.get("placement", {})
    headline = cfg.get("headline", {})
    font_scale = out_w / 1284.0

    if background_key == "brand":
        base = _cover_background(None, out_w, out_h, solid=BRAND_RGB, darken=0.08)
    else:
        bg_path = BACKGROUNDS / f"{background_key}.jpg"
        if not bg_path.is_file():
            bg_path = BACKGROUNDS / "ocean-hero.jpg"
        base = _cover_background(bg_path, out_w, out_h, darken=0.20)

    raw = raw_screenshot.convert("RGBA")
    if raw.size != (out_w, out_h):
        raw = raw.resize((out_w, out_h), Image.Resampling.LANCZOS)

    phone = _build_phone_frame(cfg, raw)
    rot = float(placement.get("rotationDeg", -14))
    phone = phone.rotate(rot, resample=Image.Resampling.BICUBIC, expand=True)

    scale = float(placement.get("scale", 0.88))
    pw, ph = phone.size
    phone = phone.resize((int(pw * scale), int(ph * scale)), Image.Resampling.LANCZOS)
    pw, ph = phone.size

    cx = int(out_w * float(placement.get("centerX", 0.50)))
    cy = int(out_h * float(placement.get("centerY", 0.40)))
    x = cx - pw // 2
    y = cy - ph // 2

    shadow = _phone_shadow(pw, ph)
    base.paste(shadow, (x + int(pw * 0.04), y + int(ph * 0.02)), shadow)
    base.paste(phone, (x, y), phone)

    base = Image.alpha_composite(base, _bottom_text_scrim(out_w, out_h))

    pad_x = int(headline.get("padX", 52) * font_scale)
    pad_bottom = int(headline.get("padBottom", 96) * font_scale)
    title_size = int(headline.get("titleSize", 76) * font_scale)
    line_h = int(title_size * 1.08)

    draw = ImageDraw.Draw(base)
    f_title = _font(title_size, bold=True)
    max_w = out_w - pad_x * 2
    lines: list[str] = []
    for block in title.split("\n"):
        lines.extend(_wrap_text(draw, block.strip(), f_title, max_w))
    lines = lines[:3]

    block_h = len(lines) * line_h
    y_text = out_h - pad_bottom - block_h
    for line in lines:
        draw.text((pad_x, y_text), line, font=f_title, fill=(255, 255, 255, 255))
        y_text += line_h

    return base.convert("RGB")


def _compose_full_bleed(
    raw_screenshot: Image.Image,
    *,
    out_w: int,
    out_h: int,
    title: str,
    subtitle: str | None,
) -> Image.Image:
    """Fallback: скрин на весь кадр + текст сверху."""
    font_scale = out_w / 1284.0
    base = raw_screenshot.convert("RGBA").resize((out_w, out_h), Image.Resampling.LANCZOS)

    bar_h = int(out_h * 0.36)
    scrim = Image.new("RGBA", (out_w, out_h), (0, 0, 0, 0))
    px = scrim.load()
    for y in range(bar_h):
        t = (1.0 - y / max(bar_h - 1, 1)) ** 0.85
        a = int(215 * t)
        for x in range(out_w):
            px[x, y] = (6, 52, 108, a)
    base = Image.alpha_composite(base, scrim)

    pad_x = int(52 * font_scale)
    title_size = int(68 * font_scale)
    draw = ImageDraw.Draw(base)
    f_title = _font(title_size, bold=True)
    y = int(96 * font_scale)
    for block in title.split("\n"):
        for line in _wrap_text(draw, block.strip(), f_title, out_w - pad_x * 2):
            draw.text((pad_x, y), line, font=f_title, fill=(255, 255, 255, 255))
            y += int(78 * font_scale)

    return base.convert("RGB")


def compose_marketing_frame(
    raw_screenshot: Image.Image,
    *,
    out_w: int,
    out_h: int,
    title: str,
    subtitle: str | None = None,
    background_key: str = "ocean-hero",
    layout: str = "windy",
    frame_config_path: Path | None = None,
) -> Image.Image:
    if layout == "full_bleed":
        return _compose_full_bleed(
            raw_screenshot, out_w=out_w, out_h=out_h, title=title, subtitle=subtitle
        )
    if layout == "splash_brand":
        return _compose_windy(
            raw_screenshot,
            out_w=out_w,
            out_h=out_h,
            title=title,
            background_key="brand",
            frame_config_path=frame_config_path,
        )
    return _compose_windy(
        raw_screenshot,
        out_w=out_w,
        out_h=out_h,
        title=title,
        background_key=background_key or "ocean-hero",
        frame_config_path=frame_config_path,
    )


def decorate_png(
    raw_path: Path,
    out_path: Path,
    title: str,
    subtitle: str | None,
    *,
    out_w: int = 1284,
    out_h: int = 2778,
    background_key: str = "ocean-hero",
    layout: str = "windy",
    frame_config_path: Path | None = None,
) -> None:
    raw = Image.open(raw_path)
    composed = compose_marketing_frame(
        raw,
        out_w=out_w,
        out_h=out_h,
        title=title,
        subtitle=subtitle,
        background_key=background_key,
        layout=layout,
        frame_config_path=frame_config_path,
    )
    out_path.parent.mkdir(parents=True, exist_ok=True)
    composed.save(out_path, format="PNG", optimize=True)
