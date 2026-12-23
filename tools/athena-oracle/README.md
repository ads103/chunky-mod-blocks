# athena-oracle: what Athena itself draws

Many mods use the library [Athena](https://github.com/terrarium-earth/Athena) for textures that depend on the
blocks next to a block. `AthenaOracle` puts blocks around a block at random (3x3x3, always the same ones), asks the
real classes of Athena what the block in the middle looks like, and writes the quads to a file. `AthenaGoldenTest`
compares each texel on the six sides of the block with what the plugin draws: 12 models with 30 cases each.

Nothing of Athena or of the game is copied into this repository, the program needs their jars. You need the
same things as for [game-oracle](../game-oracle/README.md) (run its `build.sh` first), and the jar of Athena 4.0.6
for NeoForge 1.21.1:

```
export LIBS=/path/to/launcher/libraries
export JAVA=/path/to/jdk21+/bin/java JAVAC=/path/to/jdk21+/bin/javac
tools/athena-oracle/run.sh /path/to/athena-neoforge-1.21.1-4.0.6.jar
```
