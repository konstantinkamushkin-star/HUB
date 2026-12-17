# Maestro auth flows for DiveHub (iOS)

## Prerequisites

1. Maestro: `curl -Ls "https://get.maestro.mobile.dev" | bash` → `$HOME/.maestro/bin`
2. Boot Simulator, build & install Debug app (`appId`: **`Dive-Hub.ru`**)

```bash
xcodebuild -scheme DiveHub -configuration Debug \
  -destination 'platform=iOS Simulator,name=iPhone 17' \
  -derivedDataPath /tmp/DiveHubDerived build
xcrun simctl install booted /tmp/DiveHubDerived/Build/Products/Debug-iphonesimulator/DiveHub.app
export PATH="$PATH:$HOME/.maestro/bin"
maestro test e2e/maestro/auth/
```

## Flows (verified on iPhone 17 / iOS 26.2)

| File | Covers |
|------|--------|
| `helpers/reach_login.yaml` | Language → swipe onboarding → Login |
| `01_login_screen.yaml` | Login + Forgot link |
| `02_forgot_password_entry.yaml` | Forgot-password sheet |
| `03_register_entry.yaml` | Registration sheet |
| `04_login_empty_submit.yaml` | Empty Войти — no crash |
| `05_login_wrong_password.yaml` | Wrong password → localized error |

### Notes on flow 05

SwiftUI `TextField` does not reliably accept Maestro `inputText`. Flow 05 uses DEBUG launch arguments:

- `DH_UI_TEST_EMAIL` / `DH_UI_TEST_PASSWORD` — prefill
- `DH_UI_TEST_AUTOSUBMIT=1` — call `signIn()` after appear

Also fixed: login errors are applied on `MainActor` (otherwise UI may not show the message).

## Android

Change `appId` to `com.divehub.app` (or Play id) and mirror flows; install via `./gradlew :app:installDebug`.
