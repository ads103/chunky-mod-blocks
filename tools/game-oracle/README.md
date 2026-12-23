# game-oracle: Minecraft's own model baking, without the game

The plugin builds the quads of a block (corner positions and texture coordinates) from the model JSON of
the mods. To know whether it gets the same as Minecraft, this folder has a small program, `GameBake`,
that runs the game's own classes (`BlockModel`, `BlockElement`, `FaceBakery`, `BlockModelRotation` from
the NeoForge client jar, with the names of the game) on the same files and writes down the quads it
makes. `tools/compare-with-game.sh` then compares the plugin's quads with these.

Nothing of the game is copied into this repository: the program needs the jars of a game installation.

## What you need

* A JDK 21 or newer (the classes of the game are Java 21 class files; this was run with 25).
* The `libraries` folder of a launcher or game installation that has NeoForge 21.1.268 for Minecraft 1.21.1:
  `net/neoforged/neoforge/21.1.268/neoforge-21.1.268-client.jar` and `-universal.jar`,
  `net/minecraft/client/1.21.1-20240808.144430/client-1.21.1-20240808.144430-srg.jar` and the libraries
  that are listed in `classpath.sh` (they are in that folder when the game was started once).
  Other versions of Minecraft or NeoForge need other file names in `classpath.sh`.
* The Minecraft client jar (`client-1.21.1.jar`), for the vanilla models and textures that mods refer to.

## Usage

```
export LIBS=/path/to/launcher/libraries
export JAVA=/path/to/jdk21+/bin/java JAVAC=/path/to/jdk21+/bin/javac

tools/game-oracle/build.sh
# the game bakes the models of every block state file of the sources. For a file that several sources have,
# the first wins: mods first, the Minecraft jar last
tools/game-oracle/bake.sh out.jsonl /path/to/mods/*.jar /path/to/client-1.21.1.jar

# compare with the plugin (compile the tests first: ./gradlew compileJava; tools/run-tests.sh)
MINECRAFT_JAR=/path/to/client-1.21.1.jar tools/compare-with-game.sh out.jsonl /path/to/mods
```

`bake.sh` takes jars and folders that contain an `assets` folder, a mods folder is not expanded
(give the jars, the shell does it: `mods/*.jar`; names with spaces are fine when the shell expands them).
Mods can contain other mods as jars. Both programs read these too, after the mods that are installed themselves.
`compare-with-game.sh` takes the same things as the plugin's "More mods" list (a mods folder, jars, folders).
The sources must be the same for both, or the comparison shows the differences between them.

`tools/game-oracle/make-golden.sh` rebuilds `src/test/resources/golden` (small synthetic packs that are
checked by `ModBakerGoldenTest` and `MeshGoldenTest` in every test run, and what the game makes of them).

### 3D models

A second program, `MeshBake`, runs the model loaders of NeoForge themselves (`ObjLoader`, `CompositeModel`,
`ElementsModel`, `SeparateTransformsModel`). It is for models in OBJ files, for models that are moved or turned
(`transform`) and for hidden parts (`visibility`). To compare all of these in a mod pack:

```
tools/game-oracle/compare-meshes.sh /path/to/mods /path/to/client-1.21.1.jar
```

The plugin turns triangles into rectangles, because Chunky only knows those, so there are no corners to compare.
`MeshComparison` looks at both models instead: 300 rays go from random directions to random places of the surface, and
have to see the same place of the same texture at the same distance, with the same color. All textures are replaced by
rulers for that, their pixels tell where they are. For a ray that is next to an edge both sides of the edge are right.

Mods for Fabric (`porting_lib:loader`) and Forge 1.20.1 use the same files, this works with them as well. Loaders of
mods can't be run here, they are listed as failed.

### Shapes in the code of the game

Some blocks have no model files because the game draws them with code: signs, chests, beds and shulker boxes. The
third program, `EntityShapes`, writes down the shapes of these for all states of the blocks.
`EntityModelsTest` compares them with those of the plugin. `make-golden.sh` runs this too.

## What a line of the dump is

```
{"m":"ns:block/x","x":0,"y":90,"uvlock":true,"q":[{"d":"up","t":"ns:block/tex","tint":-1,"v":[[x,y,z,u,v],[...],[...],[...]]}, ...]}
```

