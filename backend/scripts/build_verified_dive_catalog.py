#!/usr/bin/env python3
"""Build a verified worldwide dive-site GeoJSON.

Keeps a site only when it has a real name and coordinates from a named source.
Drops dive businesses, placeholder names, Null Island, researched-but-unverified
positions, and near-duplicates. Attaches a dive sketch map only when a Wikimedia
Commons file title names that site unambiguously.

Sources (open licences, credited on each feature):
- Submersion open catalogue (ODbL and the source licences named in its metadata)
- OpenDiveMap / SSI points already in this repo
- OpenStreetMap sport=scuba_diving spots (ODbL)
- Wikimedia Commons dive-site maps
- Wikidata coordinates for dive sites whose Commons map names that site
- Wikivoyage dive-site articles that publish a listing coordinate (CC BY-SA)
"""

from __future__ import annotations

import json
import math
import re
import time
import unicodedata
import urllib.error
import urllib.parse
import urllib.request
from difflib import SequenceMatcher
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "data"
REPO = ROOT.parent

CATALOGUE_PATH = DATA / "site_catalogue_open.json"
OSM_PATH = DATA / "osm_scuba_diving.json"
CAPE_OSM_PATH = DATA / "osm_cape_dives.json"
SSI_PATH = REPO / "opendivemap_all_sites.geojson"
MAPS_PATH = DATA / "commons_dive_maps.json"
REVIEWED_MAPS_PATH = DATA / "reviewed_dive_maps.json"
REVIEWED_SITES_PATH = DATA / "reviewed_dive_sites.json"
RESOLVED_PATH = DATA / "wikidata_resolved_sites.json"
WIKIDATA_CLASS_PATH = DATA / "wikidata_class_sites.json"
WIKIVOYAGE_PATH = DATA / "wikivoyage_dive_sites.json"
WIKIVOYAGE_INDEX_PATH = DATA / "wikivoyage_index_sites.json"
OUT_PATH = DATA / "verified_dive_sites.geojson"

WIKIVOYAGE_REGIONS = {
    "Diving the Cape Peninsula and False Bay": ("South Africa", "Cape Peninsula and False Bay"),
    "Diving the Cape Peninsula and false Bay": ("South Africa", "Cape Peninsula and False Bay"),
    "Diving in Mozambique": ("Mozambique", "Mozambique"),
    "Diving Aliwal Shoal": ("South Africa", "Aliwal Shoal"),
    "Diving inland in South Africa": ("South Africa", "Inland"),
    "Diving the south coast of South Africa": ("South Africa", "South coast"),
    "Diving in South Africa": ("South Africa", "South Africa"),
    "Diving the Tsitsikamma": ("South Africa", "Tsitsikamma"),
    "Diving in Barbados": ("Barbados", "Barbados"),
    "Diving in South Australia": ("Australia", "South Australia"),
    "Diving in Thailand": ("Thailand", "Thailand"),
    "Diving in the British Virgin Islands": ("British Virgin Islands", "British Virgin Islands"),
    "Diving the South Coast of South Africa": ("South Africa", "South coast"),
}

WIKIVOYAGE_INDEX_REGIONS = {
    "Dive sites of the Cape Peninsula east coast": ("South Africa", "Cape Peninsula east coast"),
    "Dive sites of the Cape Peninsula west coast": ("South Africa", "Cape Peninsula west coast"),
    "Dive sites of False Bay east coast": ("South Africa", "False Bay east coast"),
    "Dive sites of False Bay offshore and approaches": ("South Africa", "False Bay offshore"),
}

INDEX_DIRECTIONS = {
    "north",
    "south",
    "east",
    "west",
    "central",
    "northeast",
    "northwest",
    "southeast",
    "southwest",
    "outer",
    "inner",
    "main",
    "deep",
    "end",
    "of",
    "the",
    "northern",
    "southern",
    "eastern",
    "western",
}

PLACEHOLDERS = {
    "unknown",
    "unknown dive site",
    "unnamed",
    "dive site",
    "divesite",
    "wreck",
    "reef",
    "site",
    "n/a",
    "na",
    "none",
    "test",
    "null",
    "?",
    "-",
}

# Not dive sites: ocean graves / removed wrecks / shops / land attractions.
# Keep known recreational or technical dive wrecks (Thistlegorm, Andrea Doria, Britannic, Cape Town SS Lusitania).
UNSUITABLE_NAME_KEYS = {
    "titanic",
    "titanic bow",
    "titanic stern",
    "shipwreck area of the rms titanic",
    "rms titanic",
    "titanic al haouzia",
    "ms estonia",
    "estonia",
    "costa concordia",
    "uss arizona",
    "uss arizona bb 39",
    "uss arizona memorial",
    "hms hood",
    "japanese aircraft carrier shoho",
    "japanese aircraft carrier zuiho",
    "german aircraft carrier graf zeppelin",
    "wilhelm gustloff",
    "emma hood swim center",
    "nautilus diving bali shop",
    "hotel cristallina",
    "hotel bellevue",
    "restaurant bellevue",
    "restaurant delphin",
    "restaurant rhodannenberg",
    "restaurant waaghaus",
    "restaurant schloss",
    "tank museum",
    "parcela marina",
    "marina af hono",
    "whitebeach divers and loon sunset bar",
    "edmund fitzgerald",
    "chapel",
    "costa verde loisirs",
    "centre de loisirs des goudes",
    "villa erika",
    "villa koraffi",
    "starfire resort",
    "djl diving moyo maleo moyo seaside resort",
    "office",
    "ngatangiia school",
    "campingplatz",
    "schupfen camping",
    "camping hemishofen",
    "camping strandbad",
    "brucke camping",
    "strandbad",
    "go dive pacific",
    "dive otago",
    "southern lakes helicopter",
    "aut millennium centre",
    "dive now",
    "get wet waikato",
    "north shore canoe club",
    "stanmore bay pool",
    "tribuana indoor pool",
    "wiakawa swim spot",
    "wood group training center",
    "tstc jetty training centre",
    "padi hammerhead bali dive",
    "padi bali scuba masters",
    "indoor tauchcenter dive4life",
    "diving cape peninsula and false bay",
    "diving cape peninsula and false bay josh s reef",
    "diving cape peninsula and false bay blue flame pinnacles",
    "diving cape peninsula and false bay muizenberg trawlers",
    "diving south coast of south africa alphard banks",
    "diving south coast of south africa dalgleish bank",
    "diving south coast of south africa twelve mile bank",
    "diving spot",
    "diving spot 2",
    "diving and snorkeling spot",
    "diving and snorkeling point",
    "diving area",
    "diving beach",
    "diving zone",
    "diving centro sub cecina",
    "diving menorca",
    "diving indo",
    "diving medicine center",
    "diving de akassia",
    "dive site",
    "divebase",
    "lago maggiore centro sub del gambarogno",
    "padi",
    "jetski lagoon",
    "jet ski",
    "surfplatz",
    "spot aux surfeurs",
    "uss new jersey",
    "uss virgina",
    "uss virginia",
    "uss yorktown",
    "akagi",
    "kaga",
    "ms herald of free enterprise",
    "herald of free enterprise",
    "uss gambier bay",
    "uss pike",
    "uss blackfish",
    "uss dragonet",
    "uss scabbardfish",
    "hms porpoise",
    "hms prince of wales",
    "hms repulse",
    "hms royal oak",
    "britannic",
    "hmhs britannic",
    "hmhs britannic 1916",
    "tirpitz",
    "igl lai heidsee seerestaurant",
    "cafe scuba",
    "café scuba",
    "aquamarina",
    "center action thassos",
    "centre international de plongee saint nicolas",
    "la buga dive surf",
    "bali international diving professionals bidp",
    "malabar boat ramp",
    "false bay yacht club slipway",
    "oceana power boat club slipway",
    "witsand slipway",
    "miller s point slipway",
    "rumbly bay slipway",
    "slipway saldanha bay",
    "murray road boat ramp",
    "centre de plongee de babou",
    "centre de plongee i s a",
    "centre de plongee sous marine des barrages de l eau d heure",
    "centre de plongee souterraine",
    "ecosystem centre de plongee",
    "jezioro mamry campingplatz",
    "wooden restaurant boat",
    "amoray",
    "bbdivers",
    "porto ronco beach club",
    "pacific pro dive",
    "hms good hope",
    "georgia aquarium",
    "two oceans aquarium",
}

