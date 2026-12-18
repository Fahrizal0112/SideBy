#!/usr/bin/env bash
# Rilis versi baru Sideby: build APK, timpa Sideby-Phone.apk, push source, upload ke GitHub Releases.
# Pemakaian:  ./release.sh "catatan perubahan singkat"
# Sebelumnya naikkan versionCode & versionName di mobile/build.gradle.kts.
set -euo pipefail
cd "$(dirname "$0")"

NOTES="${1:-Pembaruan Sideby}"
VERSION=$(grep -E 'versionName *=' mobile/build.gradle.kts | head -1 | sed -E 's/.*"([^"]+)".*/\1/')
TAG="v$VERSION"

if gh release view "$TAG" >/dev/null 2>&1; then
  echo "Rilis $TAG sudah ada. Naikkan versionName/versionCode dulu." >&2
  exit 1
fi

./gradlew :mobile:assembleDebug -q
cp mobile/build/outputs/apk/debug/mobile-debug.apk Sideby-Phone.apk

# Pengaman: APK dengan kunci tanda tangan berbeda tidak bisa memperbarui aplikasi yang sudah terpasang.
APKSIGNER="${ANDROID_HOME:-$HOME/Library/Android/sdk}/build-tools/34.0.0/apksigner"
if [ -x "$APKSIGNER" ] && [ -f signing-cert.sha256 ]; then
  CERT="$("$APKSIGNER" verify --print-certs Sideby-Phone.apk | awk '/certificate SHA-256 digest/ {print $NF; exit}')"
  if [ "$CERT" != "$(tr -d '[:space:]' < signing-cert.sha256)" ]; then
    echo "BERHENTI: kunci tanda tangan APK ($CERT) berbeda dengan yang tercatat di signing-cert.sha256." >&2
    echo "Rilis ini tidak akan bisa memperbarui aplikasi di HP. Pulihkan kunci yang benar dulu." >&2
    exit 1
  fi
fi

git add -A
git commit -m "Rilis $TAG: $NOTES" || true
git push origin main

gh release create "$TAG" Sideby-Phone.apk --title "Sideby $VERSION" --notes "$NOTES"
echo "Selesai: $TAG terbit. Aplikasi di HP akan menawarkan update saat dibuka."
