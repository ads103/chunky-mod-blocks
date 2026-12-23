# Chunky Mod Blocks

A plugin for [Chunky](https://github.com/chunky-dev/chunky) 2.5 (snapshot) that renders the blocks that
Minecraft mods add to a world. Chunky only knows the blocks of vanilla Minecraft and draws every other
block as a "?" (unknown block). With this plugin the blocks are built from what the mods ship: the
block states, the models and the textures in the mod jars. It has no list of mods or blocks: it reads the files of
whatever mods you have.

![Machines from Mekanism, Powah, Applied Energistics 2, Create, Ender IO and other mods, rendered in Chunky](docs/images/machines.png)

> ### This plugin was built by Claude Code
> All of the code, tests and documentation in this repository was written by
> [Claude Code](https://claude.com/claude-code), Anthropic's AI coding agent (models: Claude Sonnet 5.5, and Claude
> Opus 5.6 for the work after 0.1.0 and on GPU rendering), at the request of [ads103](https://github.com/ads103). It is not affiliated
> with or endorsed by the Chunky project, Mojang, or the authors of any mod.
>
> Claude Code checked its work against the game's own code and by comparing renders (see
> [How it was checked](#how-it-was-checked)). Apart from that, the result has only had brief manual testing so far.
> Expect bugs.

It was made for Minecraft **1.21.1 on NeoForge** (the All the Mods 10 pack), and also tested with the files of packs for
**Forge 1.20.1** and **Fabric 1.20.1**. It does not use anything from the mod loaders themselves, only the files in the jars.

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

3D models (Create, Immersive Engineering, XyCraft, Neo Vitae), connected textures on the wall, the floor and the window
(Rechiseled, Chipped), signs, chests, a shulker box, a fluid, and glass in the colors of the dyes (Ender IO):

![A workshop with big wheels](docs/images/workshop.png)

Lamps give off as much light as in the world:

![A courtyard at night with lamps in several colors](docs/images/night.png)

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
   "plugins": ["chunky-mod-blocks-0.2.0.jar"]
   ```
4. Start Chunky, open the world and load the chunks as usual.

Without the entry in `chunky.json` Chunky does not load the plugin and draws the blocks of mods as unknown blocks.

Chunky logs a warning that the plugin "was developed for Chunky 2.5.0 but this is Chunky 2.5.0-DEV.…". That is
Chunky comparing the version names for equality, every plugin gets it on a snapshot. It is harmless.

If the mods are in the game folder next to the world (`<game folder>/saves/<world>`), that is all. The
plugin finds them (see below) and the blocks appear.

If you have used 0.1.0: remove its jar and change the name in `chunky.json`. Load the chunks of old scenes again (*Reload chunks* in
the *Mod blocks* tab), because much of what is new is found out while chunks are loaded.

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
     "modBlocks": { "autoDetect": true, "paths": ["/home/me/mods", "/home/me/extra/mod.jar"], "light": true }
   }
   ```
   `paths` can name a folder with jars (a `mods` folder), a single jar, or a folder that is a resource
   pack (it has an `assets` folder). `light` is the switch *Blocks give off as much light as in the world*.
3. **The default settings** of Chunky (`~/.chunky/chunky.json`, key `modBlocks`, same format).
4. **Automatic detection**: if the world is in `<game folder>/saves/<world>`, the plugin uses the
   `mods` folder of the game folder, `kubejs`, the folders in `dynamic-resource-pack-cache/` (they
   contain textures that other mods generate at start-up), and the packs that Open Loader, Paxi and Global Packs load.

Paths that are given on the command line with `-Dchunky.modblocks.paths=/path/to/mods:/other/mod.jar`
are added to the result in every case. That is the only way that works with the headless
`-render` option without a scene file that has the setting.

The vanilla textures and models that mod models refer to come from the Minecraft jar that Chunky uses
(if Chunky has resource packs loaded, the plugin uses them for the `minecraft:` textures too). Resource packs that are
enabled in Chunky can also change the look of mods. The ones that are enabled in the game are not used by themselves, add them in
Chunky.

## Rendering on the GPU

The plugin works together with [chunky-opencl-parity](https://github.com/ads103/chunky-opencl-parity), a fork of
Chunky's OpenCL plugin. Install both and select `ChunkyCL` as the renderer of the scene.

**Use its [release 0.5.0](https://github.com/ads103/chunky-opencl-parity/releases) or newer.** Older releases draw some blocks
differently than Chunky's own renderer (see its README), and are much slower.

With the current versions of both, blocks look the same on the GPU as with Chunky's own renderer, up to the noise of the renders. This
was tested with 514 blocks of 88 mods, on one AMD GPU on Linux. Details in `docs/verification.md`.

## What it does

**Shapes**

* Block states with `variants` and `multipart`, and JSON models with everything that the game reads from them. The result is built the
  way Minecraft builds it and was compared with it (see [How it was checked](#how-it-was-checked)).
* 3D models in OBJ files, and `transform`, `visibility` and combined models (`composite`, `separate_transforms`) of Forge, NeoForge and
  Fabric's Porting Library.
* Models that reach out of the cell of their block, like the back of a chair or a water wheel. Chunky itself can't draw these parts.
* Blocks that the game draws with code, if mods use the code of the game for them: signs with their text, chests, beds, shulker boxes
  and fluids.
* Models for a loader that the plugin does not know: it draws what their files contain or name (other models, textures).

**Textures and colors**

* Textures that connect to the blocks next to them, in the formats of Fusion, Athena and CTM. Many mods use one of these.
* Transparent and translucent textures. The faces between two blocks of the same glass are left out, like in the game.
* Grass and foliage get the color of the biome. Blocks in the colors of the dyes that only have a gray texture get the color that is in
  their name.

**Light and materials**

* Lamps give off as much light as they do in the world. That is in the code of a mod, but the light that the game saved in the world tells
  it too. It can be switched off.
* The blocks of mods in the scene are in the list of Chunky's *Materials* tab, where you can make them glow, shine or reflect.

It reads the files that a world needs, not all of the pack. For a world with 2,858 chunks Chunky needed about 28 seconds and the same
amount of memory with and without the plugin.

## How much of a pack that is

This is the share of the blocks for which the plugin finds all of the shape and the textures in the files of five packs:

| Pack | Loader | Blocks | 0.1.0 | 0.2.0 |
|---|---|---:|---:|---:|
| All the Mods 10 | NeoForge 1.21.1 | 52,890 | 84.6% | 87.3% |
| All the Mons | NeoForge 1.21.1 | 32,261 | 92.0% | 95.9% |
| All the Mods 10 with Cobblemon | NeoForge 1.21.1 | 47,198 | 85.1% | 89.6% |
| Better MC 4 | Forge 1.20.1 | 14,289 | 95.2% | 98.3% |
| Big Chad Guys Plus | Fabric 1.20.1 | 15,574 | 95.0% | 98.5% |

It is a count of a program that looks at the files, not of blocks that were compared with the game by eye. About 3,900 of the 6,700
blocks that are missing in All the Mods 10 are furniture for the wood of mods that are not in the pack, so their textures do not exist.

## What it does not do

* **Shapes that only exist in the code of a mod**: pipes and cables with their connections, tanks with their content, moving parts, and
  animated models (GeckoLib). You see the model that the files have for the block, or a cube with its texture. If there is
  neither, nothing is drawn. The *Mod blocks* tab and the log list these blocks.
* **Colors from the code of a mod** are not known. Those of dyed blocks are guessed from their names and can be a bit different or
  wrong, all others are left out, so the block has the color of its texture.
* **Light** is only found where the light of a block is brighter than what comes from the blocks around it. A dim lamp that always stands
  next to brighter ones stays dark. Set it in the *Materials* tab.
* If a model is chosen at random in the game, the most common one is used at all places.
* Chunky's own renderer draws only the first of several see-through layers in a block.
* Animated textures show the first picture. Fluids have no waves.
* Mobs, items in frames and other entities of mods are not drawn.
* Forge before 1.20.1 and Minecraft versions after 1.21.1 are not tested.

## Known risk without a fix in Chunky

The settings of a scene are stored in Chunky's `additionalData` object, which in Chunky 2.5 is shared
by all copies of the scene without synchronisation. Adding a *new* key to it while Chunky saves the scene
at the same moment throws an exception in Chunky's scene manager thread and can leave a damaged scene
file. This was reproduced with a stress test against Chunky itself, not with this plugin's tab, which hits
it at most the first time its settings are saved to a scene (after that it replaces the value of the
existing key with a new object, which is safe). A fix for Chunky is prepared, see below.

## How it was checked

This is not a guess about how Minecraft draws blocks, the baking is compared with Minecraft's own code.

* **A whole mod pack** (All the Mods 10, 494 jars and the mods inside of them): 378,575 model references were built by the game and by the
  plugin. 328,812 are identical (11.9 million faces), **none differs**. For the rest the game's code has no result to compare with: 48,179
  need the code of a mod or are refused by the game, and 1,584 are drawn by code in the game.
* **Minecraft itself**: of 5,163 model references 5,092 are identical, none differs, and 71 are drawn by code in the game.
* **3D models** against the code of NeoForge: 300 rays at each of the 2,965 models of four packs. In each model less than 1% of the rays
  see something else, in 2,952 models none.
* **Signs, chests, beds and shulker boxes**: all 82 shapes are the same as in the game.
* **Connected textures**: all 256 combinations of neighbours against Fusion, 360 random surroundings against Athena.
* **CPU and GPU**: 514 blocks of 88 mods, see [Rendering on the GPU](#rendering-on-the-gpu).
* 125 automatic tests, among them parts of the comparisons above. GitHub runs them after each change.

Not checked: Windows and macOS (only Linux was used), long sessions in the user interface, and pictures next to screenshots of the
game. For the packs of Forge and Fabric only the files were checked, not worlds that were made with them. See
`docs/verification.md`.

## Building and testing

```
./gradlew build        # build/libs/chunky-mod-blocks-<version>.jar, and runs all tests
```

It needs JDK 17. Gradle downloads Chunky (snapshot `2.5.0-SNAPSHOT.495.g5acb6c2`, only to compile against, it is not part of the jar)
from `https://repo.lemaik.de/` and JUnit from Maven Central. Without a connection, `tools/run-tests.sh` runs the tests with the JUnit
that comes with Gradle.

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
