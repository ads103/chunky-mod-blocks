#!/bin/bash
# Bakes every model that the block states of the sources use with the game's own code, and writes one line
# of JSON per (model, x rotation, y rotation, uvlock) with the quads.
#
#   usage: bake.sh <out.jsonl> <source>...
#   A source is a jar or a folder with an assets folder. For a file that several sources have, the first source
#   wins, so give the mods first and the Minecraft jar last.
#   LIBS (see classpath.sh), JAVA (default: java, 21 or newer), HEAP (default 4g; a pack of 500 mods takes 10g)
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/classpath.sh"
exec "${JAVA:-java}" -Xmx"${HEAP:-4g}" -cp "$here/classes:$GAMECP" GameBake "$@"
