#!/bin/bash
# Makes src/test/resources/golden again: the synthetic pack, and what the game's code makes of it.
# Needs the same as bake.sh. Nothing in the pack depends on a mod or on Minecraft's own files.
here="$(cd "$(dirname "$0")" && pwd)"
golden="$here/../../src/test/resources/golden"
tmp=$(mktemp -d) && trap 'rm -rf "$tmp"' EXIT
rm -rf "$golden/pack" "$golden/mesh"
python3 "$here/make-golden-pack.py" "$golden/pack" && python3 "$here/make-mesh-pack.py" "$golden/mesh" || exit 1
"$here/build.sh" && "$here/bake.sh" "$tmp/raw.jsonl" "$golden/pack" 2>&1 | grep -v -e SLF4J -e '^WARNING' 
python3 "$here/make-golden-dump.py" "$tmp/raw.jsonl" "$golden/game-quads.jsonl.gz"
. "$here/classpath.sh"
# 3D models, transforms and models of several parts
"${JAVA:-java}" -Dorg.lwjgl.system.SharedLibraryExtractPath="$tmp/lwjgl" -Dall=1 -cp "$here/classes:$GAMECP" \
  MeshBake "$tmp/mesh.jsonl" "$golden/mesh" 2>&1 | grep -v -e SLF4J -e '^WARNING'
gzip -9nc "$tmp/mesh.jsonl" > "$golden/mesh-quads.jsonl.gz"
# the shapes that are in the code of the game: signs, chests, beds and shulker boxes
(cd "$tmp" && "${JAVA:-java}" -cp "$here/classes:$GAMECP" EntityShapes shapes.jsonl 2>&1 | grep -v -e SLF4J -e '^WARNING')
gzip -9nc "$tmp/shapes.jsonl" > "$golden/entity-shapes.jsonl.gz"