UNSUITABLE_NAME_PATTERNS = [
    re.compile(r"(?i)^restaurant\b"),
    re.compile(r"(?i)\b(dive|diving)\s+shop\b"),
    re.compile(r"(?i)\bswim(?:ming)?\s+center\b"),
    re.compile(r"(?i)\brms\s+titanic\b"),
    re.compile(r"(?i)^titanic\b"),
    re.compile(r"(?i)\bcentre de loisirs\b"),
    re.compile(r"(?i)\bloisirs\b"),
    re.compile(r"(?i)seaside resort\b"),
    re.compile(r"(?i)^office$"),
    re.compile(r"(?i)^camping(?:platz)?(?:-|\s|$)"),
    re.compile(r"(?i)^br[uü]cke-?camping$"),
    re.compile(r"(?i)\bindoor\s+pool\b"),
    re.compile(r"(?i)\bswim\s+spot\b"),
    re.compile(r"(?i)\bcanoe\s+club\b"),
    re.compile(r"(?i)^southern lakes helicopter$"),
    re.compile(r"(?i)^go\s+dive\b"),
    re.compile(r"(?i)^get\s+wet\b"),
    re.compile(r"(?i)\btraining\s+cent(?:er|re)\b"),
    re.compile(r"(?i)^padi\b.+\b(dive|scuba)\b"),
    re.compile(r"(?i)\bindoor[- ]?tauch"),
    re.compile(r"(?i)^diving\s+spot\b"),
    re.compile(r"(?i)^diving\s+and\s+snorkel"),
    re.compile(r"(?i)^diving\s+(area|beach|zone)$"),
    re.compile(r"(?i)^diving\s+(centro|menorca|indo)\b"),
    re.compile(r"(?i)^diving\.?de\b"),
    re.compile(r"(?i)^diving\s+medicine\s+center\b"),
    re.compile(r"(?i)^dive\s*site$"),
    re.compile(r"(?i)^divebase$"),
    re.compile(r"(?i)^jet\s*ski\b"),
    re.compile(r"(?i)^jetski\b"),
    re.compile(r"(?i)^surfplatz$"),
    re.compile(r"(?i)^spot aux surfeurs$"),
    re.compile(r"(?i)\bseerestaurant\b"),
    re.compile(r"(?i)^caf[eé]\s+scuba\b"),
    re.compile(r"(?i)\b(boat\s+ramp|slipway)\b"),
    re.compile(r"(?i)^centre\s+(?:international\s+)?de\s+plong"),
    re.compile(r"(?i)^center\s+action\b"),
    re.compile(r"(?i)\bcentre\s+de\s+plong"),
    re.compile(r"(?i)\bdive\s*&\s*surf\b"),
    re.compile(r"(?i)\binternational\s+diving\s+professionals\b"),
    re.compile(r"(?i)^hmhs\s+britannic\b"),
    re.compile(r"(?i)^britannic$"),
    re.compile(r"(?i)^tirpitz$"),
    re.compile(r"(?i)\b(dive|diving|scuba)\s+(center|centre|centar|centrum|factory|shop|school|club)\b"),
    re.compile(r"(?i)\b(tauch(?:basis|schule|club|center|centre)|centrum\s+nurkowe|centro\s+sub)\b"),
    re.compile(r"(?i)^diving\s+centre$"),
    re.compile(r"(?i)^dive\s+factory$"),
    re.compile(r"(?i)\bdive\s+team\b"),
    re.compile(r"(?i)\bdiveworld\b"),
    re.compile(r"(?i)\b(possibly|probably)\b"),
    re.compile(r"(?i)^instap(\s|$)"),
    re.compile(r"(?i)^(shipwreck|wreck|reef|dive|diving)$"),
]

MAP_TITLE_PATTERNS = [
    re.compile(r"(?i)^map of the dive site at\s+"),
    re.compile(r"(?i)^map of dive site\s+"),
    re.compile(r"(?i)^dive site map of\s+"),
    re.compile(r"(?i)^dive site map[:,\- ]+"),
    re.compile(r"(?i)^schema (?:of|del|der|du)?\s*(?:the )?dive site\s+"),
    re.compile(r"(?i)^karte (?:des|der|vom)?\s*(?:tauchplatz|tauchstelle|dive site)\s+"),
]


def normalize_name(value: str) -> str:
    text = (value or "").strip().lower()
    text = text.replace("’", "'")
    text = re.sub(r"\.[a-z0-9]{2,4}$", "", text)
    text = re.sub(r"[^a-z0-9а-яё\u00c0-\u024f]+", " ", text, flags=re.I)
    text = re.sub(r"\b(the|dive site|divesite|tauchplatz)\b", " ", text)
    return re.sub(r"\s+", " ", text).strip()


def fold_name(value: str) -> str:
    """ASCII-fold a normalized name so Shōhō matches shoho."""
    text = normalize_name(value)
    decomposed = unicodedata.normalize("NFKD", text)
    return "".join(ch for ch in decomposed if not unicodedata.combining(ch))


def unsuitable_dive_site(
    name: str,
    depth_max: float | None = None,
    lat: float | None = None,
    lon: float | None = None,
) -> bool:
    """Reject ocean graves, removed wrecks, shops, and land attractions."""
    key = fold_name(name)
    if key in UNSUITABLE_NAME_KEYS:
        return True
    for pattern in UNSUITABLE_NAME_PATTERNS:
        if pattern.search(name or ""):
            return True
    # RMS Lusitania off Ireland: war grave, not a catalog dive pin.
    # Keep the shallow UKHO Lusitania and Cape Town SS Lusitania.
    if key == "lusitania" and lat is not None and lon is not None:
        if 51.3 <= float(lat) <= 51.5 and -8.7 <= float(lon) <= -8.4:
            return True
    # OSM dive-operator shops mis-tagged as spots (* Divers / * Diving).
    # Keep names that clearly describe a reef/wreck/wall site.
    siteish = re.search(
        r"(?i)\b(wreck|reef|wall|leap|house|pinnacle|colosseum|gat|point|shark|biorock)\b",
        name or "",
    )
    if not siteish:
        if re.search(r"(?i)(?:^|[^a-z0-9])(?:scuba\s+)?divers$", name or ""):
            return True
        if re.search(r"(?i)\s+diving$", name or ""):
            return True
        if re.search(r"(?i)\bdivers\b", name or "") and not re.search(
            r"(?i)\b(national diving and activity centre)\b", name or ""
        ):
            return True
    # Deeper than established technical dive wrecks like Britannic (~120 m).
    if depth_max is not None and depth_max > 130:
        # Deep cave systems remain dive sites; only plain ocean wreck names above.
        if re.search(r"(?i)\b(cave|cenote|grotte|grotta|gouffre|exsurgence|sump|blue hole|shpella|nenujore|jaskinia|barlang|pe[cć]ina)\b", name or ""):
            return False
        return True
    return False


def valid_name(name: str) -> bool:
    cleaned = (name or "").strip()
    if len(cleaned) < 2 or len(cleaned) > 255:
        return False
    if normalize_name(cleaned) in PLACEHOLDERS:
        return False
    if re.fullmatch(r"[\d\W_]+", cleaned):
        return False
    if unsuitable_dive_site(cleaned):
        return False
    return True


def valid_coord(lat, lon) -> bool:
    try:
        lat_f = float(lat)
        lon_f = float(lon)
    except (TypeError, ValueError):
        return False
    if not math.isfinite(lat_f) or not math.isfinite(lon_f):
        return False
    if abs(lat_f) > 90 or abs(lon_f) > 180:
        return False
    if abs(lat_f) < 0.01 and abs(lon_f) < 0.01:
        return False
    return True


