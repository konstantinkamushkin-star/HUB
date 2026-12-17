#!/bin/bash
# Opens DiveHub iOS project cleanly in Xcode (fixes stale window / wrong folder open).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PROJECT="$ROOT/DiveHub.xcodeproj"

echo "Closing Xcode if running..."
osascript -e 'tell application "Xcode" to quit' 2>/dev/null || true
sleep 2

if [[ ! -f "$ROOT/ThirdParty/GoogleSignIn-iOS/Package.swift" ]]; then
  echo "Cloning local GoogleSignIn-iOS 9.1.0..."
  mkdir -p "$ROOT/ThirdParty"
  git clone --depth 1 --branch 9.1.0 \
    https://github.com/google/GoogleSignIn-iOS.git "$ROOT/ThirdParty/GoogleSignIn-iOS"
fi

echo "Refreshing Swift packages (see scripts/fix-xcode-packages.sh if GoogleSignIn is missing)..."
xcodebuild -resolvePackageDependencies -project "$PROJECT" >/dev/null
chmod -R u=rwX,go=rX "$PROJECT/project.xcworkspace/xcshareddata/swiftpm" 2>/dev/null || true

echo "Opening $PROJECT"
open "$PROJECT"
