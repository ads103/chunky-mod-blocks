#!/bin/bash
# Compiles and runs the unit tests without Gradle, for machines that cannot download the test dependencies.
# See classpath.sh for what it needs. The main classes must be built first (./gradlew compileJava).
# usage: tools/run-tests.sh [test class name ...]     (default: all classes named *Test)
. "$(dirname "$0")/classpath.sh"
out="$here/build/offline-test-classes"
rm -rf "$out" && mkdir -p "$out"
"${JAVA_BIN}javac" -nowarn -d "$out" -cp "$here/build/classes/java/main:$CP:$JUNIT" $(find "$here/src/test/java" -name '*.java') 2> "$out/errors.txt" || { cat "$out/errors.txt"; exit 1; }
cp -r "$here/src/test/resources/." "$out/"
if [ $# -eq 0 ]; then
  set -- $(cd "$here/src/test/java" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
fi
# Chunky reads and writes its settings in ~/.chunky unless told otherwise; the tests must not touch that.
home=$(mktemp -d) && trap 'rm -rf "$home"' EXIT
"${JAVA_BIN}java" -Dchunky.home="$home" -cp "$out:$here/build/classes/java/main:$CP:$JUNIT" org.junit.runner.JUnitCore "$@"
