#!/usr/bin/env bash
# Type-checks the Android-facing Kotlin (everything that cannot run on the plain JVM) against the
# android.jar stubs and hand-written stubs of androidx. This finds wrong names, wrong types and
# shadowing mistakes; it does NOT find behaviour bugs, resource problems or manifest mistakes.
#   usage: tools/typecheck_android.sh <gradle-lib-dir> <android.jar> <work-dir>
set -euo pipefail
LIB=$1; ANDROID_JAR=$2; WORK=$3
ROOT=$(cd "$(dirname "$0")/.." && pwd)
SRC=$ROOT/app/src/main/java/app/nova/player
STUBS=$ROOT/tools/stubs
STDLIB=$(ls "$LIB"/kotlin-stdlib-2*.jar | head -1)
CO=$(ls "$LIB"/kotlinx-coroutines-core-jvm-*.jar | head -1)
CCP=$(ls "$LIB"/kotlin-compiler-embeddable-*.jar "$LIB"/kotlin-stdlib-2*.jar "$LIB"/kotlin-script-runtime-*.jar "$LIB"/kotlin-reflect-*.jar "$LIB"/kotlin-daemon-embeddable-*.jar "$LIB"/trove4j-*.jar "$LIB"/annotations-*.jar "$CO" | paste -sd:)
OUT=$WORK/android; rm -rf "$OUT"; mkdir -p "$OUT"

# Compose code (ui/, PlayerScreen, PlayerSheets, PlayerActivity) cannot be checked here: there is no
# Compose library in this environment. Those files are reviewed by hand instead.
FILES=$(find "$SRC/platform" "$SRC/app" -name '*.kt')
FILES="$FILES $SRC/data/PreferencesSettingsStore.kt $SRC/ui/TrackLabels.kt"
for f in GestureMath ScreenPolicies PipHelper ExternalVideo PlayerSurfaceView; do FILES="$FILES $SRC/player/$f.kt"; done
python3 "$ROOT/tools/make_r_stub.py" "$ROOT/app/src/main/res" "$WORK/R_generated.kt"
STUB_FILES="$(find "$STUBS" -name '*.kt' ! -name 'RoomStubs.kt' ! -name 'R.kt') $WORK/R_generated.kt"
java -cp "$CCP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 \
  -cp "$STDLIB:$CO:$ANDROID_JAR:$WORK/main:$WORK/jni" -d "$OUT" $STUB_FILES $FILES 2>&1 | grep -v 'Picked up' || true
test -z "$(find "$OUT" -name '*.class' | head -1)" && { echo "TYPE CHECK FAILED"; exit 1; }
echo "android type-check: ok ($(echo $FILES | wc -w) files)"
