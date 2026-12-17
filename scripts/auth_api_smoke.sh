#!/usr/bin/env bash
# Smoke-test DiveHub auth HTTP surface.
# Usage: ./scripts/auth_api_smoke.sh [API_BASE]
# Default API_BASE=https://api.dive-hub.ru
set -euo pipefail

API_BASE="${1:-https://api.dive-hub.ru}"
API_BASE="${API_BASE%/}"

pass=0
fail=0

check() {
  local name="$1"
  local expect_re="$2" # regex of acceptable HTTP codes, e.g. '200|201'
  local method="$3"
  local path="$4"
  local data="${5:-}"
  local code
  if [[ -n "$data" ]]; then
    code=$(curl -sS -o /tmp/dh_auth_smoke.json -w "%{http_code}" -X "$method" \
      "${API_BASE}${path}" -H 'Content-Type: application/json' -d "$data" || echo "000")
  else
    code=$(curl -sS -o /tmp/dh_auth_smoke.json -w "%{http_code}" -X "$method" \
      "${API_BASE}${path}" || echo "000")
  fi
  if [[ "$code" =~ ^(${expect_re})$ ]]; then
    echo "PASS  $name (HTTP $code)"
    pass=$((pass + 1))
  else
    echo "FAIL  $name (expected HTTP ${expect_re}, got $code)"
    head -c 400 /tmp/dh_auth_smoke.json 2>/dev/null || true
    echo
    fail=$((fail + 1))
  fi
}

echo "Auth API smoke → ${API_BASE}"
check "health" "200" "GET" "/api/health"
check "login invalid credentials" "401" "POST" "/api/auth/login" \
  '{"email":"auth-smoke-nonexistent@example.com","password":"WrongPass1"}'
check "forgot-password anti-enumeration" "200|201" "POST" "/api/auth/forgot-password" \
  '{"email":"auth-smoke-nonexistent@example.com"}'
check "verify-reset-code unknown user" "404" "POST" "/api/auth/verify-reset-code" \
  '{"email":"auth-smoke-nonexistent@example.com","code":"000000"}'

echo
echo "Result: ${pass} passed, ${fail} failed"
[[ "$fail" -eq 0 ]]
