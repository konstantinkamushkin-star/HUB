#!/usr/bin/env python3
"""Mirror dive-center logos onto api.dive-hub.ru HTTPS media storage.

Usage (on VPS, from repo root or backend/):
  python3 scripts/enrich_dive_center_logos.py \\
    --dsn 'postgresql://postgres:PASS@127.0.0.1:5433/divehub' \\
    --uploads /var/lib/docker/volumes/backend_divehub_uploads/_data/media \\
    --public-base https://api.dive-hub.ru

Skips centers that already have dive-hub.ru media URLs unless --force.
"""

from __future__ import annotations

import argparse
import io
import os
import re
import sys
import uuid
from typing import Iterable, List, Optional, Tuple
from urllib.error import HTTPError, URLError
from urllib.parse import urljoin, urlparse
from urllib.request import Request, urlopen

try:
    import psycopg2
except ImportError:
    psycopg2 = None  # type: ignore

try:
    from PIL import Image
except ImportError:
    Image = None  # type: ignore

UA = "Mozilla/5.0 DiveHubLogoEnrich/1.0"
TIMEOUT = 12


def is_svg(url: str) -> bool:
    return url.lower().split("?", 1)[0].endswith(".svg")


def is_junk_tracker(url: str) -> bool:
    lower = url.lower()
    return any(
        x in lower
        for x in (
            "counter.yadro",
            "mc.yandex",
            "google-analytics",
            "googletagmanager",
            "facebook.com/tr",
            "top-fwz1.mail.ru",
            "/pixel",
            "1x1.",
        )
    )


def logo_score(url: str) -> int:
    lower = url.lower()
    score = 0
    if is_junk_tracker(lower):
        return -200
    if "encrypted-tbn" in lower or "googleusercontent.com" in lower:
        score += 40
    if any(k in lower for k in ("logo", "icon", "brand", "emblem", "group_", "favicon", "club-logo")):
        score += 24
    # Prefer raster for server-side mirror (Pillow can't open SVG).
    if is_svg(lower):
        score -= 40
    elif lower.endswith((".png", ".webp", ".gif")):
        score += 6
    elif lower.endswith((".jpg", ".jpeg")):
        score += 4
    if "apple-touch" in lower:
        score += 20
    if any(
        x in lower
        for x in ("google.com/s2/favicons", "gstatic.com/faviconv2", "duckduckgo.com/ip3/")
    ):
        score -= 100
    if "product" in lower or "kupit" in lower or "/resources/" in lower:
        score -= 18
    if "/wp-content/uploads/" in lower and "logo" not in lower:
        score -= 14
    if "img_" in lower or "-300x" in lower or "gallery/" in lower:
        score -= 10
    if "pool" in lower or "banner" in lower or "hero" in lower:
        score -= 8
    return score


def http_get(url: str, max_bytes: int = 2_000_000) -> Tuple[bytes, str]:
    req = Request(url, headers={"User-Agent": UA})
    with urlopen(req, timeout=TIMEOUT) as resp:
        data = resp.read(max_bytes)
        ctype = (resp.headers.get("Content-Type") or "").split(";")[0].strip().lower()
        return data, ctype


def looks_like_image(url: str) -> bool:
    lower = url.lower()
    if any(
        x in lower
        for x in ("google.com/s2/favicons", "gstatic.com/faviconv2", "duckduckgo.com/ip3/")
    ):
        return False
    try:
        req = Request(url, method="HEAD", headers={"User-Agent": UA})
        with urlopen(req, timeout=TIMEOUT) as resp:
            code = getattr(resp, "status", 200)
            if 200 <= code < 300:
                ctype = (resp.headers.get("Content-Type") or "").lower()
                if "image" in ctype or "svg" in ctype:
                    return True
                if lower.endswith((".png", ".jpg", ".jpeg", ".webp", ".gif", ".ico", ".svg")):
                    return True
    except Exception:
        pass
    if any(k in lower for k in ("favicon", "logo")) or lower.endswith((".ico", ".gif")):
        try:
            data, ctype = http_get(url, max_bytes=256)
            return bool(data) and ("image" in ctype or len(data) > 16)
        except Exception:
            return False
    return False


def scrape_website(website: Optional[str]) -> List[str]:
    if not website:
        return []
    raw = website.strip()
    if not raw:
        return []
    if not raw.lower().startswith("http"):
        raw = "https://" + raw
    try:
        html_bytes, _ = http_get(raw, max_bytes=512_000)
        html = html_bytes.decode("utf-8", "ignore")
    except Exception:
        # retry http if https failed
        if raw.startswith("https://"):
            try:
                html_bytes, _ = http_get("http://" + raw[len("https://") :], max_bytes=512_000)
                html = html_bytes.decode("utf-8", "ignore")
                raw = "http://" + raw[len("https://") :]
            except Exception:
                return []
        else:
            return []

    scored: List[Tuple[str, int]] = []
    for tag in re.findall(r"<img\b[^>]*>", html, flags=re.I):
        if not re.search(r"logo|brand", tag, flags=re.I):
            continue
        m = re.search(r"""src=["']([^"']+)["']""", tag, flags=re.I)
        if not m:
            continue
        abs_url = urljoin(raw, m.group(1).strip())
        scored.append((abs_url, logo_score(abs_url) + 50))

    for tag in re.findall(r"<link\b[^>]*>", html, flags=re.I):
        if not re.search(r"""rel=["'][^"']*(icon|apple-touch)""", tag, flags=re.I):
            continue
        m = re.search(r"""href=["']([^"']+)["']""", tag, flags=re.I)
        if not m:
            continue
        abs_url = urljoin(raw, m.group(1).strip())
        s = logo_score(abs_url)
        if "apple-touch" in tag.lower():
            s += 16
        scored.append((abs_url, s))

    for pat in (
        r"""property=["']og:image(?::secure_url)?["'][^>]*content=["']([^"']+)["']""",
        r"""content=["']([^"']+)["'][^>]*property=["']og:image(?::secure_url)?["']""",
    ):
        for m in re.finditer(pat, html, flags=re.I):
            abs_url = urljoin(raw, m.group(1).strip())
            scored.append((abs_url, logo_score(abs_url) + 18))

    host = urlparse(raw).hostname or ""
    for path in (
        "/apple-touch-icon.png",
        "/favicon.png",
        "/logo.png",
        "/images/logo.png",
        "/favicon.ico",
        "/templates/alfa-dive/images/alpha-club-logo.gif",
    ):
        for scheme in ("https", "http"):
            if not host:
                break
            scored.append((f"{scheme}://{host}{path}", logo_score(f"{scheme}://{host}{path}")))

    seen = set()
    out: List[str] = []
    for url, s in sorted(scored, key=lambda x: -x[1]):
        if s < 0 or url in seen:
            continue
        seen.add(url)
        out.append(url)
    return out


