#!/bin/bash
# Class path for the scripts in this folder that work without Gradle (./gradlew test needs JUnit from Maven
# Central, which is not available everywhere). Source this file. It uses:
#   JAVA_HOME   a JDK 17 or newer (default: the java on the PATH)
#   CHUNKY_JAR  the chunky-core jar of the snapshot the plugin is built for
#               (default: the newest ~/.chunky/lib/chunky-core-2.5.0-SNAPSHOT*.jar of the Chunky launcher)
#   CHUNKY_LIB  the folder with the libraries of Chunky (commons-math3, fastutil, gson, ...)
#               (default: the folder of the jar)
#   FX_LIB      the lib folder of a JavaFX 17 SDK (default: ~/.chunky/javafx/javafx-sdk-*/lib)
#   JUNIT       junit-4.13.x.jar and hamcrest-core-1.3.jar, separated by ':'
#               (default: the ones that the Gradle distribution carries in its lib folder)
# The main classes must be built first (./gradlew compileJava, or ./gradlew jar).
here="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAVA_BIN=${JAVA_HOME:+$JAVA_HOME/bin/}
CHUNKY_JAR=${CHUNKY_JAR:-$(ls -t "$HOME"/.chunky/lib/chunky-core-2.5.0-SNAPSHOT*.jar 2>/dev/null | head -1)}
[ -n "$CHUNKY_JAR" ] || { echo "set CHUNKY_JAR to the chunky-core jar" >&2; exit 1; }
CHUNKY_LIB=${CHUNKY_LIB:-$(dirname "$CHUNKY_JAR")}
FX_LIB=${FX_LIB:-$(ls -d "$HOME"/.chunky/javafx/javafx-sdk-*/lib 2>/dev/null | head -1)}
if [ -z "$JUNIT" ]; then
  g=$(ls -d "$HOME"/.gradle/wrapper/dists/*/*/gradle-*/lib 2>/dev/null | head -1)
  JUNIT=$(ls "$g"/junit-4*.jar | head -1):$(ls "$g"/hamcrest-core-1*.jar | head -1)
fi
CP=$CHUNKY_JAR
for j in "$CHUNKY_LIB"/*.jar; do case "$j" in *chunky-core*) ;; *) CP=$CP:$j ;; esac; done
for j in "$FX_LIB"/javafx.base.jar "$FX_LIB"/javafx.controls.jar "$FX_LIB"/javafx.graphics.jar; do [ -f "$j" ] && CP=$CP:$j; done
