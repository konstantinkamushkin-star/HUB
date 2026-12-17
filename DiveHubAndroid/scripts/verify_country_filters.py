#!/usr/bin/env python3
"""Verify dive-site country filter + RU localization against prod API."""
from __future__ import annotations

import json
import re
import subprocess
import sys
import tempfile
import unicodedata
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

API = "https://api.dive-hub.ru/api"

JAVA_SRC = r"""
import java.util.*;
import java.text.Normalizer;
import java.nio.file.*;
import java.util.stream.*;

public class CountryVerify {
  static final Map<String,String> OVERRIDES = Map.ofEntries(
    Map.entry("éire / ireland","IE"), Map.entry("éire/ireland","IE"), Map.entry("eire / ireland","IE"),
    Map.entry("éire","IE"), Map.entry("eire","IE"),
    Map.entry("españa","ES"), Map.entry("espana","ES"), Map.entry("hrvatska","HR"), Map.entry("italia","IT"),
    Map.entry("new zealand / aotearoa","NZ"), Map.entry("new zealand/aotearoa","NZ"), Map.entry("aotearoa","NZ"),
    Map.entry("norge","NO"), Map.entry("österreich","AT"), Map.entry("osterreich","AT"), Map.entry("papua niugini","PG"),
    Map.entry("russian federation","RU"), Map.entry("россия","RU"), Map.entry("russia","RU"),
    Map.entry("schweiz/suisse/svizzera/svizra","CH"), Map.entry("schweiz","CH"), Map.entry("suisse","CH"), Map.entry("svizzera","CH"),
    Map.entry("viti","FJ"), Map.entry("türkiye","TR"), Map.entry("turkiye","TR"), Map.entry("turkey","TR"),
    Map.entry("south korea","KR"), Map.entry("north korea","KP"), Map.entry("iran","IR"), Map.entry("syria","SY"),
    Map.entry("taiwan","TW"), Map.entry("hong kong","HK"), Map.entry("macau","MO"), Map.entry("macao","MO"),
    Map.entry("vietnam","VN"), Map.entry("viet nam","VN"), Map.entry("laos","LA"), Map.entry("moldova","MD"),
    Map.entry("czech republic","CZ"), Map.entry("czechia","CZ"), Map.entry("ivory coast","CI"),
    Map.entry("côte d'ivoire","CI"), Map.entry("cote d'ivoire","CI"), Map.entry("cape verde","CV"), Map.entry("cabo verde","CV"),
    Map.entry("eswatini","SZ"), Map.entry("swaziland","SZ"), Map.entry("north macedonia","MK"), Map.entry("myanmar","MM"),
    Map.entry("burma","MM"), Map.entry("timor-leste","TL"), Map.entry("east timor","TL"), Map.entry("micronesia","FM"),
    Map.entry("united states","US"), Map.entry("usa","US"), Map.entry("united kingdom","GB"), Map.entry("uk","GB"),
    Map.entry("uae","AE"), Map.entry("united arab emirates","AE"),
    Map.entry("antigua & barbuda","AG"), Map.entry("st. kitts & nevis","KN"), Map.entry("st kitts & nevis","KN"),
    Map.entry("st. lucia","LC"), Map.entry("st lucia","LC"), Map.entry("st. vincent & grenadines","VC"),
    Map.entry("st vincent & grenadines","VC"), Map.entry("trinidad & tobago","TT"),
    Map.entry("são tomé & príncipe","ST"), Map.entry("sao tome & principe","ST"),
    Map.entry("bonaire","BQ"), Map.entry("caribbean netherlands","BQ"), Map.entry("sint maarten","SX"), Map.entry("st. maarten","SX"),
    Map.entry("british virgin islands","VG"), Map.entry("u.s. virgin islands","VI"), Map.entry("us virgin islands","VI"),
    Map.entry("puerto rico","PR"), Map.entry("french polynesia","PF"), Map.entry("new caledonia","NC"),
    Map.entry("réunion","RE"), Map.entry("reunion","RE"), Map.entry("guadeloupe","GP"), Map.entry("martinique","MQ"),
    Map.entry("bermuda","BM"), Map.entry("cayman islands","KY"), Map.entry("cook islands","CK"), Map.entry("aruba","AW"),
    Map.entry("curaçao","CW"), Map.entry("curacao","CW"), Map.entry("saint martin","MF"), Map.entry("saint lucia","LC"),
    Map.entry("saint kitts and nevis","KN")
  );

  static String norm(String s) { return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," "); }
  static String canon(String name) {
    String s = norm(name).replace("&","and").replaceAll("\\bst\\.?\\b","saint")
      .replaceAll("[^\\p{L}\\p{N} ]+"," ").replaceAll("\\s+"," ").trim();
    return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+","");
  }
  static void put(Map<String,String> m, String alias, String iso) {
    if (alias==null || alias.isBlank()) return;
    m.put(norm(alias), iso);
    m.put(canon(alias), iso);
  }
  static String isoFor(String stored, Map<String,String> map) {
    String t = stored.trim();
    if (t.length()==2) return t.toUpperCase(Locale.ROOT);
    String iso = map.get(norm(t));
    if (iso==null) iso = map.get(canon(t));
    return iso;
  }
  static boolean mostlyLatin(String s) {
    int letters=0,latin=0;
    for (int i=0;i<s.length();i++) {
      if (Character.isLetter(s.charAt(i))) {
        letters++;
        if (s.charAt(i) < 0x400) latin++;
      }
    }
    return letters==0 || (latin*1.0/letters) > 0.85;
  }
  public static void main(String[] args) throws Exception {
    Map<String,String> map = new LinkedHashMap<>();
    for (String iso : Locale.getISOCountries()) {
      String en = new Locale("", iso).getDisplayCountry(Locale.ENGLISH);
      if (en != null && !en.isBlank()) put(map, en, iso);
    }
    OVERRIDES.forEach((k,v) -> put(map, k, v));
    Locale ru = new Locale("ru");
    List<String> countries = Files.readAllLines(Path.of(args[0]));
    for (String raw : countries) {
      String iso = isoFor(raw, map);
      String label = iso==null ? raw : new Locale("", iso).getDisplayCountry(ru);
      if (label==null || label.isBlank()) label = raw;
      boolean bad = label.equals(raw) || (mostlyLatin(label) && mostlyLatin(raw) && label.equalsIgnoreCase(raw));
      System.out.println((bad ? "FAIL" : "OK") + "\t" + raw + "\t" + label + "\t" + (iso==null ? "" : iso));
    }
  }
}
"""


