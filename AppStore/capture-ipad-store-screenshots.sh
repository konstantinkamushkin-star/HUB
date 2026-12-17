#!/usr/bin/env bash
# Скриншоты 2064×2752 для App Store (iPad Pro 13") — реальный симулятор, без ресайза iPhone.
# 1) Соберите под симулятор: Product → Destination → iPad Pro 13-inch → Run (или xcodebuild ниже).
# 2) Запустите этот скрипт, переходите по экранам в Simulator, после каждого экрана жмите Enter.

set -euo pipefail

UDID="${UDID:-0A8EA72E-891B-4BA8-B460-90720288314D}" # iPad Pro 13-inch (M5); подставьте свой из: xcrun simctl list devices available
OUT_DIR="${OUT_DIR:-$(cd "$(dirname "$0")" && pwd)/ipad-13_marketing-ru-sim}"
BUNDLE_ID="Dive-Hub.ru"

find_app() {
  find "${HOME}/Library/Developer/Xcode/DerivedData" -name "DiveHub.app" \
    -path "*/Debug-iphonesimulator/*" -type d 2>/dev/null | head -1
}

APP="$(find_app || true)"
if [[ -z "${APP:-}" || ! -d "$APP" ]]; then
  echo "Не найден DiveHub.app в DerivedData. Соберите проект для Simulator (Debug):"
  echo "  cd $(cd "$(dirname "$0")/.." && pwd)"
  echo "  xcodebuild -scheme DiveHub -destination 'platform=iOS Simulator,name=iPad Pro 13-inch (M5),OS=latest' -configuration Debug build"
  exit 1
fi

mkdir -p "$OUT_DIR"
echo "Используется: $APP"
echo "Папка: $OUT_DIR"
echo ""

xcrun simctl boot "$UDID" 2>/dev/null || true
open -a Simulator
sleep 2
xcrun simctl install "$UDID" "$APP"
xcrun simctl launch "$UDID" "$BUNDLE_ID" || true
sleep 2

names=(
  "01-login"
  "02-explore-list"
  "03-feed"
  "04-logbook"
  "05-social"
  "06-chat"
  "07-photo-editor"
  "08-profile"
  "09-splash-brand"
  "10-explore-map"
)

for n in "${names[@]}"; do
  read -r -p "Перейдите к экрану «${n}», затем Enter для сохранения… " _
  f="$OUT_DIR/${n}-2064x2752-ru.png"
  xcrun simctl io "$UDID" screenshot "$f"
  sips -g pixelWidth -g pixelHeight "$f" | tail -2
  echo "→ $f"
  echo ""
done

echo "Готово. Загрузите PNG из: $OUT_DIR"
