# Screenshot QA matrix (Android ↔ iOS 1.2+)

Side-by-side checklist before Play Store release. Capture **iOS simulator** and **Android emulator** at **1280×2778** (or device-native) in **RU + EN**, **light + dark**.

## Chrome gate (automated)

| Check | Status | Date |
|-------|--------|------|
| `python3 DiveHubAndroid/scripts/check-diver-ios-chrome.py` | ☑ pass | 2026-07-21 |
| `./gradlew :app:compileDebugKotlin` | ☑ BUILD SUCCESSFUL | 2026-07-21 |
| Dark-aware IosChrome / IosComponents tokens | ☑ | 2026-07-21 |
| No Material TopAppBar / FilterChip / OutlinedButton / elevated Cards in UI dirs | ☑ | 2026-07-21 |

Human pixel QA below still required for copy/layout fine-tuning.

## Diver shell

| # | Screen | iOS reference | Android route | Chrome | RU | EN | Light | Dark |
|---|--------|---------------|---------------|--------|----|----|-------|------|
| 1 | Explore list | `ExploreView` | Tab 0 | ☑ | ☐ | ☐ | ☐ | ☐ |
| 2 | Explore map | `ExploreMapView` | Map fullscreen | ☑ | ☐ | ☐ | ☐ | ☐ |
| 3 | Feed | `FeedView` | Tab 1 | ☑ | ☐ | ☐ | ☐ | ☐ |
| 4 | Logbook | `LogbookTabView` | Tab 2 | ☑ | ☐ | ☐ | ☐ | ☐ |
| 5 | Social | `SocialTabView` | Tab 4 | ☑ | ☐ | ☐ | ☐ | ☐ |
| 6 | Trips hub | `UserTripsHubView` | Tab 3 | ☑ | ☐ | ☐ | ☐ | ☐ |
| 7 | Chat hub | `ChatHubView` | Tab 5 | ☑ | ☐ | ☐ | ☐ | ☐ |
| 8 | Dive Editor | `DiveEditorTabView` | Tab 6 (flag) | ☑ | ☐ | ☐ | ☐ | ☐ |
| 9 | Profile | `ProfileTabView` | Tab 7/8 | ☑ | ☐ | ☐ | ☐ | ☐ |
| 10 | Settings | `SettingsViews` | Inner → Settings | ☑ | ☐ | ☐ | ☐ | ☐ |

## Auth & onboarding

| # | Screen | Android | Chrome | RU | EN |
|---|--------|---------|--------|----|----|
| 11 | Login + Google consent | `LoginScreen` | ☑ | ☐ | ☐ |
| 12 | Register | `RegisterScreen` | ☑ | ☐ | ☐ |
| 13 | Partner registration | `PartnerRegistrationScreen` | ☑ | ☐ | ☐ |
| 14 | Profile onboarding | `ProfileOnboardingScreen` | ☑ | ☐ | ☐ |

## Booking & public

| # | Screen | Android | Chrome | RU | EN |
|---|--------|---------|--------|----|----|
| 15 | Booking wizard (5 steps) | `BookingWizardScreen` | ☑ | ☐ | ☐ |
| 16 | Booking confirmation | `BookingConfirmationScreen` | ☑ | ☐ | ☐ |
| 17 | Public dive center | `DiveCenterPublicRoute` | ☑ | ☐ | ☐ |
| 18 | Public shop | `ShopPublicRoute` | ☑ | ☐ | ☐ |
| 19 | Trips list + import URL | `TripsScreens` | ☑ | ☐ | ☐ |

## Partner shells

| Role | Tabs to verify | Chrome | Pixel QA |
|------|----------------|--------|----------|
| Dive-center admin | Configurable carousel (dashboard, explore, feed, courses, trips, photo, services, chats, profile) | ☑ | ☐ |
| Instructor | Dashboard, Schedule, Photo, Profile | ☑ | ☐ |
| Shop | Dashboard, My shop, Products, Orders, Analytics, Profile | ☑ | ☐ |
| Super admin | Web panel, Profile | ☑ | ☐ |
| Inventory | Dashboard / list / maintenance / reports | ☑ | ☐ |

## Deep links (both platforms)

| URI | Expected |
|-----|----------|
| `divehub://explore` | Explore tab |
| `divehub://map` | Explore + fullscreen map |
| `divehub://feed` | Feed tab |
| `divehub://chat?peerType=dive_center&peerId=…` | Chat tab + business chat |
| `divehub://trip/{id}` | Trip detail |
| `divehub://dive_center/{id}` | Public center |

## CI gates

```bash
python3 DiveHubAndroid/scripts/check-diver-ios-chrome.py   # exit 0
python3 DiveHubAndroid/scripts/verify-locale-string-keys.py   # exit 0
cd DiveHubAndroid && ./gradlew :app:compileDebugKotlin       # BUILD SUCCESSFUL
```

## Play Store assets

See [PlayStore/README.md](../PlayStore/README.md). Reuse creative from `AppStore/` where dimensions match.
