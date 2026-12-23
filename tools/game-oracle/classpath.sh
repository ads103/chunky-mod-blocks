# Classpath of the real game classes (NeoForge 21.1.268 client on Minecraft 1.21.1) with the versions of the
# libraries that release uses. Sets GAMECP. Source this file.
#
#   LIBS       the "libraries" folder of your launcher or game installation, the one that has
#              net/neoforged/neoforge/<version>/ in it (required)
#   NEOFORGE   the NeoForge version (default 21.1.268)
#   MC_CLIENT  the folder name in net/minecraft/client/ that has client-<name>-srg.jar, the Minecraft client
#              with the names of the game and the patches of NeoForge (default 1.21.1-20240808.144430)
#
# Other versions of Minecraft or NeoForge use other library versions; change the list below.
: "${LIBS:?set LIBS to the libraries folder of your launcher (the one that has net/neoforged/neoforge/ in it)}"
NEOFORGE=${NEOFORGE:-21.1.268}
MC_CLIENT=${MC_CLIENT:-1.21.1-20240808.144430}
GAMECP=$LIBS/net/neoforged/neoforge/$NEOFORGE/neoforge-$NEOFORGE-client.jar:$LIBS/net/minecraft/client/$MC_CLIENT/client-$MC_CLIENT-srg.jar:$LIBS/net/neoforged/neoforge/$NEOFORGE/neoforge-$NEOFORGE-universal.jar
for j in com/mojang/datafixerupper/8.0.16/datafixerupper-8.0.16 com/google/guava/guava/32.1.2-jre/guava-32.1.2-jre com/google/guava/failureaccess/1.0.1/failureaccess-1.0.1 com/google/code/gson/gson/2.10.1/gson-2.10.1 org/joml/joml/1.10.5/joml-1.10.5 it/unimi/dsi/fastutil/8.5.12/fastutil-8.5.12 org/apache/commons/commons-lang3/3.14.0/commons-lang3-3.14.0 com/mojang/logging/1.2.7/logging-1.2.7 io/netty/netty-buffer/4.1.97.Final/netty-buffer-4.1.97.Final io/netty/netty-common/4.1.97.Final/netty-common-4.1.97.Final io/netty/netty-codec/4.1.97.Final/netty-codec-4.1.97.Final io/netty/netty-handler/4.1.97.Final/netty-handler-4.1.97.Final io/netty/netty-transport/4.1.82.Final/netty-transport-4.1.82.Final com/mojang/authlib/6.0.54/authlib-6.0.54 io/netty/netty-resolver/4.1.97.Final/netty-resolver-4.1.97.Final org/apache/logging/log4j/log4j-api/2.22.1/log4j-api-2.22.1 org/apache/logging/log4j/log4j-core/2.22.1/log4j-core-2.22.1 org/slf4j/slf4j-api/2.0.9/slf4j-api-2.0.9 com/mojang/brigadier/1.3.10/brigadier-1.3.10 commons-io/commons-io/2.15.1/commons-io-2.15.1 net/sf/jopt-simple/jopt-simple/5.0.4/jopt-simple-5.0.4 com/ibm/icu/icu4j/73.2/icu4j-73.2 org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3 net/neoforged/bus/8.0.5/bus-8.0.5 net/neoforged/mergetool/2.0.0/mergetool-2.0.0-api net/neoforged/fancymodloader/loader/4.0.45/loader-4.0.45; do
  if [ -f "$LIBS/$j.jar" ]; then GAMECP=$GAMECP:$LIBS/$j.jar; else echo "missing library: $j.jar" >&2; fi
done
for f in "$LIBS"/org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-*.jar; do [ -f "$f" ] && GAMECP=$GAMECP:$f; done
export GAMECP
