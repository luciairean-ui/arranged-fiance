#!/bin/bash
# Builds the installable APK without the Android SDK or Gradle.
# Needs: apt install aapt apksigner zipalign dalvik-exchange; a JDK; ANDROID_JAR = org.robolectric:android-all 14 from Maven Central.
# KEYSTORE must stay the same file for every release, or phones refuse the update. It is not in this public repo.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:?}" "${KEYSTORE:?}" "${KEYSTORE_PASS:?}" "${VERSION:?whole number, higher than the last release}"
OUT=${OUT:-build}; rm -rf "$OUT"; mkdir -p "$OUT"/{gen,classes,assets/www/social,assets/www/img/arranged}
cp -r ../social/{index.html,icon.svg,manifest.json,av} "$OUT/assets/www/social/"
for c in lil may rose taem dao ja fern; do cp ../img/arranged/${c}_*.webp "$OUT/assets/www/img/arranged/"; done
cp ../img/arranged/loc_*.webp "$OUT/assets/www/img/arranged/"
aapt package -f -m -J "$OUT/gen" -M AndroidManifest.xml -S res -A "$OUT/assets" -I "$ANDROID_JAR" -0 webp \
  --min-sdk-version 26 --target-sdk-version 34 --version-code "$VERSION" --version-name "1.$VERSION" -F "$OUT/a.apk"
javac -nowarn --release 8 -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT/classes" $(find src "$OUT/gen" -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output="$OUT/classes.dex" "$OUT/classes"
(cd "$OUT" && aapt add a.apk classes.dex >/dev/null)
zipalign -f -p 4 "$OUT/a.apk" "$OUT/b.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASS --min-sdk-version 26 --out "$OUT/lomwong.apk" "$OUT/b.apk"
apksigner verify --verbose --min-sdk-version 26 "$OUT/lomwong.apk" | head -5
