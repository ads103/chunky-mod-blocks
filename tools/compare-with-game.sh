#!/bin/bash
# Compares what the plugin bakes with a dump of the quads that the game's own code made (see game-oracle/README.md).
#
# usage: tools/compare-with-game.sh <dump.jsonl[.gz]> <source>...
#   <source>  where the plugin finds the assets of the mods: a mods folder, a jar, or a folder with an assets folder.
#             Give the same sources that the dump was made from.
#   CHUNKY_HOME  a folder with resources/minecraft.jar (default: a temporary folder with the jar from MINECRAFT_JAR);
#                that is where the plugin gets the vanilla models and textures, it must be the jar of the dump.
#   MINECRAFT_JAR  the Minecraft client jar of the dump (needed if CHUNKY_HOME is not set)
#   HEAP  heap size of the Java process (default 4g; a pack of 500 mods takes 12g)
# The exit status is 0 when nothing differs. Run tools/run-tests.sh once before, it compiles the test classes.
. "$(dirname "$0")/classpath.sh"
[ -d "$here/build/offline-test-classes" ] || { echo "run tools/run-tests.sh first, it compiles the test classes" >&2; exit 2; }
dump=$1; shift
cleanup=()
trap 'rm -rf "${cleanup[@]}"' EXIT
if [ -z "$CHUNKY_HOME" ]; then
  [ -f "$MINECRAFT_JAR" ] || { echo "set CHUNKY_HOME or MINECRAFT_JAR" >&2; exit 2; }
  CHUNKY_HOME=$(mktemp -d) && cleanup+=("$CHUNKY_HOME")
  mkdir -p "$CHUNKY_HOME/resources" && ln -s "$MINECRAFT_JAR" "$CHUNKY_HOME/resources/minecraft.jar"
fi
args=(); for s in "$@"; do args+=(--root "$s"); done
# work on a copy of the classes, so that rebuilding the plugin during a long comparison does not disturb it
snap=$(mktemp -d) && cleanup+=("$snap")
cp -r "$here/build/classes/java/main" "$snap/main" && cp -r "$here/build/offline-test-classes" "$snap/test"
"${JAVA_BIN}java" -Xmx"${HEAP:-4g}" -DresetEvery=1500 ${JAVA_OPTS} -Dchunky.home="$CHUNKY_HOME" \
  -cp "$snap/test:$snap/main:$CP:$JUNIT" io.github.ads103.chunky.modblocks.GameGolden "$dump" "${args[@]}"
