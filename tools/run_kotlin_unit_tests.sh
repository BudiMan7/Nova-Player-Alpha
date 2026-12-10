#!/usr/bin/env bash
# Host-side check without Gradle: compiles the Android-independent Kotlin sources against the
# android.jar stubs and runs the JUnit tests on the plain JVM.
#
# Usage: tools/run_kotlin_unit_tests.sh <gradle-lib-dir> <android.jar> <work-dir>
#   gradle-lib-dir  directory with kotlin-compiler-embeddable, kotlin-stdlib, coroutines, junit, ...
#                   (the lib/ folder of a Gradle distribution)
#   android.jar     stub classes (every method throws "Stub!"): only used so Surface can be loaded; tests never call into it
#   work-dir        scratch directory for compiled classes
# This is NOT a replacement for the Gradle build; it only proves the engine logic.
# shellcheck disable=SC2046  # the source paths contain no spaces
set -euo pipefail
LIB=${1:?gradle lib dir}; ANDROID_JAR=${2:?android.jar}; WORK=${3:?work dir}
ROOT=$(cd "$(dirname "$0")/.." && pwd)
SRC=$ROOT/app/src
rm -rf "$WORK" && mkdir -p "$WORK/main" "$WORK/test"

COMPILER_CP=$(ls "$LIB"/kotlin-compiler-embeddable-*.jar "$LIB"/kotlin-stdlib-2*.jar \
  "$LIB"/kotlin-script-runtime-*.jar "$LIB"/kotlin-reflect-*.jar "$LIB"/kotlin-daemon-embeddable-*.jar \
  "$LIB"/trove4j-*.jar "$LIB"/annotations-*.jar "$LIB"/kotlinx-coroutines-core-jvm-*.jar | paste -sd:)
STDLIB=$(ls "$LIB"/kotlin-stdlib-2*.jar)
COROUTINES=$(ls "$LIB"/kotlinx-coroutines-core-jvm-*.jar)
JUNIT=$(ls "$LIB"/junit-4*.jar):$(ls "$LIB"/hamcrest-core-*.jar)

kotlinc() { java -cp "$COMPILER_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect "$@"; }

# Main code that does not need the Android runtime. Android-facing code (platform/, app/, ui/, player/) is
# type-checked by tools/typecheck_android.sh and compiled by the real Gradle build.
MAIN_FILES=$(find "$SRC/main/java/app/nova/player/domain" "$SRC/main/java/app/nova/player/playback" \
  "$SRC/main/java/app/nova/player/mpv" "$SRC/main/java/app/nova/player/settings" "$SRC/main/java/app/nova/player/data" "$SRC/main/java/app/nova/player/player/GestureMath.kt" "$SRC/main/java/app/nova/player/player/ScreenPolicies.kt" "$SRC/main/java/app/nova/player/ui/TrackLabels.kt" -name '*.kt' \
  ! -name 'PreferencesSettingsStore.kt' \
  ! -name 'MpvLib.kt' ! -name 'NativeMpvBackend.kt')
echo "== compiling main (engine layer)"
kotlinc -jvm-target 17 -cp "$STDLIB:$COROUTINES:$ANDROID_JAR" -d "$WORK/main" $MAIN_FILES "$ROOT/tools/stubs/RoomStubs.kt"
echo "== compiling the JNI-facing files separately (type check only)"
kotlinc -jvm-target 17 -cp "$STDLIB:$COROUTINES:$ANDROID_JAR:$WORK/main" -d "$WORK/jni" \
  "$SRC/main/java/app/nova/player/mpv/MpvLib.kt" "$SRC/main/java/app/nova/player/mpv/NativeMpvBackend.kt"
echo "== compiling tests"
kotlinc -jvm-target 17 -cp "$STDLIB:$COROUTINES:$ANDROID_JAR:$JUNIT:$WORK/main" -d "$WORK/test" \
  $(find "$SRC/test" -name '*.kt')
echo "== running tests"
CLASSES=$(cd "$WORK/test" && find . -name '*Test.class' | sed 's#^\./##; s#\.class$##; s#/#.#g')
timeout 300 java -Dnova.export="$WORK/mpv_values.txt" -cp "$STDLIB:$COROUTINES:$JUNIT:$ANDROID_JAR:$WORK/main:$WORK/test" org.junit.runner.JUnitCore $CLASSES
echo "(exported $(wc -l < "$WORK/mpv_values.txt") option=value pairs to $WORK/mpv_values.txt)"
