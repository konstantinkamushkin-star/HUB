# Firebase setup (Android)

`app/google-services.json` covers Firebase project **hip-shard-486811-m5** (GCP number **226473319509**) with two Android apps:

| Package | Use | Firebase app id |
|---------|-----|-----------------|
| `com.divehub.app` | Local / debug | `1:226473319509:android:f9901a582834cee5ef48dc` |
| `app.divehub.android` | Play Store release | `1:226473319509:android:9406fa0e137b6e81ef48dc` |

## Android OAuth client (required for Google Sign-In)

Firebase SHA-1 alone is **not enough** — Google Play Services needs an **Android OAuth client** in the same GCP project as the Web client. If `oauth_client` has no `client_type: 1` for the package+SHA of the installed build, Sign-In fails with `DEVELOPER_ERROR (10)` (often surfaces as a silent return to the login screen).

### Debug / local (`com.divehub.app`)

1. [Create Android OAuth client](https://console.cloud.google.com/auth/clients/create?project=hip-shard-486811-m5) → type **Android**
2. Package name: `com.divehub.app`
3. SHA-1 (debug keystore): `EE:1B:E2:28:12:1C:E1:7D:E3:E7:6C:59:BA:9C:22:F8:88:04:20:2B`
4. If OAuth consent is in **Testing**, add your Gmail under [Test users](https://console.cloud.google.com/apis/credentials/consent?project=hip-shard-486811-m5)

```bash
keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android | grep SHA1
```

### Play Store (`app.divehub.android`) — required for real users

Play App Signing re-signs the AAB. You need **both**:

1. **Upload key** SHA-1 (from your release keystore / local `app-release.apk`):  
   `4D:51:BF:A4:BE:A5:2E:72:77:10:D0:70:A8:CB:9F:83:B7:92:9D:71`
2. **App signing key** SHA-1 from Play Console → DiveHub → **App signing** → *App signing key certificate*

Then for **each** SHA:

1. Firebase → Project settings → Android app **`app.divehub.android`** → Add fingerprint  
   (upload key is already added; paste **App signing** SHA-1 if missing)
2. [Create Android OAuth client](https://console.cloud.google.com/auth/clients/create?project=hip-shard-486811-m5) → type **Android**
   - Package: `app.divehub.android`
   - SHA-1: that fingerprint
3. Publish OAuth consent to **Production** (or add every tester Gmail while in Testing)
4. Refresh config and ship a new Play build:

```bash
cd DiveHubAndroid && ./scripts/fetch-google-services.sh
./gradlew :app:bundleRelease
```

Without the **App signing** SHA OAuth client, Google Sign-In works on your machine (debug/upload signing) but fails for Play Store installs.

## Web client ID (Google Sign-In id token audience)

Already in `values/strings.xml` as `google_oauth_web_client_id`:

`226473319509-oaft2fhli97cafcihpgon2hqfc092iau.apps.googleusercontent.com`

Backend `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_IDS` must include this Web client id.

## Re-download config after Firebase changes

```bash
cd DiveHubAndroid && ./scripts/fetch-google-services.sh
```

(requires `gcloud auth login` with project owner access)

Or: [Firebase Console](https://console.firebase.google.com/project/hip-shard-486811-m5/settings/general) → Your apps → download and merge both Android configs into `app/google-services.json`.

## Rebuild after config change

```bash
cd DiveHubAndroid && ./gradlew :app:installDebug
# Play:
cd DiveHubAndroid && ./gradlew :app:bundleRelease
```