def candidate_urls(photos: Iterable[str], website: Optional[str]) -> List[str]:
    """Ordered unique candidates (best first). Skips SVG / trackers."""
    photos_list = [p.strip() for p in photos if p and p.strip()]
    scraped = scrape_website(website)
    merged = list(dict.fromkeys([*photos_list, *scraped]))
    ranked = sorted(merged, key=logo_score, reverse=True)
    out: List[str] = []
    for u in ranked:
        if is_svg(u) or is_junk_tracker(u) or logo_score(u) < -50:
            continue
        out.append(u)
    return out


def to_png_bytes(data: bytes, ctype: str, src_url: str) -> Tuple[bytes, str]:
    """Normalize to png/jpg/webp for MediaService."""
    lower = src_url.lower()
    if ctype in ("image/png",) or lower.endswith(".png"):
        return data, ".png"
    if ctype in ("image/webp",) or lower.endswith(".webp"):
        return data, ".webp"
    if ctype in ("image/jpeg", "image/jpg") or lower.endswith((".jpg", ".jpeg")):
        return data, ".jpg"
    if Image is None:
        # best effort
        if lower.endswith(".gif"):
            raise RuntimeError("Pillow required to convert GIF")
        return data, ".jpg"
    img = Image.open(io.BytesIO(data))
    if img.mode in ("P", "RGBA", "LA"):
        img = img.convert("RGBA")
        buf = io.BytesIO()
        img.save(buf, format="PNG")
        return buf.getvalue(), ".png"
    img = img.convert("RGB")
    buf = io.BytesIO()
    img.save(buf, format="JPEG", quality=90)
    return buf.getvalue(), ".jpg"


def already_hosted(photos: List[str]) -> bool:
    return any("api.dive-hub.ru" in (p or "").lower() or p.startswith("/api/media/") for p in photos)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dsn", required=True)
    ap.add_argument("--uploads", required=True, help="Host path to media files dir")
    ap.add_argument("--public-base", default="https://api.dive-hub.ru")
    ap.add_argument("--force", action="store_true")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--limit", type=int, default=0)
    args = ap.parse_args()

    if psycopg2 is None:
        print("psycopg2 required", file=sys.stderr)
        return 2

    os.makedirs(args.uploads, exist_ok=True)
    conn = psycopg2.connect(args.dsn)
    conn.autocommit = False
    cur = conn.cursor()
    cur.execute(
        """
        SELECT id, name, website, COALESCE(photo_urls, '{}')
        FROM dive_centers
        ORDER BY name
        """
    )
    rows = cur.fetchall()
    if args.limit:
        rows = rows[: args.limit]

    updated = 0
    skipped = 0
    failed = 0
    for center_id, name, website, photos in rows:
        photos = list(photos or [])
        if already_hosted(photos) and not args.force:
            print(f"SKIP hosted  {name}")
            skipped += 1
            continue
        candidates = candidate_urls(photos, website)
        if not candidates:
            print(f"FAIL no-src  {name}")
            failed += 1
            continue

        done = False
        last_err = ""
        for src in candidates[:12]:
            # Keep existing CDN logo as-is when it's already good.
            if ("api.dive-hub.ru" in src.lower() or src.startswith("/api/media/")) and already_hosted(
                photos
            ):
                print(f"SKIP same    {name}")
                skipped += 1
                done = True
                break
            try:
                if not looks_like_image(src) and logo_score(src) < 20:
                    continue
                data, ctype = http_get(src)
                body, ext = to_png_bytes(data, ctype, src)
                fname = f"{uuid.uuid4()}{ext}"
                public = f"/api/media/files/{fname}"
                absolute = f"{args.public_base.rstrip('/')}{public}"
                print(f"{'DRY ' if args.dry_run else ''}OK  {name}: {src[:80]} -> {absolute}")
                if not args.dry_run:
                    with open(os.path.join(args.uploads, fname), "wb") as f:
                        f.write(body)
                    new_photos = [absolute] + [p for p in photos if p and p != absolute and p != src]
                    cur.execute(
                        "UPDATE dive_centers SET photo_urls = %s, updated_at = NOW() WHERE id = %s",
                        (new_photos, center_id),
                    )
                updated += 1
                done = True
                break
            except Exception as e:
                last_err = str(e)
                continue
        if not done:
            print(f"FAIL {name}: {last_err or 'no usable candidate'}")
            failed += 1

    if args.dry_run:
        conn.rollback()
    else:
        conn.commit()
    cur.close()
    conn.close()
    print(f"\nDone. updated={updated} skipped={skipped} failed={failed}")
    return 0 if failed == 0 or updated > 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
