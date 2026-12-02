#!/usr/bin/env bash
# Generates the Android project, drops in the native music/background-playback code, icons and permissions.
set -euo pipefail
cd "$(dirname "$0")/.."
# Rebuild the Android web bundle from the repo-root web app (the same files Vercel serves)
mkdir -p www
if [ -f index.html ]; then
  python3 scripts/patch_index.py index.html www/index.html
  cp logo.svg manifest.webmanifest www/ 2>/dev/null || true
  [ -d fonts ] && cp -r fonts www/ || true
fi
[ -d node_modules ] || npm install
[ -d android ] || npx cap add android
PKG_DIR=android/app/src/main/java/com/helldante/app
mkdir -p "$PKG_DIR"
cp native/*.java "$PKG_DIR/"
python3 scripts/patch_manifest.py
mkdir -p resources && node scripts/make-icons.js && npx @capacitor/assets generate --android --assetPath resources || echo "icon generation skipped"
npx cap sync android
echo "Done. Build with: cd android && ./gradlew assembleDebug"
echo "APK: android/app/build/outputs/apk/debug/app-debug.apk"
