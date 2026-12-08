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
  # Maven Central answers 429 under load, and a run that dies on the one
  # download it had not cached yet looks like a code failure. Back off instead.
  local attempt=1 delay=2
  while [ "$attempt" -le 6 ]; do
    if curl -fsSL --max-time 180 "$url" -o "$out.part"; then
      mv "$out.part" "$out"
      return
    fi
    rm -f "$out.part"
    if [ "$attempt" -eq 6 ]; then
      break
    fi
    echo "   retry   $(basename "$out") in ${delay}s (attempt $attempt failed)"
    sleep "$delay"
    delay=$((delay * 2))
    attempt=$((attempt + 1))
  done
  echo "could not download $url" >&2
  exit 1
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
