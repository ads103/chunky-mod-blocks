#!/bin/bash
# Compares the 3D models of a mod pack (OBJ files, "transform", "visibility") in the plugin with what NeoForge's own
# model loaders make of them: rays from all sides have to hit the same place of the same texture in both.
#
#   usage: compare-meshes.sh <mods folder> <Minecraft client jar> [rays for each model, default 300]
# Needs the same as bake.sh, and the test classes of the plugin (tools/run-tests.sh compiles them, with a JDK that JAVA
# can run). The last line says how many models look the same, the lines before it are those that don't.
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/classpath.sh"
tmp=$(mktemp -d) && trap 'rm -rf "$tmp"' EXIT
python3 "$here/extract-meshes.py" "$1" "$2" "$tmp/pack" || exit 1
"${JAVA:-java}" -Xmx"${HEAP:-4g}" -Dorg.lwjgl.system.SharedLibraryExtractPath="$tmp/lwjgl" -cp "$here/classes:$GAMECP" \
  MeshBake "$tmp/game.jsonl" "$tmp/pack" 2>&1 | grep -v -e SLF4J -e '^WARNING' -e '^ *$' | cut -c 1-300
(
  . "$here/../classpath.sh"
  "${JAVA:-java}" -Xmx"${HEAP:-4g}" -Dchunky.home="$tmp/home" -cp "$here/build/offline-test-classes:$here/build/classes/java/main:$CP:$JUNIT" \
    io.github.ads103.chunky.modblocks.MeshComparison "$tmp/pack" "$tmp/game.jsonl" "${3:-300}" 2>&1 | grep -v WARN
)
