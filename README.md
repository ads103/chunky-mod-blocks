# Chunky Mod Blocks

A plugin for [Chunky](https://github.com/chunky-dev/chunky) 2.5 (snapshot) that renders the blocks that
Minecraft mods add to a world. Chunky only knows the blocks of vanilla Minecraft and draws every other
block as a "?" (unknown block). With this plugin the blocks are built from what the mods ship: the
block states, the JSON models and the textures in the mod jars.

![Machines from Mekanism, Powah, Applied Energistics 2, Create, Ender IO and other mods, rendered in Chunky](docs/images/machines.png)

> ### This plugin was built by Claude Code
> All of the code, tests and documentation in this repository was written by
> [Claude Code](https://claude.com/claude-code), Anthropic's AI coding agent (models: Claude Sonnet 5.5, and Claude
> Opus 5.6 for the work on GPU rendering), at the request of [ads103](https://github.com/ads103). It is not affiliated
> with or endorsed by the Chunky project, Mojang, or the authors of any mod.
>
> Claude Code checked its work against the game's own code and by comparing renders (see
> [How it was checked](#how-it-was-checked)). Apart from that, the result has only had brief manual testing so far.
> Expect bugs.

It was made and tested with Minecraft **1.21.1 on NeoForge** (the All the Mods 10 pack). It does not use
anything from Forge or NeoForge themselves, only the resource files in the jars, so mods for other
loaders that keep to the same file layout should work as well — but that is not tested.

Chunky 2.5 needs no change: the plugin only uses its public plugin API. The few places where Chunky
itself gets in the way are listed in `docs/chunky-core-issues.md` (see "Chunky itself" below).

## Examples

The same scene without and with the plugin:

| Chunky alone | With Mod Blocks |
|---|---|
| ![Every block of a mod is a question mark](docs/images/machines-without-plugin.png) | ![The machines are drawn](docs/images/machines.png) |

Furniture and food (Handcrafted, Macaw's Furniture and Lights, Farmer's Delight, Supplementaries, Chipped):

![A furnished room](docs/images/room.png)

Magic mods and plants (Ars Nouveau, Occultism, Forbidden & Arcanus, Theurgy, Mystical Agriculture, Regions Unexplored,
Eternal Starlight, The Undergarden):

![A garden with altars and flowers](docs/images/garden.png)

The scenes were made for this page, with blocks from the All the Mods 10 pack. The images with the plugin were rendered on
the GPU (see [Rendering on the GPU](#rendering-on-the-gpu)), the one without it with Chunky's own renderer. No mod files
are part of this repository or of the plugin: it reads them from your own `mods` folder.

## Installing

1. Download the jar of the [latest release](https://github.com/ads103/chunky-mod-blocks/releases) (it is marked as a
   pre-release), or build it: `./gradlew jar` gives `build/libs/chunky-mod-blocks-<version>.jar`.
2. Put the jar in Chunky's plugins folder (`~/.chunky/plugins/`, create it if it is missing).
3. Chunky only loads plugins that are named in its settings. In `~/.chunky/chunky.json` add
   the name of the jar to the `plugins` list:

   ```json
   "plugins": ["chunky-mod-blocks-0.1.0.jar"]
   ```
4. Start Chunky, open the world and load the chunks as usual.

Without the entry in `chunky.json` Chunky does not load the plugin and draws the blocks of mods as unknown blocks.

Chunky logs a warning that the plugin "was developed for Chunky 2.5.0 but this is Chunky 2.5.0-DEV.…". That is
Chunky comparing the version names for equality, every plugin gets it on a snapshot. It is harmless.

If the mods are in the game folder next to the world (`<game folder>/saves/<world>`), that is all. The
plugin finds them (see below) and the blocks appear.

## Telling the plugin where the mods are

The plugin looks for assets in this order, and stops at the first that applies:

1. **In the GUI**: the *Mod blocks* tab of the render controls. It shows the list of folders and jars that
   are used for the scene, lets you add and remove entries, switch the automatic detection off, and
   shows which settings are in use. The settings are saved in the scene file (as the additional data
   `modBlocks`), so the scene works the same the next time. The button *Use these settings for new
   scenes* saves them as the default for scenes that have none. Changes are used when chunks are loaded
   (the tab has a button for that, *Reload chunks*).

   ![The Mod blocks section in the render controls of Chunky](docs/images/mod-blocks-tab-in-chunky.png)
2. **In the scene file** (the same data, edited by hand):

   ```json
   "additionalData": {
     "modBlocks": { "autoDetect": true, "paths": ["/home/me/mods", "/home/me/extra/mod.jar"] }
   }
   ```
   `paths` can name a folder with jars (a `mods` folder), a single jar, or a folder that is a resource
   pack (it has an `assets` folder).
3. **The default settings** of Chunky (`~/.chunky/chunky.json`, key `modBlocks`, same format).
4. **Automatic detection**: if the world is in `<game folder>/saves/<world>`, the plugin uses the
   `mods` folder of the game folder, `kubejs`, and the folders in `dynamic-resource-pack-cache/` (they
   contain textures that other mods generate at start-up).

Paths that are given on the command line with `-Dchunky.modblocks.paths=/path/to/mods:/other/mod.jar`
are added to the result in every case. That is the only way that works with the headless
`-render` option without a scene file that has the setting.

The vanilla textures and models that mod models refer to come from the Minecraft jar that Chunky uses
(if Chunky has resource packs loaded, the plugin uses them for the `minecraft:` textures too).

## Rendering on the GPU

The plugin works together with [chunky-opencl-parity](https://github.com/ads103/chunky-opencl-parity), a fork of
Chunky's OpenCL plugin. Install both and select `ChunkyCL` as the renderer of the scene.

**Use its [release 0.4.1](https://github.com/ads103/chunky-opencl-parity/releases) or newer.** Release 0.4.0 also draws the parts of a model
that reach out of the block's cell, which Chunky's own renderer leaves out, so some blocks look different (7 of 225
randomly chosen blocks in the test below). The original OpenCL plugin has the same code there, but was not tested with
this plugin.

With the current versions of both, 314 of 315 test blocks look the same on the GPU as with Chunky's own renderer, up to the
noise of the renders. 225 of them were chosen at random, 90 because their models have the shapes that had caused
differences. The one that differs is `twilightforest:pink_force_field` (many translucent layers), which is darker in the
middle on the GPU; the reason is not known. This was tested on one AMD GPU on Linux, with every block in its default
state. Details in `docs/verification.md`.

## What it does

* Reads `assets/<mod>/blockstates/*.json`: `variants` (with weights), `multipart` and `when` clauses with
  `|` (or) and `OR`/`AND` lists.
* Reads `assets/<mod>/models/**/*.json` with `parent` chains, texture variables, elements, element and face
  rotation (including the 22.5° and 45° rescaling), `uvlock`, per-face `uv` and `rotation`, `cullface`, `tintindex`,
  flat elements, and `x`/`y` block rotation. The result is built the way Minecraft builds it
  (`FaceBakery`) and was compared with it (see "How it was checked").
* Understands the model loaders that only combine other models (`neoforge:composite`, `forge:composite`,
  separate transforms, empty).
* Transparent and cut-out textures work. Blocks that fill their cell completely are marked opaque and
  solid so Chunky leaves out what is completely enclosed. Parts of a model that are outside the cell of
  the block are not drawn (Chunky draws a block only inside its cell). Where two quads are in the same
  plane the one that comes later in the model wins, as in the game.
* Animated textures show the first frame. Tints: faces with a tint index that look like grass or foliage
  (by the name of the block or the texture) get Chunky's biome grass or foliage color, other tint indices
  are drawn untinted, a constant color in the model is applied.
* The jars are read when the blocks of the scene need them. Equal quads are shared between models: baking every
  block state of a 494-mod pack (611,452 states) takes about 1.2 GB of heap and finishes with a 2 GB heap; a
  world only bakes the blocks it contains.

## What it does not do (yet)

* **Forge is not the same as NeoForge**: the target is NeoForge on Minecraft 1.21.x. Older Forge
  versions with different file layouts (`blockstates` in other folders, `.mcmeta` quirks) are untested.
* Blocks that a mod draws with code instead of a JSON model (**block entity renderers**: chests, signs,
  tanks with moving fluid, pipes with connections drawn by the mod, ...) are drawn as the model the
  block state names, which is often empty or only the particle texture; the plugin then draws a cube
  with the particle texture so that the block is at least visible. The log says once for each
  block that this was done.
* Blocks whose model is empty (no elements and no particle texture, like the model of air) are **not drawn**.
  For vanilla that is right (air, barrier, light blocks), for mods it means that the shape is probably made by
  the mod's code. In the test pack (All the Mods 10) 157 of 52,890 block names have no state that draws
  anything, for example the AE2 cable bus, drive and quartz glass (the model file of the drive is just `{}`),
  all 44 Copycats+ blocks and 72 Modern Industrialization blocks. The log says "has no geometry" for them.
* Model loaders that make geometry from other formats or by code (OBJ, glTF, Geckolib, models made by
  code, connected textures, fluid containers, ...) are not supported. Such blocks use the plain elements of
  the model if there are any, otherwise a cube. About 7% of the model references of the test pack have
  such a loader (most of them `fusion:model`, connected textures, which show their unconnected look).
* The `transform` of a model (a rotation or shift of the whole model, 4 models and 55 composite children
  in the test pack) is not applied. Item display transforms (`display`) do not matter for blocks.
* Mod **fluids** are drawn as full cubes with the particle texture of their model (mostly what the mod names
  as the fluid's texture, not checked for every fluid): Chunky has no model for custom fluids, so there are no
  levels, no flow and no waves.
* Variants with weights: the game picks one of them by a random number per position, Chunky has one model per
  block state, so the plugin uses the one with the highest weight (the first on ties).
* No emission: glowing blocks (torches, lamps, ...) render as normal blocks.
* Tints: other than grass and foliage, and colors that a mod computes in code, are not known and the
  block is drawn untinted.
* Entities (mobs, items in frames, mod entities) are not part of this plugin.
* Element rotations by angles other than 0, ±22.5 and ±45 degrees: the model loader of NeoForge 21.1.268 refuses
  them (the game's own code, run by `tools/game-oracle`, says "only -45/-22.5/0/22.5/45 allowed"), but about
  1,000 model references in the test pack use them (all from the mod Handcrafted), so they can only work in
  the game if another mod lifts that limit (not checked). The plugin rotates by the given angle. Those models
  are not compared with the game.

## Known risk without a fix in Chunky

The settings of a scene are stored in Chunky's `additionalData` object, which in Chunky 2.5 is shared
by all copies of the scene without synchronisation. Adding a *new* key to it while Chunky saves the scene
at the same moment throws an exception in Chunky's scene manager thread and can leave a damaged scene
file. This was reproduced with a stress test against Chunky itself, not with this plugin's tab, which hits
it at most the first time its settings are saved to a scene (after that it replaces the value of the
existing key with a new object, which is safe). A fix for Chunky is prepared, see below.

## How it was checked

This is not a guess about how Minecraft draws blocks, the baking is compared with Minecraft's own code.

* **Golden test** (`./gradlew test`, or the offline runner described below): the geometry and texture
  coordinates that this plugin bakes for 352 combinations of model, rotation and `uvlock`
  are compared with the quads that the real game classes (`FaceBakery`, from the NeoForge client jar)
  produce for the same files. `src/test/resources/golden/` holds the generated test pack and the
  game's quads. They were made with `tools/game-oracle`, which is the program that runs the
  game's code without the game.
* **Vanilla**: the same comparison over all 5,163 distinct model references of all 1,062 blockstate files of
  Minecraft 1.21.1: 5,092 are identical, none differs, 71 are drawn by code in the game
  (signs, banners, beds, chests, shulker boxes, skulls, ...) and approximated by the plugin.
* **A whole mod pack** (All the Mods 10, 494 mod jars): 378,568 model references baked by the game and by
  the plugin: 329,272 are identical (11,960,790 quads), none differs. The rest is what the check cannot
  say anything about: 21,391 use a model that the game's own loader refuses (element rotations that
  are not 0, ±22.5 or ±45 degrees), 26,829 need code of the mod (connected textures, OBJ models, ...) and
  1,076 are drawn by code in the game. Details in `docs/verification.md`.
* **Renders**: scenes with vanilla blocks drawn once with Chunky's own models and once with the plugin's
  models from the vanilla JSON files differ by noise plus a small excess (mean error per pixel 0.012 to
  0.015, two renders of Chunky's own models differ by 0.008 to 0.012). The excess is in blocks where
  Chunky's built-in model is not the game's model (logs, chains, amethyst clusters, levers, looked at
  one by one). Not every differing tile was classified.
* **CPU and GPU**: renders of 315 mod blocks with Chunky's own renderer and with the OpenCL plugin, see
  [Rendering on the GPU](#rendering-on-the-gpu).
* Unit tests for state selection, the config format, JSON cleanup, asset discovery, and settings
  precedence.

Not checked: Windows and macOS (only Linux was used), long GUI sessions, worlds that use a different
mod loader, Minecraft versions other than 1.21.1. See `docs/verification.md`.

## Building and testing

```
./gradlew jar          # build/libs/chunky-mod-blocks-<version>.jar
./gradlew test         # needs the JUnit dependency from Maven Central
```

The build gets `chunky-core` (`2.5.0-SNAPSHOT`) from `https://repo.lemaik.de/` (as `provided`, it is not part of
the jar) and JUnit for the tests from Maven Central.

When the test dependency cannot be downloaded (offline), `tools/run-tests.sh` compiles and runs the
tests with a plain `javac` and the JUnit jar that Gradle itself ships. See the comments in the script for
what it needs.

### Checking against the game yourself

`tools/game-oracle` contains the program that bakes models with the game's own classes. It needs the
NeoForge client jars from a launcher installation (`libraries/net/neoforged/neoforge/<version>/…-client.jar`
and the patched Minecraft jar `libraries/net/minecraft/client/<version>/…-srg.jar`) and Java 21 or
newer. Read its `README.md`.

## Chunky itself

While writing the plugin, bugs and rough edges in Chunky itself were found: an unreachable plugin API
(`PackLoaderFactory`), shared zip file systems that are closed by the "Edit resource packs" dialog,
unsynchronised scene `additionalData`, UTF-8 byte order marks in pack and scene files, and others.
`docs/chunky-core-issues.md` lists them with what was verified. The plugin works without any fix
in Chunky.

## License

GPL-3.0-or-later, like Chunky. See `LICENSE`.
