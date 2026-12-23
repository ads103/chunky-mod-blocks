#!/bin/bash
# Makes src/test/resources/golden/athena-quads.jsonl.gz again, see README.md.
# usage: LIBS=/path/to/launcher/libraries tools/athena-oracle/run.sh /path/to/athena-neoforge-1.21.1-4.0.6.jar
set -e
here=$(cd "$(dirname "$0")/../.." && pwd)
. "$here/tools/game-oracle/classpath.sh"
out=$(mktemp -d) && trap 'rm -rf "$out"' EXIT
cp=$here/tools/game-oracle/classes:$1:$GAMECP
"${JAVAC:-javac}" -nowarn -d "$out" -cp "$cp" "$here/tools/athena-oracle/AthenaOracle.java"
(cd "$out" && "${JAVA:-java}" -cp "$out:$cp" AthenaOracle dump.jsonl 30)
gzip -9nc "$out/dump.jsonl" > "$here/src/test/resources/golden/athena-quads.jsonl.gz"
