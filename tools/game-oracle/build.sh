#!/bin/bash
# Compiles GameBake against the real game classes. Needs a JDK 21 or newer (the game's classes are version 65).
#   LIBS (see classpath.sh), JAVAC (default: javac)
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/classpath.sh"
mkdir -p "$here/classes"
"${JAVAC:-javac}" -nowarn -d "$here/classes" -cp "$GAMECP" $(find "$here/src" -name '*.java') 2>&1 | grep -v -e '^Note:' -e 'Unsafe' -e '^ *\^' -e 'warning' -e 'static sun.misc' -e '^3 warnings'
exit 0
