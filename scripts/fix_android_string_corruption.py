#!/usr/bin/env python3
"""Restore corrupted Android strings (Arabic in EN/RU) via iOS LocalizationService."""
from __future__ import annotations

import re
from pathlib import Path

IOS_HEADER_RE = re.compile(r"^\s*let\s+([a-z]{2})([A-Za-z0-9_]+)\s*:\s*\[String:\s*String\]\s*=\s*\[$")
IOS_ENTRY_RE = re.compile(r'^\s*"([^"]+)"\s*:\s*"(.*)"\s*,?\s*$')
ANDROID_RE = re.compile(r'^(\s*)<string name="([^"]+)"([^>]*)>(.*)</string>\s*$')
ARABIC_RE = re.compile(r"[\u0600-\u06FF]")
LANGS = ("en", "ru", "es", "de", "fr", "zh", "ar")

KEY_ALIASES: dict[str, str] = {
    "nav_chat": "messages",
    "nav_explore": "explore",
    "nav_feed": "feed",
    "nav_logbook": "logbook",
    "nav_trips": "trips",
    "nav_social": "social",
    "nav_dive_editor": "diveEditorTabShort",
    "explore_sites": "diveSitesTab",
    "explore_centers": "diveCentersTab",
    "explore_shops": "shopsTab",
    "explore_search_label": "searchDiveSites",
    "explore_title": "explore",
    "explore_filter_apply": "apply",
    "explore_filter_all": "all",
    "explore_filter_infinity": "infinity",
    "explore_filter_meters_abbr": "metersAbbr",
    "complete_profile_banner_title": "completeProfileBannerTitle",
    "complete_profile_banner_body": "completeProfileBannerBody",
    "complete_profile_banner_dismiss": "completeProfileBannerDismiss",
    "explore_empty_filters_title": "emptyFiltersTitle",
    "explore_empty_filters_body": "emptyFiltersBody",
    "explore_sort_distance": "sortByDistance",
    "social_placeholder_tab": "comingSoon",
}

# Fallback English for keys not in iOS (human-readable from resource name)
FALLBACK_EN: dict[str, str] = {
    "explore_empty_dive_sites_title": "No dive sites found",
    "explore_empty_dive_sites_body": "No dive sites match your current filters. We will add more places soon.",
    "explore_empty_centers_title": "No dive centers found",
    "explore_empty_centers_body": "No dive centers match your current filters. We will add more places soon.",
    "explore_empty_shops_title": "No shops found",
    "explore_empty_shops_body": "No shops match your current filters. We will add more places soon.",
    "explore_search_centers": "Search dive centers…",
    "explore_search_shops": "Search shops…",
    "feed_recommendations": "Recommendations",
    "feed_rec_nearby_title": "Nearby dive sites",
    "feed_rec_nearby_subtitle": "Pins on the map around you",
    "feed_rec_divers_title": "Divers",
    "feed_rec_divers_subtitle": "People with similar interests",
    "explore_filter_place_type_section": "Place type",
    "explore_filter_difficulty_section": "Difficulty",
    "explore_filter_country": "Country",
    "explore_filter_depth_section": "Depth",
    "explore_filter_min_depth": "Min depth",
    "explore_filter_max_depth": "Max depth",
    "explore_filter_rating_section": "Rating",
    "explore_filter_min_rating": "Min rating",
    "explore_filter_no_options": "No options available",
    "explore_filter_nitrox": "Nitrox available",
    "explore_filter_padi": "PADI",
    "explore_filter_online": "Online",
    "explore_filter_service": "Service available",
}