def haversine_m(a, b) -> float:
    lat1, lon1 = a
    lat2, lon2 = b
    radius = 6371000.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dphi = math.radians(lat2 - lat1)
    dlmb = math.radians(lon2 - lon1)
    h = math.sin(dphi / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dlmb / 2) ** 2
    return 2 * radius * math.asin(min(1.0, math.sqrt(h)))


def names_same_site(a: str, b: str) -> bool:
    if not a or not b:
        return False
    if a == b:
        return True
    short, long = (a, b) if len(a) <= len(b) else (b, a)
    if len(short) >= 8 and short in long:
        return True
    return SequenceMatcher(None, a, b).ratio() >= 0.88


def grid_key(lat: float, lon: float) -> tuple:
    return (round(lat / 0.02), round(lon / 0.02))


def neighbor_keys(lat: float, lon: float):
    gy, gx = grid_key(lat, lon)
    for dy in (-1, 0, 1):
        for dx in (-1, 0, 1):
            yield (gy + dy, gx + dx)


class Catalog:
    def __init__(self):
        self.sites = []
        self.buckets = {}

    def conflicts(self, lat, lon, name_key: str) -> bool:
        return self.nearest(lat, lon, name_key) is not None

    def nearest(self, lat, lon, name_key: str):
        best = None
        best_dist = 1e18
        for key in neighbor_keys(lat, lon):
            for other in self.buckets.get(key, ()):
                dist = haversine_m((lat, lon), (other["lat"], other["lon"]))
                same_name = bool(name_key) and name_key == other["name_key"] and dist <= 800
                close_alias = dist <= 80 and names_same_site(name_key, other["name_key"])
                if same_name or close_alias:
                    if dist < best_dist:
                        best = other
                        best_dist = dist
        return best

    def enrich(self, lat, lon, name_key: str, updates: dict) -> bool:
        other = self.nearest(lat, lon, name_key)
        if other is None:
            return False
        site = self.sites[other["index"]]
        changed = False
        for field in (
            "country",
            "region",
            "description",
            "depth_max",
            "dive_map_url",
            "dive_map_attribution",
            "source_url",
        ):
            value = updates.get(field)
            if value in (None, "", []):
                continue
            current = site.get(field)
            if not current:
                site[field] = value
                changed = True
                continue
            # Correct clearly understated wreck depths from sparse OSM tags
            # (e.g. Thistlegorm tagged 12 m when the site is ~30 m).
            if (
                field == "depth_max"
                and isinstance(current, (int, float))
                and isinstance(value, (int, float))
                and current < 20
                and value >= 25
                and value > current * 1.8
            ):
                site[field] = value
                changed = True
        return changed

    def add(self, site: dict) -> bool:
        lat = float(site["latitude"])
        lon = float(site["longitude"])
        name_key = site["name_key"]
        if self.conflicts(lat, lon, name_key):
            return False
        self.sites.append(site)
        self.buckets.setdefault(grid_key(lat, lon), []).append(
            {"lat": lat, "lon": lon, "name_key": name_key, "index": len(self.sites) - 1}
        )
        return True


def difficulty_from_depth(depth):
    if depth is None:
        return 2
    try:
        depth_f = float(depth)
    except (TypeError, ValueError):
        return 2
    if depth_f <= 18:
        return 1
    if depth_f <= 30:
        return 2
    if depth_f <= 40:
        return 3
    return 4


def site_types_from(values) -> list:
    allowed = {
        "reef",
        "wall",
        "wreck",
        "cave",
        "cavern",
        "drift",
        "shore",
        "boat",
        "lake",
        "quarry",
        "cenote",
        "blue_hole",
        "muck",
        "kelp_forest",
        "artificial_reef",
        "spring",
        "river",
        "pier",
        "pool",
    }
    out = []
    for raw in values or []:
        key = str(raw).strip().lower().replace(" ", "_").replace("-", "_")
        if key in allowed and key not in out:
            out.append(key)
    return out or ["reef"]


def make_site(**kwargs) -> dict | None:
    name = str(kwargs.get("name") or "").strip()
    lat = kwargs.get("latitude")
    lon = kwargs.get("longitude")
    if not valid_name(name) or not valid_coord(lat, lon):
        return None
    depth = kwargs.get("depth_max")
    try:
        depth_f = float(depth) if depth is not None and depth != "" else None
    except (TypeError, ValueError):
        depth_f = None
    if depth_f is not None and (depth_f < 0 or depth_f > 400):
        depth_f = None
    if unsuitable_dive_site(name, depth_f, lat, lon):
        return None
    photos = [u for u in (kwargs.get("photo_urls") or []) if u and "default-dive-sites" not in u]
    return {
        "name": name[:255],
        "name_key": normalize_name(name),
        "description": (kwargs.get("description") or None),
        "latitude": round(float(lat), 7),
        "longitude": round(float(lon), 7),
        "country": (kwargs.get("country") or None),
        "region": (kwargs.get("region") or None),
        "site_types": site_types_from(kwargs.get("site_types")),
        "difficulty_level": difficulty_from_depth(depth_f),
        "depth_max": depth_f,
        "photo_urls": photos[:8],
        "source": kwargs.get("source"),
        "external_id": str(kwargs.get("external_id") or "")[:160],
        "source_url": kwargs.get("source_url"),
        "dive_map_url": kwargs.get("dive_map_url"),
        "dive_map_attribution": kwargs.get("dive_map_attribution"),
        "data_attribution": kwargs.get("data_attribution"),
    }


def load_catalogue(path: Path, catalog: Catalog, stats: dict):
    if not path.exists() or path.stat().st_size < 1_000_000:
        stats["catalogue_missing"] = True
        return
    payload = json.loads(path.read_text())
    credits = {}
    for key, meta in ((payload.get("metadata") or {}).get("sources") or {}).items():
        credit = str((meta or {}).get("credit") or key)
        licence = str((meta or {}).get("licence") or "")
        credits[key] = f"{credit} ({licence})".strip()
    for row in payload.get("sites") or []:
        stats["catalogue_read"] += 1
        if row.get("trust") != "verified":
            stats["catalogue_unverified"] += 1
            continue
        if row.get("position_from") == "map":
            stats["catalogue_unverified"] += 1
            continue
        types = list(row.get("types") or [])
        if row.get("kind") == "register" and "wreck" not in types:
            types.append("wreck")
        site = make_site(
            name=row.get("name"),
            latitude=row.get("lat"),
            longitude=row.get("lon"),
            country=row.get("country"),
            region=row.get("region") or row.get("locality") or row.get("body_of_water"),
            description=row.get("description"),
            depth_max=row.get("max_depth_m"),
            site_types=types,
            source=str(row.get("source") or "catalogue")[:64],
            external_id=row.get("id"),
            source_url=row.get("website"),
            data_attribution=credits.get(str(row.get("source") or "")) or "Open dive-site catalogue",
        )
        if site is None:
            stats["catalogue_invalid"] += 1
            continue
        if catalog.add(site):
            stats["catalogue_kept"] += 1
        else:
            stats["catalogue_duplicate"] += 1


def osm_is_dive_spot(tags: dict) -> bool:
    amenity = str(tags.get("amenity") or "")
    shop = str(tags.get("shop") or "")
    leisure = str(tags.get("leisure") or "")
    tourism = str(tags.get("tourism") or "")
    verified = str(tags.get("verified") or "").lower()
    if verified.startswith("no"):
        return False
    if amenity in {"restaurant", "cafe", "fast_food", "bar", "pub", "hotel", "fuel", "parking"}:
        return False
    if tourism in {"hotel", "guest_house", "motel", "hostel", "apartment", "chalet"}:
        return False
    if shop and shop not in {"", "no", "scuba_diving"}:
        # Any shop that is not explicitly a divespot further down is a business.
        pass
    business = amenity in {"dive_centre", "dive_center", "school"} or shop in {
        "scuba_diving",
        "sports",
        "travel_agency",
    } or leisure in {"sports_centre", "pitch", "fitness_centre", "swimming_pool"} or bool(
        tags.get("club")
    ) or bool(shop)
    divespot_value = str(tags.get("scuba_diving:divespot") or "").lower()
    divespot = divespot_value in {"yes", "designated", "reef", "wreck", "wall", "cave"}
    wreck_or_reef = tags.get("historic") in {"wreck", "aircraft_wreck"} or tags.get("natural") in {
        "reef",
        "cave_entrance",
        "sinkhole",
    }
    if business and not divespot:
        return False
    name = str(tags.get("name") or tags.get("name:en") or "")
    if unsuitable_dive_site(name):
        return False
    return divespot or wreck_or_reef or leisure == "divespot" or osm_has_site_detail(tags) or (
        tourism == "attraction" and not business
    )


