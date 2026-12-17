#!/usr/bin/env python3
"""
Verify critical auth-related string keys exist in every Android values-* locale
and that EN base does not accidentally omit RU-critical OTP error keys.

Usage:
  python3 scripts/verify-auth-locale-keys.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP_RES = ROOT / "DiveHubAndroid" / "app" / "src" / "main" / "res"
NAME_RE = re.compile(r'<string\s+name="([^"]+)"')

# Keys that must never be missing for auth UX (login / register / reset / OAuth errors).
CRITICAL_AUTH_KEYS = {
    "api_error_invalid_login",
    "api_error_invalid_verification_code",
    "api_error_verification_code_expired",
    "api_error_no_internet",
    "api_error_email_registered",
    "api_error_forbidden",
    "api_error_too_many_requests",
    "auth_verification_code",
    "auth_consent_required",
    "auth_err_valid_email",
    "auth_err_password_short",
    "auth_err_password_letter_digit",
    "force_password_change_title",
    "force_password_change_subtitle",
}


def keys_in(p: Path) -> set[str]:
    if not p.exists():
        return set()
    return set(NAME_RE.findall(p.read_text(encoding="utf-8")))


def main() -> int:
    base = APP_RES / "values" / "strings.xml"
    base_keys = keys_in(base)
    if not base_keys:
        print(f"No keys in {base}", file=sys.stderr)
        return 1

    missing_base = CRITICAL_AUTH_KEYS - base_keys
    failed = False
    if missing_base:
        failed = True
        print("CRITICAL keys missing from values/strings.xml:")
        for k in sorted(missing_base):
            print(f"  - {k}")

    for values_dir in sorted(APP_RES.glob("values-*")):
        xml = values_dir / "strings.xml"
        other = keys_in(xml)
        missing = CRITICAL_AUTH_KEYS - other
        if missing:
            failed = True
            print(f"\n=== {values_dir.name} missing critical auth keys ===")
            for k in sorted(missing):
                print(f"  - {k}")

    if failed:
        print("\nAuth locale check FAILED.", file=sys.stderr)
        return 1
    print(
        f"OK: {len(CRITICAL_AUTH_KEYS)} critical auth keys present in values "
        f"and all {len(list(APP_RES.glob('values-*')))} locale folders."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
