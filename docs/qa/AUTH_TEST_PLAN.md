# DiveHub Auth — Deep Test Plan (iOS + Android)

> Цель: вход, регистрация, OAuth, сброс пароля и пост-логин гейты работают **одинаково предсказуемо** на обеих ОС, во всех поддерживаемых локалях и на широком спектре устройств/регионов.
>
> Владелец: Mobile QA + Engineering  
> Связанные артефакты: `e2e/maestro/auth/`, `DiveHubTests/Auth/`, `DiveHubAndroid/.../auth/`, `backend/src/auth/*.spec.ts`, `scripts/auth_*.sh|py`

---

## 1. Scope

| Область | iOS | Android | Backend |
|---------|-----|---------|---------|
| Email login | ✅ | ✅ | `/api/auth/login` |
| Email register + consent | ✅ | ✅ | `/api/auth/register` |
| Forgot / verify / reset password | ✅ | ✅ | forgot / verify-reset-code / reset-password |
| Force password change (`mustChangePassword`) | ✅ | ✅ | `/api/auth/change-password` |
| Sign in with Apple | ✅ | limited / N/A UI | `/api/auth/apple` |
| Google Sign-In | ✅ | ✅ | `/api/auth/google` |
| Private Relay / Hide My Email | ✅ critical | via Apple account email | mail forward |
| Session restore / refresh / logout | ✅ | ✅ | refresh |
| Post-login: splash → onboarding / PRO welcome | ✅ | ✅ | profile flags |

**Вне scope этого плана:** партнёрская регистрация дайв-центра (отдельный suite), admin portal TOTP.

---

## 2. Environments

| Env | API | Notes |
|-----|-----|-------|
| Production | `https://api.dive-hub.ru` | Smoke only; no destructive mass register |
| Staging / local | compose on VPS or laptop | Full E2E with mail catcher if available |
| DEBUG builds | same prod API today | Use dedicated QA accounts from `USERS.md` |

**Accounts:** never use end-user credentials from support chats in automated suites. Prefer QA fixtures / disposable `+tag@` addresses.

---

## 3. Locale & region matrix (обязательный)

### 3.1 App languages (оба OS)

| Code | Language | RTL | Priority |
|------|----------|-----|----------|
| `ru` | Русский | no | P0 |
| `en` | English | no | P0 |
| `es` | Español | no | P1 |
| `de` | Deutsch | no | P1 |
| `fr` | Français | no | P1 |
| `zh` | 中文 | no | P1 |
| `ar` | العربية | **yes** | P0 (layout) |

Для каждой локали проверить:

1. Все строки auth **на языке UI** (нет сырого Nest English: `Invalid verification code`, `Unauthorized`, …).
2. Обрезка / переносы на узких экранах (SE / small Android).
3. RTL: зеркалирование back/cancel, progress, SecureField alignment.
4. Смена языка в Settings mid-session → Login/Forgot перерисовываются.

**Автоматика:**  
`python3 DiveHubAndroid/scripts/verify-locale-string-keys.py`  
`python3 scripts/verify-auth-locale-keys.py`

### 3.2 Device region / storefront / network

| Region profile | Что проверить |
|----------------|---------------|
| RU (MSK, ru_RU) | SMTP delivery `@gmail.com` / `@mail.ru` / Yandex; Apple Private Relay → Gmail |
| EU (de_DE / fr_FR) | GDPR consent copy; Google OAuth client; date formats after login |
| US (en_US) | Apple / Google OAuth; iCloud Hide My Email |
| ME (ar_SA) | RTL + Arabic digits optional |
| Airplane / captive portal | Offline errors localized; no hang on login button |
| VPN / slow 3G | Timeouts, retry, no double-submit register |

---

## 4. Device matrix

### 4.1 iOS (Simulator + physical)

| Device class | Examples | Priority |
|--------------|----------|----------|
| Small | iPhone SE (3rd) | P0 |
| Standard | iPhone 15 / 16 | P0 |
| Large Dynamic Island | iPhone 16 Pro Max | P1 |
| iPad | iPad (10th) / mini | P1 (sheet + keyboard) |
| OS floor | iOS 16.6 | P0 |
| OS latest | current GM | P0 |
| Appearance | Light / Dark | P0 |
| Text size | Default / XXXL Accessibility | P1 |
| Biometrics UI | Face ID enrolled / not | P2 (future Face ID login) |

### 4.2 Android (Emulator + physical)

| Device class | Examples | Priority |
|--------------|----------|----------|
| Low-end | API 26–28, 720p | P0 |
| Mid | Pixel 6 / API 34 | P0 |
| Fold / tablet | optional | P2 |
| OEM | Samsung One UI, Xiaomi MIUI | P1 (autofill / Google) |
| OS floor | API 26 | P0 |
| OS latest | API 35/36 | P0 |
| Appearance | Light / Dark / system | P0 |
| Font scale | 1.0 / 1.3 / 1.5 | P1 |
| Google Play Services | present / missing | P0 for Google button |

**«Абсолютно все устройства» на практике:** P0 matrix каждый релиз; P1 на release candidate; P2 nightly / pre-App Store.

---

## 5. Functional suites (детальные кейсы)

### A. Email login

| ID | Case | Expect |
|----|------|--------|
| A1 | Valid email+password | Tokens saved; splash → home/onboarding |
| A2 | Wrong password | Localized invalid credentials; no token |
| A3 | Unknown email | Same generic message (no enumeration) |
| A4 | Empty fields | Field-level / form errors |
| A5 | Trim / case email | `User@Mail.com` works |
| A6 | Offline | Localized no-internet |
| A7 | `mustChangePassword=true` | Force change screen before app |
| A8 | Keyboard Done / IME action | Submits login |