def osm_has_site_detail(tags: dict) -> bool:
    if tags.get("scuba_diving:type") or tags.get("scuba_diving:type:reef"):
        return True
    for key in ("scuba_diving:maxdepth", "scuba_diving:depth"):
        raw = str(tags.get(key) or "").lower().replace("m", "").replace(">", "").strip()
        try:
            depth = float(raw)
        except ValueError:
            continue
        if 1 <= depth <= 120:
            return True
    return False


def osm_map_url(tags: dict) -> str | None:
    for key in ("image", "wikimedia_commons", "url"):
        raw = str(tags.get(key) or "").strip()
        if not raw:
            continue
        if re.search(r"(?i)(map|diagram|plan|karte|schema|sketch)", raw):
            if raw.startswith("File:") or raw.startswith("http"):
                if raw.startswith("File:"):
                    return "https://commons.wikimedia.org/wiki/Special:FilePath/" + urllib.parse.quote(
                        raw.split(":", 1)[1].replace(" ", "_")
                    )
                return raw
    return None


def load_osm(path: Path, catalog: Catalog, stats: dict):
    if not path.exists():
        return
    elements = json.loads(path.read_text()).get("elements") or []
    for element in elements:
        stats["osm_read"] += 1
        tags = element.get("tags") or {}
        if not osm_is_dive_spot(tags):
            stats["osm_not_spot"] += 1
            continue
        lat = element.get("lat")
        lon = element.get("lon")
        if element.get("type") != "node":
            center = element.get("center") or {}
            lat, lon = center.get("lat"), center.get("lon")
        site = make_site(
            name=tags.get("name") or tags.get("name:en"),
            latitude=lat,
            longitude=lon,
            country=tags.get("addr:country"),
            region=tags.get("addr:city") or tags.get("seamark:name"),
            description=tags.get("description"),
            depth_max=tags.get("scuba_diving:maxdepth") or tags.get("scuba_diving:depth") or tags.get("depth"),
            site_types=[tags.get("scuba_diving:type") or ("wreck" if tags.get("historic") == "wreck" else "reef")],
            source="osm",
            external_id=f"{element.get('type')}/{element.get('id')}",
            source_url=f"https://www.openstreetmap.org/{element.get('type')}/{element.get('id')}",
            dive_map_url=osm_map_url(tags),
            dive_map_attribution="Wikimedia Commons / OpenStreetMap" if osm_map_url(tags) else None,
            data_attribution="© OpenStreetMap contributors, ODbL",
        )
        if site is None:
            stats["osm_invalid"] += 1
            continue
        if catalog.add(site):
            stats["osm_kept"] += 1
        else:
            stats["osm_duplicate"] += 1
            if catalog.enrich(
                site["latitude"],
                site["longitude"],
                site["name_key"],
                site,
            ):
                stats["osm_enriched"] += 1


def load_ssi(path: Path, catalog: Catalog, stats: dict):
    if not path.exists():
        return
    features = json.loads(path.read_text()).get("features") or []
    for feature in features:
        stats["ssi_read"] += 1
        props = feature.get("properties") or {}
        tags = props.get("tags") or {}
        coords = (feature.get("geometry") or {}).get("coordinates") or [None, None]
        thumb = tags.get("thumbnail")
        photos = []
        if thumb and "default-dive-sites" not in str(thumb):
            photos.append(str(thumb))
        site = make_site(
            name=props.get("name"),
            latitude=coords[1] if len(coords) > 1 else None,
            longitude=coords[0] if coords else None,
            country=props.get("country_name"),
            region=props.get("sea_name"),
            description=tags.get("description"),
            depth_max=props.get("max_depth"),
            site_types=_ssi_types(props),
            photo_urls=photos,
            source="ssi",
            external_id=tags.get("ssi_id") or props.get("id"),
            source_url=tags.get("ssi_url"),
            data_attribution="Dive site name and position from the OpenDiveMap SSI extract already in this repository",
        )
        if site is None:
            stats["ssi_invalid"] += 1
            continue
        if catalog.add(site):
            stats["ssi_kept"] += 1
        else:
            stats["ssi_duplicate"] += 1


def _ssi_types(props: dict) -> list:
    types = []
    name = str(props.get("name") or "").lower()
    if "wreck" in name:
        types.append("wreck")
    entry = str(props.get("entry") or "")
    if entry in {"shore", "boat"}:
        types.append(entry)
    env = str(props.get("environment") or "")
    if env in {"reef", "wall", "cave"}:
        types.append(env)
    return types or ["reef"]


GENERIC_NAME_TAILS = {
    "reef",
    "reefs",
    "pinnacle",
    "pinnacles",
    "rock",
    "rocks",
    "wreck",
    "wrecks",
    "deep",
    "point",
    "ridge",
}


def map_file_subject(title: str) -> str:
    name = title.split(":", 1)[-1]
    name = re.sub(r"\.[A-Za-z0-9]{2,4}$", "", name).strip()
    lowered = name.lower()
    for suffix in (" detail map", " sketch map", " site map", " map", " карта"):
        if lowered.endswith(suffix):
            name = name[: -len(suffix)].strip(" -–,")
            break
    return normalize_name(name)


def same_map_subject(left: str, right: str) -> bool:
    if not left or not right:
        return False
    if names_same_site(left, right):
        return True
    left_words = left.split()
    right_words = right.split()
    if left_words == right_words[: len(left_words)]:
        extra = right_words[len(left_words) :]
    elif right_words == left_words[: len(right_words)]:
        extra = left_words[len(right_words) :]
    else:
        return False
    return bool(extra) and len(extra) <= 2 and all(word in GENERIC_NAME_TAILS for word in extra)


def map_subject(title: str) -> str | None:
    name = title.split(":", 1)[-1]
    name = re.sub(r"\.[A-Za-z0-9]{2,4}$", "", name).strip()
    matched = False
    for pattern in MAP_TITLE_PATTERNS:
        if pattern.match(name):
            name = pattern.sub("", name)
            matched = True
            break
    if not matched and not re.search(r"(?i)\b(map|karte|diagram|schema|plan)\b", title):
        return None
    if not matched:
        return None
    name = re.sub(r"(?i),?\s*(dive site|tauchplatz)$", "", name).strip(" -–,")
    key = normalize_name(name)
    return key or None


def attach_maps(catalog: Catalog, maps: list, stats: dict):
    by_name = {}
    for index, site in enumerate(catalog.sites):
        by_name.setdefault(site["name_key"], []).append(index)
    for item in maps:
        subject = item.get("name_key") or map_subject(item.get("title") or "")
        if not subject:
            continue
        file_key = map_file_subject(item.get("title") or "")
        if file_key and not same_map_subject(file_key, subject):
            stats["maps_subject_mismatch"] += 1
            continue
        hits = by_name.get(subject) or []
        country = (item.get("country") or "").strip().lower()
        if country:
            hits = [index for index in hits if (catalog.sites[index].get("country") or "").strip().lower() == country]
        if len(hits) != 1:
            stats["maps_ambiguous" if len(hits) > 1 else "maps_unmatched"] += 1
            continue
        site = catalog.sites[hits[0]]
        if site.get("dive_map_url"):
            stats["maps_already"] += 1
            continue
        site["dive_map_url"] = item.get("url")
        site["dive_map_attribution"] = "Wikimedia Commons"
        stats["maps_attached"] += 1


