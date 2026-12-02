#!/usr/bin/env bash
# Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
# Headless build of Starhold in a plain Linux container (no Android Studio, no PICO plugin):
#   1. install the Android SDK command-line tools and Gradle (cached on /data when writable),
#   2. download the HYG star database and cut it to the stars within 25 pc (ci/HygSubset.java),
#   3. run the JVM unit tests (including a report of the real catalogue's encounters) and assemble the
#      debug APK against PICO Spatial SDK 6.3.4,
#   4. if that build fails, try again against SDK 6.2.8 so the two error lists can be compared,
#   5. on any outcome, write logs, the APK, the data report and a javap dump of the PICO SDK API to $OUT.
# Every stage logs "STAGE <name> rc=<n>" to $OUT/steps.txt and the script keeps going.
set -u
SRC=${SRC:-/work}
OUT=${OUT:-/out}
mkdir -p "$OUT"
STEPS="$OUT/steps.txt"
: > "$STEPS"
log() { echo "$*" | tee -a "$STEPS"; }

CACHE=/data/pico-cache
if ! (mkdir -p "$CACHE" && touch "$CACHE/.w") 2>/dev/null; then CACHE="$HOME/pico-cache"; mkdir -p "$CACHE"; fi
log "CACHE $CACHE"
export ANDROID_HOME="$CACHE/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$CACHE/gradle-home"
GRADLE_VER=8.10.2
GRADLE="$CACHE/gradle-$GRADLE_VER/bin/gradle"
CMDLINE_ZIP=commandlinetools-linux-11076708_latest.zip
java -version 2>&1 | head -1 | tee -a "$STEPS"

# --- toolchain ---
if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
  mkdir -p "$ANDROID_HOME/cmdline-tools"
  curl -fsSL -o /tmp/cl.zip "https://dl.google.com/android/repository/$CMDLINE_ZIP" \
    && unzip -q /tmp/cl.zip -d /tmp/cl && rm -rf "$ANDROID_HOME/cmdline-tools/latest" \
    && mv /tmp/cl/cmdline-tools "$ANDROID_HOME/cmdline-tools/latest"
  log "STAGE cmdline-tools rc=$?"
fi
SDKM="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
# Standard Android SDK licence acceptance for a CI build (Google's Android SDK licence).
yes 2>/dev/null | "$SDKM" --licenses > "$OUT/sdk_licenses.txt" 2>&1
"$SDKM" "platforms;android-35" "build-tools;35.0.0" "platform-tools" > "$OUT/sdkmanager.txt" 2>&1
log "STAGE sdk-packages rc=$?"
if [ ! -x "$GRADLE" ]; then
  curl -fsSL -o /tmp/g.zip "https://services.gradle.org/distributions/gradle-$GRADLE_VER-bin.zip" \
    && unzip -q /tmp/g.zip -d "$CACHE"
  log "STAGE gradle-download rc=$?"
fi

# --- project copy ---
rm -rf /tmp/sh && cp -r "$SRC" /tmp/sh
rm -rf /tmp/sh/app/build /tmp/sh/build /tmp/sh/.gradle
echo "sdk.dir=$ANDROID_HOME" > /tmp/sh/local.properties

# --- data: HYG database (CC BY-SA 4.0), cut to 25 pc ---
ASSETS=/tmp/sh/app/src/main/assets
mkdir -p "$ASSETS" "$OUT/data"
SUBSET="$ASSETS/hyg_25pc.csv"
if [ -s "$SRC/app/src/main/assets/hyg_25pc.csv" ]; then
  log "STAGE catalogue-bundled-in-repo rc=0"
else
  HYG=/tmp/hyg.csv
  SOURCE=""
  # Current release (v4.4) lives on Codeberg behind Git LFS; fall back to the archived GitHub copy (v4.1).
  if curl -fsSL --retry 2 -o /tmp/hyg.csv.gz "https://codeberg.org/astronexus/hyg/media/branch/main/data/hyg/CURRENT/hyg_v44.csv.gz" \
     && gzip -t /tmp/hyg.csv.gz 2>/dev/null && gzip -dc /tmp/hyg.csv.gz > "$HYG" && [ "$(wc -l < "$HYG")" -gt 100000 ]; then
    SOURCE="HYG v4.4, https://codeberg.org/astronexus/hyg (data/hyg/CURRENT/hyg_v44.csv.gz)"
  else
    curl -fsSL --retry 3 -o "$HYG" "https://raw.githubusercontent.com/astronexus/HYG-Database/main/hyg/CURRENT/hygdata_v41.csv"
    SOURCE="HYG v4.1, https://github.com/astronexus/HYG-Database (hyg/CURRENT/hygdata_v41.csv)"
  fi
  log "STAGE catalogue-download rc=$? rows=$(($(wc -l < "$HYG" 2>/dev/null || echo 1) - 1)) source=$SOURCE"
  echo "$SOURCE" > "$OUT/data/SOURCE.txt"
  sha256sum "$HYG" | tee -a "$STEPS" "$OUT/data/SOURCE.txt"
  head -c 2000 "$HYG" > "$OUT/data/hyg_head.txt"
  java "$SRC/ci/HygSubset.java" "$HYG" "$SUBSET" 25 > "$OUT/data/subset_stats.txt" 2>&1
  log "STAGE catalogue-subset rc=$?"
  cat "$OUT/data/subset_stats.txt" | grep -v '^header' | tee -a "$STEPS"
