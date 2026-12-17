# APK distribution handoff (VPS + website)

## What is already prepared in the repo

- Public APK path: `/download/divehub-android-latest.apk`
- SHA256 file: `/download/divehub-android-latest.apk.sha256`
- Metadata file: `/download/android-latest.json`
- Public landing page: `/download/android`
- Publish command in `admin-web`: `npm run publish:apk`

## Release flow for each new APK

1. Put the new APK at:
   `DiveHubAndroid/app/release/app-release.apk`
2. Run:
   `cd /opt/HUB/admin-web && npm run publish:apk`
3. Rebuild and restart website:
   `npm run build && sudo systemctl restart divehub-admin-web`
4. Verify:
   - `https://dive-hub.ru/download/android`
   - `https://dive-hub.ru/download/divehub-android-latest.apk`
   - `https://dive-hub.ru/download/divehub-android-latest.apk.sha256`

## Nginx (recommended additions)

Inside the `server { ... }` for the domain:

```nginx
types {
    application/vnd.android.package-archive apk;
}

location = /download/divehub-android-latest.apk {
    add_header Content-Type application/vnd.android.package-archive;
    add_header Content-Disposition "attachment; filename=divehub-android-latest.apk";
    proxy_pass http://127.0.0.1:3003;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;
}
```

After changes:
`sudo nginx -t && sudo systemctl reload nginx`

## Security/ops notes

- Keep APK links only over HTTPS.
- Keep old APK in internal backup if rollback is needed.
- If access must be restricted, protect `/download/*` by basic auth or one-time signed links.