def apply_reviewed_maps(catalog: Catalog, stats: dict) -> None:
    stats["reviewed_attached"] = 0
    if not REVIEWED_MAPS_PATH.exists():
        return
    rows = json.loads(REVIEWED_MAPS_PATH.read_text())
    for row in rows:
        name_key = normalize_name(row.get("name") or "")
        country = (row.get("country") or "").strip().lower()
        url = (row.get("url") or "").strip()
        if not name_key or not url:
            continue
        hits = [
            site
            for site in catalog.sites
            if site["name_key"] == name_key
            and (not country or (site.get("country") or "").strip().lower() == country)
        ]
        lat = row.get("latitude")
        lon = row.get("longitude")
        if lat is not None and lon is not None and hits:
            hits = [
                site
                for site in hits
                if haversine_m((float(lat), float(lon)), (site["latitude"], site["longitude"])) <= 500
            ]
        if len(hits) != 1 or hits[0].get("dive_map_url"):
            continue
        hits[0]["dive_map_url"] = url
        hits[0]["dive_map_attribution"] = row.get("attribution") or "Wikimedia Commons"
        stats["reviewed_attached"] += 1


def load_reviewed_sites(catalog: Catalog, stats: dict) -> None:
    stats["reviewed_sites_added"] = 0
    if not REVIEWED_SITES_PATH.exists():
        return
    rows = json.loads(REVIEWED_SITES_PATH.read_text())
    for row in rows:
        map_url = (row.get("dive_map_url") or "").strip() or None
        site = make_site(
            name=row.get("name"),
            latitude=row.get("latitude"),
            longitude=row.get("longitude"),
            country=row.get("country"),
            region=row.get("region"),
            depth_max=row.get("depth_max"),
            site_types=row.get("site_types") or ["wreck"],
            source=str(row.get("source") or "reviewed")[:64],
            external_id=row.get("external_id"),
            source_url=row.get("source_url"),
            dive_map_url=map_url,
            dive_map_attribution=row.get("dive_map_attribution") if map_url else None,
            data_attribution=row.get("data_attribution"),
        )
        if site is None:
            continue
        if catalog.add(site):
            stats["reviewed_sites_added"] += 1
            continue
        catalog.enrich(
            site["latitude"],
            site["longitude"],
            site["name_key"],
            {
                "country": site["country"],
                "region": site["region"],
                "depth_max": site["depth_max"],
                "dive_map_url": site["dive_map_url"],
                "dive_map_attribution": site["dive_map_attribution"],
                "source_url": site["source_url"],
            },
        )


def commons_get(params: dict) -> dict:
    url = "https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode(params)
    request = urllib.request.Request(
        url,
        headers={"User-Agent": "DiveHubCatalog/1.0 (verified dive site maps)"},
    )
    for attempt in range(4):
        try:
            with urllib.request.urlopen(request, timeout=40) as response:
                return json.loads(response.read().decode())
        except urllib.error.HTTPError as exc:
            if exc.code != 429 or attempt == 3:
                raise
            time.sleep(12 + attempt * 8)
    raise RuntimeError("commons request failed")


def looks_like_dive_map(title: str) -> bool:
    text = title.lower()
    if any(word in text for word in ("banner", "portrait", "logo", "dive sites", "sites at")):
        return False
    if " and " in text and "map" in text:
        return False
    if any(phrase in text for phrase in ("site map", "sketch map", "dive map", "karte", "diagram")):
        return True
    stem = text.rsplit(".", 1)[0].strip()
    return stem.endswith(" map") or stem.endswith(" карта")


def load_map_progress(path: Path) -> dict:
    if not path.exists() or path.stat().st_size < 20:
        return {"done": False, "scanned": [], "maps": []}
    raw = json.loads(path.read_text())
    if isinstance(raw, list):
        return {"done": True, "scanned": [], "maps": raw}
    return {
        "done": bool(raw.get("done")),
        "scanned": list(raw.get("scanned") or []),
        "maps": list(raw.get("maps") or []),
    }


def save_map_progress(path: Path, progress: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(progress, ensure_ascii=False))


def fetch_commons_maps(path: Path) -> list:
    progress = load_map_progress(path)
    if progress["done"]:
        return progress["maps"]
    categories = []
    cont = {}
    while True:
        params = {
            "action": "query",
            "format": "json",
            "list": "allcategories",
            "acprefix": "Dive site",
            "aclimit": "500",
        }
        params.update(cont)
        payload = commons_get(params)
        for row in (payload.get("query") or {}).get("allcategories") or []:
            name = row.get("*") or ""
            if name.lower().startswith("dive site "):
                categories.append(name)
        cont = payload.get("continue") or {}
        if "continue" not in payload:
            break
        time.sleep(0.4)

    scanned = set(progress["scanned"])
    collected = progress["maps"]
    known = {item.get("name_key") for item in collected}
    for category in categories:
        if category in scanned:
            continue
        subject = normalize_name(category[len("Dive site ") :])
        payload = commons_get(
            {
                "action": "query",
                "format": "json",
                "list": "categorymembers",
                "cmtitle": "Category:" + category,
                "cmtype": "file",
                "cmlimit": "50",
            }
        )
        maps = [
            member.get("title") or ""
            for member in (payload.get("query") or {}).get("categorymembers") or []
            if looks_like_dive_map(member.get("title") or "")
        ]
        maps.sort(key=lambda title: (0 if "site map" in title.lower() else 1, len(title)))
        if maps and subject and subject not in known:
            filename = maps[0].split(":", 1)[-1].replace(" ", "_")
            collected.append(
                {
                    "title": maps[0],
                    "name_key": subject,
                    "url": "https://commons.wikimedia.org/wiki/Special:FilePath/"
                    + urllib.parse.quote(filename),
                }
            )
            known.add(subject)
        scanned.add(category)
        if len(scanned) % 25 == 0:
            save_map_progress(
                path,
                {"done": False, "scanned": sorted(scanned), "maps": collected},
            )
            print(f"commons {len(scanned)}/{len(categories)} maps {len(collected)}", flush=True)
        time.sleep(0.55)
    progress = {"done": True, "scanned": sorted(scanned), "maps": collected}
    save_map_progress(path, progress)
    return collected


def to_feature(site: dict) -> dict:
    return {
        "type": "Feature",
        "geometry": {
            "type": "Point",
            "coordinates": [site["longitude"], site["latitude"]],
        },
        "properties": {
            "name": site["name"],
            "country_name": site["country"],
            "sea_name": site["region"],
            "max_depth": site["depth_max"],
            "entry": "shore" if "shore" in site["site_types"] else ("boat" if "boat" in site["site_types"] else None),
            "environment": site["site_types"][0] if site["site_types"] else None,
            "topologies": site["site_types"],
            "source": site["source"],
            "external_id": site["external_id"],
            "source_url": site["source_url"],
            "dive_map_url": site["dive_map_url"],
            "dive_map_attribution": site["dive_map_attribution"],
            "data_attribution": site["data_attribution"],
            "tags": {
                "description": site["description"] or "",
                "thumbnail": site["photo_urls"][0] if site["photo_urls"] else "",
            },
        },
    }


def marker_fields(line: str) -> dict | None:
    if "{{marker" not in line.lower() or line.strip().startswith("<!--"):
        return None
    kind = re.search(r"\|\s*type\s*=\s*([A-Za-z]+)", line)
    lat = re.search(r"\|\s*lat\s*=\s*(-?\d+(?:\.\d+)?)", line)
    lon = re.search(r"\|\s*long\s*=\s*(-?\d+(?:\.\d+)?)", line)
    if not kind or not lat or not lon:
        return None
    raw_name = ""
    name_match = re.search(r"\|\s*name\s*=\s*(.*?)\s*\|\s*lat\s*=", line)
    if name_match:
        raw_name = name_match.group(1)
        raw_name = re.sub(r"\[\[[^\]|]+\|([^\]]+)\]\]", r"\1", raw_name)
        raw_name = re.sub(r"\[\[|\]\]", "", raw_name)
        raw_name = re.sub(r"''+", "", raw_name).strip()
    return {
        "kind": kind.group(1).lower(),
        "name": raw_name,
        "latitude": float(lat.group(1)),
        "longitude": float(lon.group(1)),
        "line": line,
    }


