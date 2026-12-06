#!/usr/bin/env bash
# Build one MIDlet: src -> classes -> ProGuard (CLDC preverify) -> JAR + JAD.
# Works with JDK 8 (bootclasspath mode, like the old WTK) and with JDK 17+ (fallback mode).
set -euo pipefail

APP="${1:-probe}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
LIB="$ROOT/lib"
BUILD="$ROOT/build/$APP"
DIST="$ROOT/dist"
JAVAC="${JAVAC:-javac}"
JAVA="${JAVA:-java}"
PYTHON="${PYTHON:-python3}"
command -v "$PYTHON" >/dev/null 2>&1 || PYTHON=python

for f in cldcapi11.jar midpapi20.jar proguard.jar; do
  [ -s "$LIB/$f" ] || { echo "missing lib/$f - run tools/get-libs.sh" >&2; exit 1; }
done

rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$DIST"

SRC=$(find "$ROOT/apps/$APP/src" "$ROOT/core/src" -name '*.java' 2>/dev/null || true)
[ -n "$SRC" ] || { echo "no sources for app '$APP'" >&2; exit 1; }
echo "== sources"; echo "$SRC" | sed "s|$ROOT/||;s/^/   /"

API="$LIB/cldcapi11.jar:$LIB/midpapi20.jar"

echo "== javac"
set +e
"$JAVAC" -encoding UTF-8 -source 1.4 -target 1.4 \
  -bootclasspath "$API" -d "$BUILD/classes" $SRC > "$BUILD/javac.log" 2>&1
STATUS=$?
set -e
if [ $STATUS -ne 0 ]; then
  echo "   bootclasspath mode unavailable, falling back to -source 8 + classpath"
  rm -rf "$BUILD/classes"; mkdir -p "$BUILD/classes"
  "$JAVAC" -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
    -classpath "$API" -d "$BUILD/classes" $SRC 2>&1 | sed 's/^/   /'
else
  echo "   ok (CLDC bootclasspath mode)"
  sed 's/^/   /' "$BUILD/javac.log" | grep -v '^   $' || true
fi

echo "== proguard (CLDC preverification)"
cat > "$BUILD/proguard.pro" <<EOF
-injars $BUILD/classes
-outjars $BUILD/proguard.jar
-libraryjars $LIB/cldcapi11.jar
-libraryjars $LIB/midpapi20.jar
-dontshrink
-dontoptimize
-dontobfuscate
-microedition
-target 1.1
-dontwarn
-dontnote
EOF
"$JAVA" -cp "$LIB/proguard.jar" proguard.ProGuard @"$BUILD/proguard.pro" \
  > "$BUILD/proguard.log" 2>&1 || { sed 's/^/   /' "$BUILD/proguard.log" | tail -30; exit 1; }
grep -E '^(Note|Warning)' "$BUILD/proguard.log" | sed 's/^/   /' || true
echo "   ok"

echo "== cldc normalise"
"$PYTHON" "$ROOT/tools/cldc_downgrade.py" "$BUILD/proguard.jar" "$BUILD/cldc.jar" | sed 's/^/   /'

echo "== package"
"$PYTHON" "$ROOT/tools/package.py" --app "$APP" --classes "$BUILD/cldc.jar" --dist "$DIST" \
  | sed 's/^/   /'

echo "== verify"
"$PYTHON" "$ROOT/tools/verify_jar.py" "$DIST/$APP.jar" | sed 's/^/   /'

echo "== verify self-test"
"$PYTHON" "$ROOT/tools/gate_selftest.py" "$DIST/$APP.jar" | sed 's/^/   /'
