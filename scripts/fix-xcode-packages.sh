#!/bin/bash
# Fixes "Missing package product 'GoogleSignIn'" — uses local ThirdParty/GoogleSignIn-iOS.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PROJECT="$ROOT/DiveHub.xcodeproj"
LOCAL_PKG="$ROOT/ThirdParty/GoogleSignIn-iOS"
SWIFTPM_DIR="$PROJECT/project.xcworkspace/xcshareddata/swiftpm"

echo "==> Ensure local GoogleSignIn-iOS 9.1.0"
mkdir -p "$ROOT/ThirdParty"
if [[ ! -f "$LOCAL_PKG/Package.swift" ]]; then
  git clone --depth 1 --branch 9.1.0 \
    https://github.com/google/GoogleSignIn-iOS.git "$LOCAL_PKG"
fi

echo "==> Quit Xcode"
osascript -e 'tell application "Xcode" to quit' 2>/dev/null || true
sleep 2

echo "==> Clear DerivedData for DiveHub"
rm -rf ~/Library/Developer/Xcode/DerivedData/DiveHub-*

echo "==> Resolve packages"
mkdir -p "$SWIFTPM_DIR"
chmod -R u=rwX,go=rX "$SWIFTPM_DIR" 2>/dev/null || true
cd "$ROOT"
xcodebuild -resolvePackageDependencies -project DiveHub.xcodeproj

echo "==> Verify build"
xcodebuild -project DiveHub.xcodeproj -scheme DiveHub \
  -destination 'platform=iOS Simulator,name=iPhone 17' \
  -quiet build

echo ""
echo "OK. Opening Xcode..."
open "$PROJECT"
echo "In Xcode: Product > Clean Build Folder (Shift+Cmd+K), then Run (Cmd+R)."