def depth_from_text(text: str):
    values = []
    for match in re.finditer(r"(\d+(?:\.\d+)?)\s*(?:&nbsp;)?\s*m\b", text, flags=re.I):
        value = float(match.group(1))
        if 1 <= value <= 120:
            values.append(value)
    return max(values) if values else None


def parse_wikivoyage_page(title: str, text: str) -> dict | None:
    if "/" not in title:
        return None
    if text.lstrip().upper().startswith("#REDIRECT"):
        return None
    parent, site_name = title.split("/", 1)
    region = WIKIVOYAGE_REGIONS.get(parent.strip())
    if "/" in site_name or region is None or not valid_name(site_name):
        return None
    if normalize_name(site_name) in {"dive sites", "gallery", "sites"}:
        return None
    markers = [marker_fields(line) for line in text.splitlines()]
    markers = [marker for marker in markers if marker]
    site_key = normalize_name(site_name)

    def marker_matches(marker: dict) -> bool:
        marker_key = normalize_name(marker["name"])
        return marker_key == site_key or same_map_subject(marker_key, site_key)

    named = [
        marker
        for marker in markers
        if marker["kind"] in {"listing", "do"} and marker_matches(marker)
    ]
    named_listings = [marker for marker in named if marker["kind"] == "listing"]
    chosen = (named_listings or named or [None])[0]
    if chosen is None:
        listings = [marker for marker in markers if marker["kind"] == "listing"]
        nominal = [marker for marker in listings if "nominal position" in marker["line"].lower()]
        if len(nominal) == 1:
            chosen = nominal[0]
        elif len(listings) == 1:
            chosen = listings[0]
        else:
            geo_match = re.search(r"\{\{geo\|(-?\d+(?:\.\d+)?)\|(-?\d+(?:\.\d+)?)", text)
            if geo_match and listings:
                geo_lat = float(geo_match.group(1))
                geo_lon = float(geo_match.group(2))
                if valid_coord(geo_lat, geo_lon) and all(
                    haversine_m((marker["latitude"], marker["longitude"]), (geo_lat, geo_lon)) <= 500
                    for marker in listings
                ):
                    chosen = {
                        "kind": "listing",
                        "name": site_name,
                        "latitude": geo_lat,
                        "longitude": geo_lon,
                        "line": listings[0]["line"],
                    }
    if chosen is None:
        geo_only = re.search(r"\{\{geo\|(-?\d+\.\d{3,})\|(-?\d+\.\d{3,})", text)
        if geo_only and geo_only.group(1).lstrip("-") != geo_only.group(2).lstrip("-"):
            lat_f = float(geo_only.group(1))
            lon_f = float(geo_only.group(2))
            if valid_coord(lat_f, lon_f):
                chosen = {
                    "kind": "listing",
                    "name": site_name,
                    "latitude": lat_f,
                    "longitude": lon_f,
                    "line": "",
                }
    if chosen is None:
        return None
    if not valid_coord(chosen["latitude"], chosen["longitude"]):
        return None
    geo = re.search(r"\{\{geo\|(-?\d+(?:\.\d+)?)\|(-?\d+(?:\.\d+)?)", text)
    if geo:
        geo_lat = float(geo.group(1))
        geo_lon = float(geo.group(2))
        if valid_coord(geo_lat, geo_lon):
            if haversine_m((chosen["latitude"], chosen["longitude"]), (geo_lat, geo_lon)) > 5000:
                return None
    depth_lines = [chosen["line"]]
    for marker in markers:
        if marker["kind"] != "do":
            continue
        marker_key = normalize_name(marker["name"])
        if marker_key == site_key or same_map_subject(marker_key, site_key):
            depth_lines.append(marker["line"])
    country, region_name = region
    return {
        "name": site_name.strip()[:255],
        "latitude": round(chosen["latitude"], 6),
        "longitude": round(chosen["longitude"], 6),
        "country": country,
        "region": region_name,
        "depth_max": depth_from_text("\n".join(depth_lines)),
        "page": title,
        "source_url": "https://en.wikivoyage.org/wiki/" + urllib.parse.quote(title.replace(" ", "_")),
    }


def index_display_name(marker: dict) -> str | None:
    display = (marker.get("name") or "").strip()
    if not display or "approximate" in marker["line"].lower():
        return None
    link = re.search(r"\[\[([^\]|#]+)", marker["line"])
    parent = ""
    if link:
        parent = link.group(1).rstrip("/").split("/")[-1].replace("_", " ").strip()
    words = normalize_name(display).split()
    specific = any(word not in INDEX_DIRECTIONS and word not in GENERIC_NAME_TAILS for word in words)
    if not specific and parent and normalize_name(parent) != normalize_name(display):
        display = f"{parent} — {display}"
    if not valid_name(display):
        return None
    return display


def parse_wikivoyage_index(title: str, text: str) -> list:
    region = WIKIVOYAGE_INDEX_REGIONS.get(title)
    if region is None:
        return []
    country, region_name = region
    page_url = "https://en.wikivoyage.org/wiki/" + urllib.parse.quote(title.replace(" ", "_"))
    sites = []
    seen = set()
    for line in text.splitlines():
        if "Diving the Cape Peninsula and False Bay/" not in line:
            continue
        marker = marker_fields(line)
        if marker is None or marker["kind"] == "gold":
            continue
        name = index_display_name(marker)
        if name is None or not valid_coord(marker["latitude"], marker["longitude"]):
            continue
        key = (normalize_name(name), round(marker["latitude"], 4), round(marker["longitude"], 4))
        if key in seen:
            continue
        seen.add(key)
        sites.append(
            {
                "name": name[:255],
                "latitude": round(marker["latitude"], 6),
                "longitude": round(marker["longitude"], 6),
                "country": country,
                "region": region_name,
                "depth_max": depth_from_text(marker["line"]),
                "page": f"{title}#{name}",
                "source_url": page_url,
            }
        )
    return sites


def wikivoyage_get(params: dict) -> dict:
    url = "https://en.wikivoyage.org/w/api.php?" + urllib.parse.urlencode(params)
    request = urllib.request.Request(url, headers={"User-Agent": "DiveHubCatalog/1.0 (wikivoyage dive sites)"})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(request, timeout=40) as response:
                return json.loads(response.read().decode())
        except urllib.error.HTTPError as exc:
            if exc.code != 429 or attempt == 3:
                raise
            time.sleep(15 + attempt * 10)
    raise RuntimeError("wikivoyage request failed")


def fetch_wikivoyage_sites(path: Path) -> list:
    if path.exists() and path.stat().st_size > 20:
        cached = json.loads(path.read_text())
        if isinstance(cached, dict) and cached.get("done") and cached.get("sites"):
            return list(cached["sites"])
    titles = []
    cont = {}
    while True:
        params = {
            "action": "query",
            "format": "json",
            "list": "allpages",
            "apprefix": "Diving ",
            "aplimit": "500",
            "apnamespace": "0",
        }
        params.update(cont)
        payload = wikivoyage_get(params)
        for row in (payload.get("query") or {}).get("allpages") or []:
            title = row.get("title") or ""
            parent = title.split("/", 1)[0]
            if "/" in title and parent in WIKIVOYAGE_REGIONS:
                titles.append(title)
        cont = payload.get("continue") or {}
        if "continue" not in payload:
            break
        time.sleep(0.4)
    sites = []
    for start in range(0, len(titles), 5):
        batch = titles[start : start + 5]
        payload = wikivoyage_get(
            {
                "action": "query",
                "format": "json",
                "prop": "revisions",
                "rvprop": "content",
                "rvslots": "main",
                "titles": "|".join(batch),
            }
        )
        for page in (payload.get("query") or {}).get("pages", {}).values():
            revisions = page.get("revisions") or [{}]
            slot = ((revisions[0].get("slots") or {}).get("main") or {})
            text = slot.get("content") or slot.get("*") or ""
            parsed = parse_wikivoyage_page(page.get("title") or "", text)
            if parsed:
                sites.append(parsed)
        if start % 25 == 0:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(json.dumps({"done": False, "sites": sites}, ensure_ascii=False))
            print(f"wikivoyage {min(start + 5, len(titles))}/{len(titles)} sites {len(sites)}", flush=True)
        time.sleep(0.8)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({"done": True, "sites": sites}, ensure_ascii=False))
    return sites


