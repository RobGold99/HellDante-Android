# HellDante — Android APK (built by GitHub)

This repo = your Vercel web app (root `index.html`, `logo.svg`, …) + an Android wrapper.
Vercel keeps serving the web app as before. GitHub Actions turns the **same** `index.html` into an APK
(`scripts/patch_index.py` adds the Android parts automatically), so after any web edit just push and rebuild.

## Get the APK
1. Push this folder to GitHub (include the hidden `.github` folder).
2. **Actions** tab → **Build APK** → **Run workflow** (also runs on every push).
3. Open the finished run → download artifact **HellDante-apk** → install `app-debug.apk`.

## What's native
- Scans the phone's music library directly (MediaStore): titles, artists, albums, genres, cover art, ≥30 s filter
- Library kept between launches, rescans silently on open
- Background / screen-off playback via a foreground service + notification controls (prev / play-pause / next)
- Android back button, backup via share sheet, fully offline

## Local build (optional)
Node 20+, JDK 21, Android SDK: `npm install && npm run apk`

Package id: `com.helldante.app`. Debug APK is fine for personal use; Play Store needs a signed release.
