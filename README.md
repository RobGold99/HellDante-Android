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
- `data/Smart.kt` taste score, similarity, generated mixes, listening stats (all on-device)
- `ui/` theme system, components, screens, sheets, now playing, stats

## 2.1 notes

- **Mixes** (Home → Made for you): Daily Mix, On repeat, Rediscover, time-of-day rotation, Fresh finds, top-genre and top-artist mixes. Seeded by the calendar day, so they stay put until tomorrow or until you refresh. Long-press a mix or open ⋮ → Save as playlist to keep one. Any song: ⋮ → Start song mix.
- **Stats** (Home → chart icon): minutes, plays, new finds, skips, top artists/songs/genres, peak hour, weekday pattern, streak. Built from `history.log` in app storage (last 20,000 sessions). Included in Backup export.
- **Tags**: format and quality tags (FLAC, hi-res, MP3 kbps) come from the file extension plus a background tag read. "Needs tags" under Library → Playlists lists songs with no artist or album. File names like `01 - Artist - Title [site.com]` are cleaned when the tags are empty.
