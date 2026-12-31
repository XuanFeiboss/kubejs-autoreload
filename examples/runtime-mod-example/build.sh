#!/usr/bin/env bash
# Compiles the example runtime mod (runtimetest) into build/testmods/runtimetest.jar.
# Run it from anywhere after ./gradlew build has prepared the NeoForge moddev artifacts.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"

# Optional: KJS_GRADLE_INIT=/path/to/init.gradle (extra Gradle init script, e.g. a Maven mirror)
EXTRA=""
if [ -n "${KJS_GRADLE_INIT:-}" ]; then
  EXTRA="-I $KJS_GRADLE_INIT"
fi

CP="$(./gradlew -q --console=plain $EXTRA printCompileCp | grep '^COMPILE_CP=' | head -1 | cut -d= -f2-)"
if [ -z "$CP" ]; then
  echo "could not resolve compile classpath (run ./gradlew printCompileCp first)" >&2
  exit 1
fi

OUT="$ROOT/build/testmods"
CLASSES="$OUT/classes"
rm -rf "$CLASSES"
mkdir -p "$CLASSES"

mapfile -t SOURCES < <(find examples/runtime-mod-example/src -name '*.java')
javac -proc:none -d "$CLASSES" -cp "$CP" "${SOURCES[@]}"
cp -r examples/runtime-mod-example/META-INF "$CLASSES"/
jar --create --file "$OUT/runtimetest.jar" -C "$CLASSES" .
echo "built $OUT/runtimetest.jar"