def map_url_for_name(maps: list, name_key: str) -> str | None:
    exact = []
    loose = []
    for item in maps:
        subject = item.get("name_key") or map_subject(item.get("title") or "")
        file_key = map_file_subject(item.get("title") or "")
        url = item.get("url")
        if not subject or not file_key or not url or not same_map_subject(file_key, subject):
            continue
        if subject == name_key:
            if url not in exact:
                exact.append(url)
        elif same_map_subject(subject, name_key):
            if url not in loose:
                loose.append(url)
    if len(exact) == 1:
        return exact[0]
    if not exact and len(loose) == 1:
        return loose[0]
    by_file = []
    for item in maps:
        file_key = map_file_subject(item.get("title") or "")
        url = item.get("url")
        if not file_key or not url:
            continue
        if file_key == name_key or same_map_subject(file_key, name_key):
            if url not in by_file:
                by_file.append(url)
    if len(by_file) == 1:
        return by_file[0]
    return None


def load_wikivoyage(
    path: Path,
    catalog: Catalog,
    maps: list,
    stats: dict,
    prefix: str = "wikivoyage",
    cache_only: bool = False,
) -> None:
    try:
        if cache_only:
            if not path.exists() or path.stat().st_size < 20:
                return
            payload = json.loads(path.read_text())
            rows = payload.get("sites") if isinstance(payload, dict) else payload
        else:
            rows = fetch_wikivoyage_sites(path)
    except Exception as exc:
        stats[f"{prefix}_error"] = str(exc)
        return
    stats[f"{prefix}_read"] = len(rows)
    for row in rows:
        name_key = normalize_name(row.get("name") or "")
        map_url = map_url_for_name(maps, name_key)
        site = make_site(
            name=row.get("name"),
            latitude=row.get("latitude"),
            longitude=row.get("longitude"),
            country=row.get("country"),
            region=row.get("region"),
            depth_max=row.get("depth_max"),
            source="wikivoyage",
            external_id=row.get("page"),
            source_url=row.get("source_url"),
            dive_map_url=map_url,
            dive_map_attribution="Wikimedia Commons" if map_url else None,
            data_attribution="Wikivoyage contributors, CC BY-SA 4.0",
            site_types=["reef"],
        )
        if site is None:
            stats[f"{prefix}_invalid"] += 1
            continue
        stats[f"{prefix}_kept"] += 1
        if catalog.add(site):
            stats[f"{prefix}_added"] += 1
            continue
        if catalog.enrich(
            site["latitude"],
            site["longitude"],
            site["name_key"],
            {
                "country": site["country"],
                "region": site["region"],
                "depth_max": site["depth_max"],
                "dive_map_url": site["dive_map_url"],
                "dive_map_attribution": site["dive_map_attribution"],
                "source_url": site["source_url"],
            },
        ):
            stats[f"{prefix}_enriched"] += 1
        else:
            stats[f"{prefix}_duplicate"] += 1


def load_resolved_sites(path: Path, catalog: Catalog, stats: dict) -> None:
    if not path.exists() or path.stat().st_size < 20:
        return
    rows = json.loads(path.read_text())
    for row in rows:
        map_url = row.get("dive_map_url") or None
        site = make_site(
            name=row.get("name"),
            latitude=row.get("latitude"),
            longitude=row.get("longitude"),
            country=row.get("country"),
            region=row.get("region"),
            description=row.get("description"),
            source="wikidata",
            external_id=row.get("qid"),
            source_url=row.get("source_url"),
            dive_map_url=map_url,
            dive_map_attribution="Wikimedia Commons" if map_url else None,
            data_attribution="Wikidata, CC0",
            site_types=["reef"],
        )
        if site is None:
            stats["resolved_invalid"] += 1
            continue
        if catalog.add(site):
            stats["resolved_added"] += 1
            continue
        if catalog.enrich(
            site["latitude"],
            site["longitude"],
            site["name_key"],
            {
                "country": site["country"],
                "region": site["region"],
                "description": site["description"],
                "dive_map_url": site["dive_map_url"],
                "dive_map_attribution": site["dive_map_attribution"],
                "source_url": site["source_url"],
            },
        ):
            stats["resolved_enriched"] += 1
        else:
            stats["resolved_duplicate"] += 1


def empty_stats() -> dict:
    keys = [
        "catalogue_read",
        "catalogue_kept",
        "catalogue_unverified",
        "catalogue_invalid",
        "catalogue_duplicate",
        "osm_read",
        "osm_kept",
        "osm_not_spot",
        "osm_invalid",
        "osm_duplicate",
        "osm_enriched",
        "ssi_read",
        "ssi_kept",
        "ssi_invalid",
        "ssi_duplicate",
        "maps_attached",
        "maps_ambiguous",
        "maps_unmatched",
        "maps_already",
        "maps_subject_mismatch",
        "reviewed_attached",
        "reviewed_sites_added",
        "resolved_added",
        "resolved_enriched",
        "resolved_duplicate",
        "resolved_invalid",
        "wikivoyage_read",
        "wikivoyage_kept",
        "wikivoyage_added",
        "wikivoyage_enriched",
        "wikivoyage_duplicate",
        "wikivoyage_invalid",
        "index_read",
        "index_kept",
        "index_added",
        "index_enriched",
        "index_duplicate",
        "index_invalid",
    ]
    return {key: 0 for key in keys}


def build(fetch_maps: bool = True) -> dict:
    stats = empty_stats()
    catalog = Catalog()
    load_catalogue(CATALOGUE_PATH, catalog, stats)
    load_ssi(SSI_PATH, catalog, stats)
    load_osm(OSM_PATH, catalog, stats)
    load_osm(CAPE_OSM_PATH, catalog, stats)
    load_resolved_sites(RESOLVED_PATH, catalog, stats)
    load_resolved_sites(WIKIDATA_CLASS_PATH, catalog, stats)
    maps = []
    if fetch_maps:
        try:
            maps = fetch_commons_maps(MAPS_PATH)
        except Exception as exc:
            stats["maps_error"] = str(exc)
            maps = load_map_progress(MAPS_PATH).get("maps") or []
    load_wikivoyage(WIKIVOYAGE_PATH, catalog, maps, stats)
    load_wikivoyage(WIKIVOYAGE_INDEX_PATH, catalog, maps, stats, prefix="index", cache_only=True)
    attach_maps(catalog, maps, stats)
    load_reviewed_sites(catalog, stats)
    apply_reviewed_maps(catalog, stats)
    features = [to_feature(site) for site in catalog.sites]
    OUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUT_PATH.write_text(
        json.dumps({"type": "FeatureCollection", "features": features}, ensure_ascii=False)
    )
    stats["written"] = len(features)
    stats["with_country"] = sum(1 for site in catalog.sites if site.get("country"))
    stats["with_depth"] = sum(1 for site in catalog.sites if site.get("depth_max") is not None)
    stats["with_map"] = sum(1 for site in catalog.sites if site.get("dive_map_url"))
    return stats


