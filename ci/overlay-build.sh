#!/usr/bin/env bash
# Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
# Overlay build, used by the AI agents that develop Starhold: the sealed build box only sees a small folder of
# changed files, so this script downloads the published repo at a pinned commit, lays the changed files over
# it, records exactly what was overlaid, and then runs the normal headless build (ci/build-headless.sh).
#   BASE_REPO  owner/name on GitHub          (default munimtechnologies/starhold)
#   BASE_SHA   commit the changes apply to    (default below; the commit the overlay was written against)
#   OVERLAY    folder holding the changed files at their repo paths (default /work)
set -u
BASE_REPO=${BASE_REPO:-munimtechnologies/starhold}
BASE_SHA=${BASE_SHA:-ac8a36fcdde9ddbb8caa0076785d2fd0d8a9315d}
OVERLAY=${OVERLAY:-/work}
OUT=${OUT:-/out}
mkdir -p "$OUT"
REPORT="$OUT/overlay.txt"
: > "$REPORT"

rm -rf /tmp/base && mkdir -p /tmp/base
curl -fsSL --retry 3 -o /tmp/base.tgz "https://codeload.github.com/$BASE_REPO/tar.gz/$BASE_SHA" \
  && tar -xzf /tmp/base.tgz -C /tmp/base --strip-components=1
echo "BASE $BASE_REPO@$BASE_SHA rc=$? files=$(find /tmp/base -type f | wc -l)" | tee -a "$REPORT"

# Every overlaid file, marked new or changed against the base.
( cd "$OVERLAY" && find . -type f | sed 's#^\./##' | sort ) | while read -r F; do
  if [ -f "/tmp/base/$F" ]; then
    if cmp -s "$OVERLAY/$F" "/tmp/base/$F"; then echo "same    $F"; else echo "changed $F"; fi
  else
    echo "new     $F"
  fi
done | tee -a "$REPORT"
cp -r "$OVERLAY/." /tmp/base/
echo "OVERLAY rc=$?" | tee -a "$REPORT"

# Hand over to the normal build; it writes steps.txt, test results, the APK and the API dump to $OUT.
sed 's/\r$//' /tmp/base/ci/build-headless.sh > /tmp/build-headless.sh
SRC=/tmp/base OUT="$OUT" bash /tmp/build-headless.sh
exit 0