def fetch_json(url: str) -> dict:
    with urllib.request.urlopen(url, timeout=25) as resp:
        return json.load(resp)


def explore_total(country: str) -> int:
    import time

    url = f"{API}/v1/dive-sites/explore?country={urllib.parse.quote(country)}&limit=1&page=1"
    for attempt in range(8):
        try:
            return int(fetch_json(url).get("total") or 0)
        except urllib.error.HTTPError as err:
            if err.code == 429 and attempt < 7:
                time.sleep(1.5 * (attempt + 1))
                continue
            raise
    return 0


def run_localization_check(countries: list[str]) -> tuple[list[tuple[str, str, str]], list[tuple[str, str, str]]]:
    with tempfile.TemporaryDirectory() as td:
        td_path = Path(td)
        (td_path / "CountryVerify.java").write_text(JAVA_SRC, encoding="utf-8")
        countries_file = td_path / "countries.txt"
        countries_file.write_text("\n".join(countries), encoding="utf-8")
        subprocess.run(["javac", str(td_path / "CountryVerify.java")], check=True)
        proc = subprocess.run(
            ["java", "-cp", str(td_path), "CountryVerify", str(countries_file)],
            capture_output=True,
            text=True,
            check=True,
        )
    ok, fail = [], []
    for line in proc.stdout.splitlines():
        status, raw, label, iso = (line.split("\t") + ["", "", "", ""])[:4]
        if status == "OK":
            ok.append((raw, label, iso))
        else:
            fail.append((raw, label, iso))
    return ok, fail


def main() -> int:
    print("=== Fetch country lists (prod API) ===")
    ds = fetch_json(f"{API}/v1/dive-sites/countries")["data"]
    dc = fetch_json(f"{API}/v1/dive-centers/countries")["data"]
    sh = fetch_json(f"{API}/v1/shops/countries")["data"]
    print(f"dive-sites: {len(ds)}, dive-centers: {len(dc)}, shops: {len(sh)}")

    print("\n=== RU localization (mirrors Android CountryDisplayNames) ===")
    ok, fail = run_localization_check(sorted(set(ds)))
    print(f"OK: {len(ok)}/{len(ds)}, FAIL: {len(fail)}/{len(ds)}")
    if fail:
        print("Unlocalized:")
        for raw, label, iso in fail:
            print(f"  {raw!r} -> {label!r} (iso={iso})")
    else:
        for raw, label, _ in ok[:10]:
            print(f"  {raw} -> {label}")
        print("  ...")

    print("\n=== Ghost countries (in /countries but explore total=0) ===")
    import time

    ghosts: list[str] = []
    for i, c in enumerate(ds):
        if explore_total(c) == 0:
            ghosts.append(c)
        if i + 1 < len(ds):
            time.sleep(0.35)
    ghosts.sort()
    print(f"ghosts: {len(ghosts)}/{len(ds)}")
    belarus_ghost = "Belarus" in ghosts
    print(f"Belarus is ghost: {belarus_ghost}")
    if ghosts:
        _, ghost_labels = run_localization_check(ghosts[:15])
        print("Sample ghosts (client filter removes these):")
        for raw, label, _ in ghost_labels:
            print(f"  {raw} -> {label}")

    print("\n=== Shop logo http smoke ===")
    shops = fetch_json(f"{API}/v1/shops/explore?limit=100")["data"]
    http_logos = [
        u for s in shops if s.get("photoUrls") for u in s["photoUrls"] if str(u).startswith("http://")
    ]
    print(f"http:// logos in first 100 shops: {len(http_logos)}")
    if http_logos:
        sample = http_logos[0]
        req = urllib.request.Request(sample, headers={"User-Agent": "Mozilla/5.0 DiveHub/1.0"})
        with urllib.request.urlopen(req, timeout=10) as r:
            print(f"  http GET OK: {sample[:72]}... ({r.status})")

    print("\n=== RESULT ===")
    real_fail = [
        (raw, label, iso)
        for raw, label, iso in fail
        if not (raw == "Россия" and label == "Россия")
    ]
    if real_fail:
        print("FAIL: localization gaps remain")
        for raw, label, iso in real_fail:
            print(f"  {raw!r} -> {label!r} (iso={iso})")
        return 1
    print("PASS: all dive-site countries localize to RU")
    if belarus_ghost:
        print("PASS: Belarus is ghost — Android client filter will hide it")
    print(f"NOTE: {len(ghosts)} ghost countries still in API until backend deploy")
    return 0


if __name__ == "__main__":
    sys.exit(main())