One line for each distinct model reference that a block state has: the model, the `x` and `y` rotation and
`uvlock` of the variant. `q` has the quads of the baked model in the order of its elements and faces.
Each quad has the side it faces, the texture it uses (already resolved), the tint index and its four
corners with the position (in blocks, 0 to 1) and the texture coordinate (0 to 1 of the texture). Models of
loaders that the program can not run have `"loader":"<name>"` and no quads. Models that have a parent which the
game's own loader refuses (see below) have `"loader":"a parent that the game can not load"` and no quads: the
game would show its missing-model cube, the plugin's quads for them can not be compared.

## What the comparison tells, and what not

For every quad the comparison checks the four corners (position within 1e-4, texture coordinates within
2e-4), the texture, and the number of quads. Faces without area (the sides of flat elements) are left out
on both sides, nobody sees them. If a quad differs, it says how the texture of the plugin relates to the
game's (rotated by 90/180/270, mirrored, ...) to help finding the cause.

Covered: model parents, texture variables, element rotation (with `rescale`), face `uv` and `rotation`,
`x`/`y` rotation of the variant, `uvlock`, flat elements, `tintindex`, and the loaders that NeoForge
implements by combining other models.

Not covered:

* Block state selection (which variant a state gets), `multipart` `when` clauses, weights: the program bakes every
  model reference of every block state file, whichever state uses it. These parts are covered by unit tests.
* The entries `transform` and `visibility` of NeoForge: these models are marked, `MeshBake` is for them.
* A texture that has no file. The game draws magenta there, the plugin the texture for the particles of the block.
  Only the shape of such a quad is compared, the last line of the result says how many there are.
* Culling, ambient occlusion, shading, render types, item models, anything about how the quads are drawn.
* **Model loaders**: `neoforge:composite` (each child is baked as a model of its own with its own textures, like
  NeoForge's `CompositeModel` does), `neoforge:separate_transforms` (the `base` model) and `neoforge:empty` are
  emulated in `GameBake`, `MeshBake` runs the real ones and the one for OBJ files. For every other loader (glTF,
  models made by code of the mod) the game's geometry is not available here, those references are only counted.
* The tool is not the game: the sprite is a stand-in that maps texture coordinates to themselves (so the
  1.21 shrink of texture coordinates against bleeding is not applied), NeoForge's access transformers are
  not applied (a helper class in the game's package gets at the deserializers), `FMLEnvironment` is a stub.
  The geometry code that is run is the game's, those parts are around it.
* The game's own checks are applied, which is a feature: a model with an element rotation other than 0, 22.5,
  45 (or the negative values), or a `from`/`to` outside -16..32, is refused by the game. A reference to such a
  model is skipped in the dump, a model that has it as a parent is marked as above. The plugin accepts such models
  and rotates by the given angle, so these are the models where plugin and game are known to differ. In the
  ATM10 pack that is 26 model files with a rotation and one with a `from`, all from the mod Handcrafted: 1,050 model references
  are skipped (379,625 distinct references in all) and 21,328 more are marked.

## Files

| file | what |
|---|---|
| `src/GameBake.java` | the program for models made of cuboids |
| `src/MeshBake.java` | the program for 3D models, transforms and hidden parts |
| `src/EntityShapes.java` | the program for the shapes that are in the code of the game |
| `src/net/minecraft/client/renderer/block/model/GameModelAccess.java` | in the game's package, to reach package-private constructors of its JSON deserializers |
| `src/net/neoforged/fml/loading/FMLEnvironment.java`, `src/net/minecraft/client/Minecraft.java`, `src/net/minecraft/client/resources/model/ModelBakery.java` | stand-ins for classes that only work in the running game |
| `make-public.py` | makes the constructors of six classes of the game public, like NeoForge does when the game starts |
| `classpath.sh`, `build.sh`, `bake.sh` | setup and running |
| `extract-meshes.py`, `compare-meshes.sh` | the comparison of the 3D models of a mod pack |
| `make-golden-pack.py`, `make-mesh-pack.py`, `make-golden-dump.py`, `make-golden.sh` | the synthetic packs and the golden files of the tests |
