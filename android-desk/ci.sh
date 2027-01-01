#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p output
# Package the open-source Android signature verifier for the offline release step.
base='https://dl.google.com/dl/android/maven2/com/android/tools/build/apksig/8.7.3/apksig-8.7.3'
curl -fsSL --retry 2 "$base.jar" -o output/apksig.jar
curl -fsSL --retry 2 "$base.pom" -o output/apksig.pom
cp /usr/share/common-licenses/Apache-2.0 output/LICENSE-apksig
jar tf output/apksig.jar | grep 'com/android/apksig/ApkSigner.class'
if test -f build.sh; then
  OUT="$PWD/output" bash build.sh
  if test -f qa.sh; then bash qa.sh; fi
fi
