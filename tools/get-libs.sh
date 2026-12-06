#!/usr/bin/env bash
# Fetch build-only dependencies. Nothing here ships inside the MIDlet JARs.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
mkdir -p "$ROOT/lib" "$ROOT/tools/fonts"

dl() {
  local url="$1" out="$2"
  if [ -s "$out" ]; then
    echo "   cached  $(basename "$out")"
    return
  fi
  echo "   fetch   $(basename "$out")"
  curl -fsSL --retry 3 --max-time 120 "$url" -o "$out"
}

M=https://repo1.maven.org/maven2
# Pure CLDC 1.1 / MIDP 2.0 API stubs (MicroEmulator publishes the Sun javadoc jars as Apache-2.0).
dl "$M/org/microemu/cldcapi11/2.0.4/cldcapi11-2.0.4.jar"          "$ROOT/lib/cldcapi11.jar"
dl "$M/org/microemu/midpapi20/2.0.4/midpapi20-2.0.4.jar"          "$ROOT/lib/midpapi20.jar"
# ProGuard 6.2.2: still supports -target 1.1 and -microedition (CLDC preverification).
dl "$M/net/sf/proguard/proguard-base/6.2.2/proguard-base-6.2.2.jar" "$ROOT/lib/proguard.jar"
# Amiri (SIL OFL 1.1). Glyph atlases are generated from it at build time.
dl "https://raw.githubusercontent.com/google/fonts/main/ofl/amiri/Amiri-Regular.ttf" "$ROOT/tools/fonts/Amiri-Regular.ttf"

echo "libs ready"