FALLBACK_RU: dict[str, str] = {
    "explore_empty_dive_sites_title": "Дайв-сайты не найдены",
    "explore_empty_dive_sites_body": "Нет дайв-сайтов по текущим фильтрам. Скоро добавим больше мест.",
    "explore_empty_centers_title": "Дайв-центры не найдены",
    "explore_empty_centers_body": "Нет дайв-центров по текущим фильтрам. Скоро добавим больше мест.",
    "explore_empty_shops_title": "Магазины не найдены",
    "explore_empty_shops_body": "Нет магазинов по текущим фильтрам. Скоро добавим больше мест.",
    "explore_search_centers": "Поиск дайв-центров…",
    "explore_search_shops": "Поиск магазинов…",
    "feed_recommendations": "Рекомендации",
    "feed_rec_nearby_title": "Дайв-сайты рядом",
    "feed_rec_nearby_subtitle": "Точки на карте вокруг вас",
    "feed_rec_divers_title": "Дайверы",
    "feed_rec_divers_subtitle": "Люди с похожими интересами",
    "social_placeholder_tab": "Скоро",
    "explore_filter_place_type_section": "Тип места",
    "explore_filter_difficulty_section": "Сложность",
    "explore_filter_country": "Страна",
    "explore_filter_depth_section": "Глубина",
    "explore_filter_min_depth": "Мин. глубина",
    "explore_filter_max_depth": "Макс. глубина",
    "explore_filter_rating_section": "Рейтинг",
    "explore_filter_min_rating": "Мин. рейтинг",
    "explore_filter_no_options": "Нет доступных вариантов",
    "nav_chat": "Сообщения",
}


def snake_to_camel(name: str) -> str:
    parts = name.split("_")
    return parts[0] + "".join(p.capitalize() for p in parts[1:])


def camel_to_snake(name: str) -> str:
    out: list[str] = []
    for i, c in enumerate(name):
        if c.isupper() and i:
            out.append("_")
        out.append(c.lower())
    return "".join(out)


def parse_ios(path: Path) -> dict[str, dict[str, str]]:
    lines = path.read_text(encoding="utf-8").splitlines()
    out: dict[str, dict[str, str]] = {lang: {} for lang in LANGS}
    lang: str | None = None
    for line in lines:
        h = IOS_HEADER_RE.match(line)
        if h:
            lang = h.group(1)
            continue
        if lang and line.strip() == "]":
            lang = None
            continue
        if not lang or lang not in out:
            continue
        m = IOS_ENTRY_RE.match(line)
        if m:
            out[lang][m.group(1)] = m.group(2)
    return out


def build_ar_reverse(ios: dict[str, dict[str, str]]) -> dict[str, list[str]]:
    rev: dict[str, list[str]] = {}
    for k, v in ios["ar"].items():
        rev.setdefault(v, []).append(k)
    return rev


def lookup(
    ios: dict[str, dict[str, str]],
    ar_rev: dict[str, list[str]],
    lang: str,
    android_key: str,
    current_value: str,
) -> str | None:
    table = ios[lang]
    candidates = [
        android_key,
        KEY_ALIASES.get(android_key, ""),
        snake_to_camel(android_key),
    ]
    alias = KEY_ALIASES.get(android_key)
    if alias:
        candidates.append(snake_to_camel(alias))
    # strip common prefixes
    for prefix in (
        "admin_", "explore_", "feed_", "trip_", "partner_", "auth_",
        "logbook_", "chat_", "social_", "certifications_", "dive_site_",
        "dive_center_", "shop_", "inventory_", "booking_", "help_",
    ):
        if android_key.startswith(prefix):
            rest = android_key[len(prefix):]
            candidates.extend([rest, snake_to_camel(rest)])
    for c in candidates:
        if c and c in table:
            return table[c]
    # reverse lookup via Arabic text
    if ARABIC_RE.search(current_value):
        for ik in ar_rev.get(current_value, []):
            if ik in table:
                return table[ik]
    fb = FALLBACK_EN if lang == "en" else FALLBACK_RU
    return fb.get(android_key)


def is_bad(lang: str, value: str, en_value: str | None, ar_value: str | None) -> bool:
    if ARABIC_RE.search(value) and lang != "ar":
        return True
    if lang == "en" and ar_value and value == ar_value and ARABIC_RE.search(value):
        return True
    if lang == "ru":
        if re.match(r"^(Logbook|Chat|Certifications|Auth) [A-Z]", value):
            return True
        if re.fullmatch(r"[A-Za-z0-9 _\-–—]+", value) and en_value and value == en_value:
            # untranslated English in RU
            if len(value) > 3 and not re.search(r"[А-Яа-яЁё]", value):
                return True
    return False


