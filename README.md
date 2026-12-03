# HellDante 2.0

Native Android music player: Kotlin, Jetpack Compose, Media3 (ExoPlayer). Offline, no accounts, no network permission.

## Build the APK (GitHub Actions)

1. Push this folder to a GitHub repo (branch `main`).
2. Open **Actions → Build APK → Run workflow**. The APK appears under **Artifacts** as `HellDante-v2-apk`.
3. Install it on your phone (allow "install unknown apps").

No Gradle wrapper is committed; the workflow installs Gradle 8.10.2 itself. In Android Studio, open the folder and let it sync.

### Keep your data across updates (do this once)

Without a fixed signing key every CI build is signed differently, and Android will refuse to update over the previous install. Create a key once:

```
keytool -genkeypair -v -keystore helldante.jks -alias helldante -keyalg RSA -keysize 2048 -validity 36500
base64 -w0 helldante.jks   # copy the output
```

Add these repository secrets (Settings → Secrets and variables → Actions):
`KEYSTORE_BASE64` (the base64 output), `KEYSTORE_PASSWORD`, `KEY_ALIAS` (`helldante`), `KEY_PASSWORD`.
Keep `helldante.jks` somewhere safe; losing it means you can't update the app.

## Moving from v1

v1 was a web app, so v2 is a new install with its own storage. In v1 export a backup; in v2 go to Settings → Backup → Import. Favorites, playlists and play counts are matched by file path, then by file name.

## Layout

- `data/` MediaStore scanner, tag reader + cache, artwork loader, settings, user data, sorting, haptics
- `player/` Media3 service and a state-backed controller
- `ui/` theme system, components, screens, sheets, now playing