def self_test() -> None:
    catalog = Catalog()
    assert make_site(name="Wreck", latitude=1, longitude=1) is None
    assert make_site(name="Blue Hole", latitude=0, longitude=0) is None
    assert make_site(name="Blue Hole", latitude=28.5, longitude=34.5) is not None
    assert make_site(name="Titanic bow", latitude=41.73, longitude=-49.95) is None
    assert make_site(name="MS Estonia", latitude=59.38, longitude=21.68) is None
    assert make_site(name="Costa Concordia", latitude=42.36, longitude=10.92) is None
    assert make_site(name="USS Arizona Memorial", latitude=21.36, longitude=-157.95) is None
    assert make_site(name="Japanese aircraft carrier Shōhō", latitude=-16.12, longitude=151.91) is None
    assert make_site(name="SS Thistlegorm", latitude=27.81, longitude=33.92) is not None
    assert make_site(name="Restaurant Bellevue", latitude=46.5, longitude=9.8) is None
    assert make_site(name="Edmund Fitzgerald", latitude=46.998, longitude=-85.11) is None
    assert make_site(name="Lusitania", latitude=51.412, longitude=-8.548) is None
    assert make_site(name="Lusitania", latitude=51.049, longitude=1.3165, depth_max=24) is not None
    assert make_site(name="Chapel", latitude=9.07, longitude=123.26) is None
    first = make_site(
        name="Blue Hole",
        latitude=28.5000,
        longitude=34.5000,
        source="ssi",
        external_id="1",
    )
    second = make_site(
        name="Blue Hole",
        latitude=28.5002,
        longitude=34.5001,
        source="osm",
        external_id="node/2",
    )
    far = make_site(
        name="Blue Hole",
        latitude=16.1,
        longitude=108.2,
        source="osm",
        external_id="node/3",
    )
    assert catalog.add(first)
    assert not catalog.add(second)
    assert catalog.add(far)
    nearby = Catalog()
    barge = make_site(name="Glencairn Barge", latitude=-34.156583, longitude=18.441283, source="wd", external_id="a")
    garden = make_site(name="Glencairn Fan Garden", latitude=-34.156967, longitude=18.4402, source="wd", external_id="b")
    assert nearby.add(barge)
    assert nearby.add(garden)
    assert map_subject("File:Map of the dive site at Blue Hole.jpg") == "blue hole"
    assert map_subject("File:Clownfish.jpg") is None
    assert map_file_subject("File:Alpha Reef Map.png") == "alpha reef"
    assert map_file_subject("File:A-Frame site map.png") == "a frame"
    assert same_map_subject("pyramid reef", "pyramid")
    assert not same_map_subject("mont blanc reef", "finlay s deep")
    mismatch = Catalog()
    mismatch.add(make_site(name="Finlay's Deep", latitude=-34.2, longitude=18.4, source="wd", external_id="f"))
    mismatch_stats = empty_stats()
    attach_maps(
        mismatch,
        [{"title": "File:Mont Blanc Reef map.png", "name_key": "finlay s deep", "url": "https://example.test/wrong.png"}],
        mismatch_stats,
    )
    assert mismatch_stats["maps_subject_mismatch"] == 1
    assert mismatch.sites[0].get("dive_map_url") is None
    anvil = parse_wikivoyage_page(
        "Diving the Cape Peninsula and False Bay/Anvil Rock",
        "{{marker|type=listing|name=[[Diving the Cape Peninsula and False Bay/Anvil Rock|Anvil Rock]]|lat=-34.3703 |long=18.518167 |zoom=15}}\n"
        "{{marker|type=do|name=Anvil Rock Pinnacle|lat=-34.3703 |long=18.518167 |zoom=15}}: Depth 3&nbsp;m to about 31&nbsp;m.\n"
        "{{marker|type=vicinity|name=[[Diving the Cape Peninsula and False Bay/Choirboys Reef|Choirboys Reef]]|lat=-34.133417|long=18.7545|zoom=15}}\n"
        "{{geo|-34.370367|18.51835|zoom=13}}",
    )
    assert anvil["name"] == "Anvil Rock"
    assert anvil["latitude"] == -34.3703
    assert anvil["depth_max"] == 31
    assert anvil["country"] == "South Africa"
    assert parse_wikivoyage_page("Diving the Cape Peninsula and False Bay/Anvil Rock", "{{geo|0|0}}") is None
    richelieu = parse_wikivoyage_page(
        "Diving in Thailand/Richelieu Rock",
        "{{geo|9.362778|98.021944|zoom=11}}",
    )
    assert richelieu["name"] == "Richelieu Rock"
    assert richelieu["latitude"] == 9.362778
    assert richelieu["country"] == "Thailand"
    assert richelieu["depth_max"] is None
    assert parse_wikivoyage_page("Diving Aliwal Shoal/Chunnel", "{{geo|-30.4|30.9|zoom=12}}") is None
    assert (
        parse_wikivoyage_page(
            "Diving inland in South Africa/Wondergat",
            "{{geo|-26.869250|26.869250|zoom=14}}",
        )
        is None
    )
    cathedral = parse_wikivoyage_page(
        "Diving Aliwal Shoal/Cathedral",
        "{{marker|type=do|name=Cathedral|lat=-30.2644|long=30.82768}}\n{{geo|-30.2644|30.82768|zoom=12}}",
    )
    assert cathedral["latitude"] == -30.2644
    atlantis = parse_wikivoyage_page(
        "Diving the Cape Peninsula and False Bay/Atlantis Reef",
        "{{marker|type=listing|name=Pillars of Hercules|lat=-34.25125|long=18.483783|zoom=15}}: the nominal position for the site.\n"
        "{{marker|type=do|name=Santorini pinnacles|lat=-34.250616|long=18.482133}}",
    )
    assert atlantis["name"] == "Atlantis Reef"
    assert atlantis["latitude"] == -34.25125
    assert parse_wikivoyage_page(
        "Diving in Barbados/Cobblers Reef",
        "{{marker | name=Oistins | type=gold | lat=13.0633 | long=-59.5437 }}",
    ) is None
    rocks = parse_wikivoyage_page(
        "Diving the Cape Peninsula and False Bay/Random Rocks Reefs",
        "{{marker|type=listing|name=[[Diving the Cape Peninsula and False Bay/Random Rocks Reefs|Rudy's Random Rocks]]|lat=-34.188817|long=18.467283}}\n"
        "{{marker|type=listing|name=[[Diving the Cape Peninsula and False Bay/Random Rocks Reefs|Reef With No Name]]|lat=-34.189417|long=18.467583}}\n"
        "{{geo|-34.188817|18.467283}}",
    )
    assert rocks["name"] == "Random Rocks Reefs"
    assert rocks["latitude"] == -34.188817
    indexed = parse_wikivoyage_index(
        "Dive sites of the Cape Peninsula east coast",
        "* {{marker|type=maroon|name=[[Diving the Cape Peninsula and False Bay/Fish Hoek Reef|Fish Hoek Reef]]|lat=-34.1382|long=18.4446}}\n"
        "* {{marker|type=maroon|name=[[Diving the Cape Peninsula and False Bay/D-Frame|North reef]]|lat=-34.205333|long=18.464517}}\n"
        "* {{marker|type=maroon|name=[[Diving the Cape Peninsula and False Bay/Cement Barge|Quarry Barge]]|lat=-34.156416|long=18.441283}}: approximate\n"
        "* {{marker|type=gold|name=Slipway|lat=-34.1|long=18.4}}\n",
    )
    assert [row["name"] for row in indexed] == ["Fish Hoek Reef", "D-Frame — North reef"]
    assert indexed[0]["country"] == "South Africa"
    maps = [
        {
            "title": "File:Map of the dive site at Blue Hole.jpg",
            "url": "https://example.test/blue-hole-map.jpg",
        }
    ]
    stats = empty_stats()
    attach_maps(catalog, maps, stats)
    assert stats["maps_ambiguous"] == 1
    assert stats["maps_attached"] == 0
    solo = Catalog()
    solo.add(far)
    stats = empty_stats()
    attach_maps(solo, maps, stats)
    assert stats["maps_attached"] == 1
    assert solo.sites[0]["dive_map_url"].endswith("blue-hole-map.jpg")
    reviewed = Catalog()
    reviewed.add(make_site(name="SS Cape Matapan", latitude=-33.887, longitude=18.409, country="South Africa", source="t", external_id="1"))
    reviewed.add(make_site(name="Twin barges", latitude=-4.6, longitude=55.4, country="Seychelles", source="t", external_id="2"))
    apply_reviewed_maps(reviewed, empty_stats())
    assert reviewed.sites[0]["dive_map_url"].endswith("Cape_Matapan_wreck_map.png")
    assert reviewed.sites[1].get("dive_map_url") is None
    print("self-test ok")


if __name__ == "__main__":
    import sys

    if "--self-test" in sys.argv:
        self_test()
    else:
        result = build(fetch_maps="--no-maps" not in sys.argv)
        print(json.dumps(result, ensure_ascii=False, indent=2))