def fix_file(
    path: Path,
    lang: str,
    ios: dict[str, dict[str, str]],
    ar_rev: dict[str, list[str]],
    en_values: dict[str, str],
    ar_values: dict[str, str],
) -> int:
    lines = path.read_text(encoding="utf-8").splitlines()
    changed = 0
    out: list[str] = []
    for line in lines:
        m = ANDROID_RE.match(line)
        if not m:
            out.append(line)
            continue
        indent, key, attrs, value = m.groups()
        if 'translatable="false"' in attrs:
            out.append(line)
            continue
        if not is_bad(lang, value, en_values.get(key), ar_values.get(key)):
            out.append(line)
            continue
        replacement = lookup(ios, ar_rev, lang, key, value)
        if not replacement and lang != "en":
            replacement = lookup(ios, ar_rev, "en", key, value)
        if replacement and replacement != value:
            out.append(f'{indent}<string name="{key}"{attrs}>{replacement}</string>')
            changed += 1
        else:
            out.append(line)
    if changed:
        path.write_text("\n".join(out) + "\n", encoding="utf-8")
    return changed


def add_missing(path: Path, lang: str, ios: dict[str, dict[str, str]], ar_rev: dict[str, list[str]], keys: list[str]) -> int:
    text = path.read_text(encoding="utf-8")
    added = 0
    block: list[str] = []
    for key in keys:
        if f'name="{key}"' in text:
            continue
        val = lookup(ios, ar_rev, lang, key, "")
        if val:
            block.append(f'    <string name="{key}">{val}</string>')
            added += 1
    if block:
        text = text.replace("</resources>", "\n".join(block) + "\n</resources>")
        path.write_text(text, encoding="utf-8")
    return added


def main() -> int:
    repo = Path(__file__).resolve().parents[1]
    ios = parse_ios(repo / "DiveHub" / "Services" / "LocalizationService.swift")
    ar_rev = build_ar_reverse(ios)
    res = repo / "DiveHubAndroid" / "app" / "src" / "main" / "res"
    en_path = res / "values" / "strings.xml"
    ru_path = res / "values-ru" / "strings.xml"
    ar_path = res / "values-ar" / "strings.xml"

    def load(p: Path) -> dict[str, str]:
        return dict(ANDROID_RE.findall(p.read_text(encoding="utf-8")))

    en_vals = {k: v for _, k, _, v in ANDROID_RE.findall(en_path.read_text())}
    ar_vals = {k: v for _, k, _, v in ANDROID_RE.findall(ar_path.read_text())}

    for _ in range(3):
        en_vals = {k: v for _, k, _, v in ANDROID_RE.findall(en_path.read_text())}
        c1 = fix_file(en_path, "en", ios, ar_rev, en_vals, ar_vals)
        c2 = fix_file(ru_path, "ru", ios, ar_rev, en_vals, ar_vals)
        if c1 == 0 and c2 == 0:
            break

    new_keys = [
        "complete_profile_banner_title", "complete_profile_banner_body",
        "complete_profile_banner_dismiss", "explore_empty_filters_title",
        "explore_empty_filters_body", "explore_filter_nitrox", "explore_filter_padi",
        "explore_filter_online", "explore_filter_service", "explore_sort_distance",
        "explore_filter_center_nitrox", "explore_filter_center_padi",
        "explore_filter_shop_online", "explore_filter_shop_service",
    ]
    add_missing(en_path, "en", ios, ar_rev, new_keys)
    add_missing(ru_path, "ru", ios, ar_rev, new_keys)

    # nav_chat override
    for path, val in [(en_path, "Messages"), (ru_path, "Сообщения")]:
        t = path.read_text(encoding="utf-8")
        t = re.sub(r'(<string name="nav_chat"[^>]*>)(.*?)(</string>)', rf"\1{val}\3", t, count=1)
        path.write_text(t, encoding="utf-8")

    en_left = sum(1 for v in load(en_path).values() if ARABIC_RE.search(v))
    ru_left = sum(1 for v in load(ru_path).values() if ARABIC_RE.search(v))
    print(f"Arabic remaining: EN={en_left}, RU={ru_left}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