### B. Registration

| ID | Case | Expect |
|----|------|--------|
| B1 | Valid + consent accepted | Account created; PRO trial welcome if applicable |
| B2 | Consent unchecked | Blocked with localized message |
| B3 | Duplicate email | Localized already exists |
| B4 | Weak password (`12345678`, `password`, short) | Client reject before API |
| B5 | Valid `Az272854!` | Accepted |
| B6 | Cyrillic-only letters + digits | Rejected (Latin policy) |
| B7 | Legal links Privacy / Agreement | Open correct locale URL |

### C. Forgot password (3 steps)

| ID | Case | Expect |
|----|------|--------|
| C1 | Send code to valid email | Step 2; countdown; success only on step 2 |
| C2 | Unknown email | Still “success” (anti-enumeration); verify fails later |
| C3 | Code with spaces `1 8 4 1 2 3` | Accepted after normalize |
| C4 | Wrong code | Localized **Неверный код…** (не English) |
| C5 | Expired code (>15 min) | Localized expired; HTTP 410 path |
| C6 | Resend invalidates previous | Old code fails; new works |
| C7 | Private Relay address shown | Hint about Apple ID inbox (Gmail/iCloud) |
| C8 | New password step: empty confirm | Explicit error on tap (button not silently disabled) |
| C9 | Success | Clear alert / success → back to login; can sign in |
| C10 | Stale “code sent” on password step | Must **not** appear |

### D. OAuth

| ID | Case | Expect |
|----|------|--------|
| D1 | Google cancel | No crash; stay on login |
| D2 | Google success + consent | Account linked / created |
| D3 | Apple (iOS) Hide My Email | Account email = relay; reset mail arrives in real inbox |
| D4 | Apple second login without email claim | Same user via `appleSub` |
| D5 | Consent sheet cancel | Abort OAuth |

### E. Session / security

| ID | Case | Expect |
|----|------|--------|
| E1 | Kill app after login | Session restored |
| E2 | Logout | Tokens cleared; login shown |
| E3 | Refresh after expiry | Transparent re-auth or login |
| E4 | Deleted / banned account | Localized block |

### F. Parity iOS ↔ Android

Для каждого P0 кейса A–C: одинаковый validation outcome и один и тот же semantic error key (см. unit tests `AuthValidation`).

---

## 6. Automation layers (реализовано)

| Layer | Path | Runs in CI? |
|-------|------|-------------|
| Shared password/OTP utils (API) | `backend/src/auth/auth-password.util.spec.ts` | ✅ `npm test` |
| iOS unit | `DiveHubTests/Auth/AuthValidationTests.swift` | ✅ optional macOS job / local Xcode |
| Android unit | `app/src/test/.../AuthValidationTest.kt` | ✅ `./gradlew :app:testDebugUnitTest` |
| Locale keys (all) | `DiveHubAndroid/scripts/verify-locale-string-keys.py` | ✅ |
| Locale keys (auth-critical) | `scripts/verify-auth-locale-keys.py` | ✅ |
| API smoke | `scripts/auth_api_smoke.sh` | workflow_dispatch / nightly |
| Maestro UI | `e2e/maestro/auth/*.yaml` | manual / device farm |

---

## 7. Manual release gate (checklist)

Перед App Store / Play upload:

- [ ] P0 devices × `{ru,en,ar}` × `{light,dark}`: A1, A2, B1, B4, C1, C4, C8, C9
- [ ] iOS Apple Hide My Email end-to-end once
- [ ] Android Google Sign-In on Play Services device
- [ ] Offline login error localized
- [ ] `scripts/auth_api_smoke.sh` green against target API
- [ ] Unit tests green (backend + Android; iOS on Mac)

Шаблон отчёта: `docs/qa/AUTH_TEST_REPORT_TEMPLATE.md`

---

## 8. Known risk areas (регрессии)

1. Nest English messages leaking through `serverErrorWithDetail`.
2. OTP keyed by typed email vs DB email / Private Relay confusion.
3. Resend invalidates code while user reads old mail.
4. Success banner leaking across Forgot Password steps.
5. Disabled primary button with empty confirm → “ничего не происходит”.
6. Policy mismatch: Unicode `.isLetter()` vs Latin `a-zA-Z` (fixed via shared `AuthValidation`).

---

## 9. Roadmap

| Phase | Deliverable |
|-------|-------------|
| **Now (done in repo)** | Plan + unit parity + locale scripts + Maestro stubs + CI hooks |
| Next | Compose UI tests with `testTag`; XCUITest target; mail-hog staging |
| Later | BrowserStack / Firebase Test Lab matrix; Face ID / PIN login |

---

## 10. How to run

```bash
# Backend unit
cd backend && npm test -- --testPathPattern=auth-password

# Android unit
cd DiveHubAndroid && ./gradlew :app:testDebugUnitTest

# Locale
python3 DiveHubAndroid/scripts/verify-locale-string-keys.py
python3 scripts/verify-auth-locale-keys.py

# API smoke (read-only + disposable flows if env set)
./scripts/auth_api_smoke.sh https://api.dive-hub.ru

# Maestro (device/simulator with app installed)
maestro test e2e/maestro/auth/
```

iOS:

```bash
xcodebuild test -scheme DiveHub -destination 'platform=iOS Simulator,name=iPhone 16' -only-testing:DiveHubTests/AuthValidationTests
```
