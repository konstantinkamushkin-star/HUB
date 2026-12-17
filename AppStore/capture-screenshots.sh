#!/usr/bin/env bash
# Съёмка скриншотов для слота «6,5"» (1284×2778) в App Store Connect.
# Требуется: Xcode, симулятор iPhone Pro Max, схема DiveHub (DEBUG).
#
# 1) Экран входа — обычный запуск.
# 2) Обзор и остальные вкладки — режим DEBUG: переменная DH_APPSTORE_SCREENSHOTS=1
#    (через префикс SIMCTL_CHILD_ для simctl launch).

set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DERIVED="${DERIVED:-/tmp/DiveHubDerivedDataScreenshots}"
DEVICE="${DEVICE:-iPhone 17 Pro Max}"
BUNDLE_ID="Dive-Hub.ru"
RAW="$ROOT/AppStore/screenshots"
OUT="$ROOT/AppStore/iphone-6_5"

mkdir -p "$RAW" "$OUT"

echo "==> Сборка (симулятор)…"
xcodebuild -project "$ROOT/DiveHub.xcodeproj" -scheme DiveHub -destination "platform=iOS Simulator,name=$DEVICE" -derivedDataPath "$DERIVED" build -quiet

APP="$DERIVED/Build/Products/Debug-iphonesimulator/DiveHub.app"
if [[ ! -d "$APP" ]]; then
  echo "Не найден $APP" >&2
  exit 1
fi

xcrun simctl install booted "$APP" || true

resize_to_slot() {
  local src="$1"
  local dst="$2"
  sips -z 2778 1284 "$src" --out "$dst" >/dev/null
  echo "  → $dst ($(sips -g pixelWidth -g pixelHeight "$dst" 2>/dev/null | paste -sd ' ' -))"
}

snap() {
  local name="$1"
  xcrun simctl io booted screenshot "$RAW/${name}.png"
  resize_to_slot "$RAW/${name}.png" "$OUT/${name}-1284x2778.png"
}

echo ""
echo "==> 1/6 Экран входа (убедитесь, что открыт Login, не онбординг)."
xcrun simctl terminate booted "$BUNDLE_ID" 2>/dev/null || true
xcrun simctl launch booted "$BUNDLE_ID" >/dev/null
sleep 2
read -r -p "Настройте экран входа и нажмите Enter…"
snap "01-login"

echo ""
echo "==> 2/6 Обзор (авто: DEBUG-обход логина)."
xcrun simctl terminate booted "$BUNDLE_ID" 2>/dev/null || true
SIMCTL_CHILD_DH_APPSTORE_SCREENSHOTS=1 xcrun simctl launch booted "$BUNDLE_ID" >/dev/null
sleep 2
snap "02-explore"

prompt_tab() {
  local idx="$1"
  local title_ru="$2"
  local fname="$3"
  echo ""
  read -r -p "==> ${idx}/6 Переключитесь на «${title_ru}», подождите загрузки, Enter…"
  snap "$fname"
}

prompt_tab 3 "Лента" "03-feed"
prompt_tab 4 "Логбук" "04-logbook"
prompt_tab 5 "Соцсеть" "05-social"
prompt_tab 6 "Профиль" "06-profile"

echo ""
echo "Готово. Загрузите PNG из:"
echo "  $OUT"
echo ""
echo "Иконка 1024 (без прозрачности) для ручной загрузки / проверки:"
echo "  $ROOT/AppStore/AppIcon-1024-for-App-Store-Connect.png"
