#!/bin/bash
# Compiles the programs in src against the real game classes. Needs a JDK 21 or newer (the game's classes are version 65).
#   LIBS (see classpath.sh), JAVAC (default: javac)
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/classpath.sh"
mkdir -p "$here/classes"
models=net/minecraft/client/renderer/block/model
python3 "$here/make-public.py" "$LIBS/net/minecraft/client/$MC_CLIENT/client-$MC_CLIENT-srg.jar" "$here/classes" \
  $(for c in BlockElement BlockElementFace BlockFaceUV ItemTransform ItemTransforms ItemOverride; do echo "$models/$c\$Deserializer"; done) || exit 1
"${JAVAC:-javac}" -nowarn -d "$here/classes" -cp "$here/classes:$GAMECP" $(find "$here/src" -name '*.java') 2>&1 | grep -v -e '^Note:' -e 'Unsafe' -e '^ *\^' -e 'warning' -e 'static sun.misc' -e '^3 warnings'
exit 0