fi
cp "$SUBSET" "$OUT/data/" 2>/dev/null
sha256sum "$SUBSET" 2>/dev/null | tee -a "$STEPS"

# --- tests + build (primary: SDK 6.3.4 from gradle.properties) ---
( cd /tmp/sh && "$GRADLE" --no-daemon --console=plain :app:testDebugUnitTest ) > "$OUT/test.txt" 2>&1
RC_T=$?
log "STAGE unit-tests rc=$RC_T"
mkdir -p "$OUT/test-results"
cp -r /tmp/sh/app/build/test-results/testDebugUnitTest/. "$OUT/test-results/" 2>/dev/null
grep -hoE 'tests="[0-9]+" skipped="[0-9]+" failures="[0-9]+" errors="[0-9]+"' "$OUT"/test-results/*.xml 2>/dev/null | tee -a "$STEPS"
grep -hE '^(e|w): ' "$OUT/test.txt" > "$OUT/test_compile_messages.txt" 2>/dev/null
cp /tmp/sh/app/build/starhold-data-report.txt "$OUT/data/" 2>/dev/null && log "data report written"

( cd /tmp/sh && "$GRADLE" --no-daemon --console=plain :app:assembleDebug ) > "$OUT/build.txt" 2>&1
RC_B=$?
log "STAGE assembleDebug sdk=6.3.4 rc=$RC_B"
grep -E '^e: ' "$OUT/build.txt" > "$OUT/compile_errors.txt" 2>/dev/null
grep -E '^w: ' "$OUT/build.txt" > "$OUT/compile_warnings.txt" 2>/dev/null
log "compile errors: $(wc -l < "$OUT/compile_errors.txt") warnings: $(wc -l < "$OUT/compile_warnings.txt")"
grep -E 'Could not (resolve|find)|What went wrong' -A4 "$OUT/build.txt" > "$OUT/build_failure_summary.txt" 2>/dev/null

mkdir -p "$OUT/apk"
APK=$(ls /tmp/sh/app/build/outputs/apk/debug/*.apk 2>/dev/null | head -1)
if [ -n "$APK" ]; then
  cp "$APK" "$OUT/apk/starhold-debug.apk"
  sha256sum "$OUT/apk/starhold-debug.apk" | tee -a "$STEPS"
  ls -l "$OUT/apk/starhold-debug.apk" | tee -a "$STEPS"
  "$ANDROID_HOME/build-tools/35.0.0/aapt2" dump badging "$APK" > "$OUT/apk/badging.txt" 2>&1
  unzip -l "$APK" > "$OUT/apk/listing.txt" 2>&1
fi
MM=$(find /tmp/sh/app/build/intermediates -path '*merged_manifest*' -name AndroidManifest.xml 2>/dev/null | head -1)
[ -n "$MM" ] && cp "$MM" "$OUT/apk/merged_AndroidManifest.xml"

# --- fallback: the same source against SDK 6.2.8, only when 6.3.4 failed ---
RC_F=skipped
if [ "$RC_B" != "0" ]; then
  ( cd /tmp/sh && "$GRADLE" --no-daemon --console=plain -PspatialBom=6.2.8 :app:assembleDebug ) > "$OUT/build-6.2.8.txt" 2>&1
  RC_F=$?
  log "STAGE assembleDebug sdk=6.2.8 rc=$RC_F"
  grep -E '^e: ' "$OUT/build-6.2.8.txt" > "$OUT/compile_errors-6.2.8.txt" 2>/dev/null
  log "compile errors (6.2.8): $(wc -l < "$OUT/compile_errors-6.2.8.txt")"
  APK=$(ls /tmp/sh/app/build/outputs/apk/debug/*.apk 2>/dev/null | head -1)
  [ -n "$APK" ] && cp "$APK" "$OUT/apk/starhold-debug-sdk6.2.8.apk"
fi

# --- javap dump of the PICO SDK API actually resolved (to fix compile errors next iteration) ---
mkdir -p "$OUT/api" /tmp/api
find "$GRADLE_USER_HOME/caches/modules-2/files-2.1" -path '*com.pico.spatial*' -name '*.aar' 2>/dev/null | while read -r AAR; do
  NAME=$(basename "$AAR" .aar)
  D=/tmp/api/$NAME; mkdir -p "$D"
  (cd "$D" && unzip -q -o "$AAR" classes.jar AndroidManifest.xml 2>/dev/null)
  [ -f "$D/AndroidManifest.xml" ] && cp "$D/AndroidManifest.xml" "$OUT/api/$NAME.AndroidManifest.xml"
  [ -f "$D/classes.jar" ] || continue
  unzip -Z1 "$D/classes.jar" | grep '\.class$' | grep -v '\$[0-9]' | sed 's/\.class$//; s#/#.#g' > "$OUT/api/$NAME.classes.txt"
  grep -v '^$' "$OUT/api/$NAME.classes.txt" | xargs -r -n 200 javap -public -cp "$D/classes.jar" > "$OUT/api/$NAME.api.txt" 2>&1
  log "api $NAME classes=$(wc -l < "$OUT/api/$NAME.classes.txt")"
done

du -sh "$CACHE" 2>/dev/null | tee -a "$STEPS"
log "RESULT tests=$RC_T build=$RC_B fallback=$RC_F"
exit 0
