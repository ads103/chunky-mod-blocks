# How the plugin was checked

This is about version 0.2.0. Sections 3, 4 and 6 are from 0.1.0 and were not repeated.

Everything here was run on one Linux machine, on Minecraft 1.21.1 with NeoForge 21.1.268 and the All the Mods 10
pack (494 mod jars, plus the `kubejs` folder and two generated resource packs of the instance). The plugin ran on an
**unmodified** Chunky, snapshot 2.5.0-SNAPSHOT.495 (`5acb6c2a`). "Verified" means that a program produced the
result and it was read, "not verified" is said where it applies.

| what | how | result |
|---|---|---|
| geometry and texture coordinates against the game's own code | `GameBake` runs the game's classes, the comparison checks every quad | see 1 |
| the same, for a synthetic pack in every test run | `ModBakerGoldenTest` | 352 model references, 3,136 quads, all identical |
| 3D models against the code of NeoForge | `MeshBake` runs its loaders, 300 rays at each model | see 1 |
| signs, chests, beds, shulker boxes, connected textures | against the classes of the game, Fusion and Athena | see 1 |
| unit tests | `tools/run-tests.sh` (JUnit 4) | 125 tests pass |
| rendered pictures | Chunky renders vanilla blocks twice, once with its own models and once with the plugin's, from the game's JSON | noise level, see 3 |
| robustness | every block state of every jar of the pack through the block provider | no crashes, see 4 |
| rendering on the GPU | 514 mod blocks rendered with Chunky's renderer and with chunky-opencl-parity | all look the same, see 7 |
| the user interface | the real Chunky window on a virtual display | the tab is there and works, see 5 |

## 1. Quads against the game's own code

`tools/game-oracle` runs the game's `BlockModel`, `BlockElement` and `FaceBakery` (from the NeoForge client jar)
without the game and dumps the quads for every model reference of every block state file. The comparison
(`GameGolden`, `tools/compare-with-game.sh`) bakes the same references with the plugin and compares the four corners of
every quad (positions within 1e-4, texture coordinates within 2e-4), the texture, and how many quads there are.
Faces without area (the sides of flat elements) are left out on both sides.

**Vanilla Minecraft 1.21.1**, all 1,062 block state files: 5,163 distinct (model, x, y, uvlock) references.
5,092 identical, 0 with a difference, 71 approximated by the plugin because the game draws them with code (signs, hanging signs,
banners, beds, chests, ender chest, shulker boxes, skulls, decorated pot, conduit, end portal, barrier, the light blocks,
structure void, moving piston, lava, water, pitcher crop). 50,899 quads compared, 0 differences.

**The whole pack**, with the mods that are inside of other mods: 379,625 distinct model references (model, x, y, uvlock) from 54,054 block
state files. 1,050 of them name a model that the game's own loader refuses, the others are:

| | model references | share |
|---|---|---|
| identical to the game (same quads, corners, texture, texture area) | 328,812 | 86.9% |
| with a difference | **0** | 0% |
| approximated by the plugin (the game draws them in code, no usable model) | 1,584 | 0.4% |
| not comparable (below) | 48,179 | 12.7% |

11,898,235 quads were compared in the identical ones: **0 differences** in geometry, texture coordinates, texture or number of quads.
1,956,841 of these quads have a texture without a file, where the game shows its magenta pattern. 95% of them are furniture of
BiblioCraft for the wood of mods that are not in the pack.

The not comparable ones are not a result, they are what this check cannot say anything about:

* 21,328 references use a model with a parent that the game's own loader refuses, mostly because of an element rotation other
  than 0, ±22.5 or ±45 degrees ("Invalid rotation 7.5 found, only -45/-22.5/0/22.5/45 allowed").
  In the game these would be missing-model cubes, unless another mod lifts the limit (not checked). The plugin draws them
  as given.
* 26,851 references have a loader that makes the geometry with code: `fusion:model` (connected textures) 19,646, `amendments:wall_lantern`
  1,872, `domum_ornamentum:materially_textured` 1,189, `neoforge:obj` 841, and about 80 more. The OBJ models and the connected textures
  have checks of their own, below. Of the others the plugin draws what is in their files.

**3D models**: `tools/game-oracle` (`MeshBake`) builds OBJ models, `transform` and `visibility` with the loaders of NeoForge 21.1.268. The
plugin has to join triangles to rectangles, so the quads can not be compared one by one. Instead, 300 rays go through each model, and the
comparison looks at what they hit: the distance, the texture and the place in it.

| pack | models | less than 1% of the rays differ | no ray differs |
|---|---|---|---|
| All the Mods 10 | 752 | 752 | 741 |
| All the Mons | 270 | 270 | 269 |
| All the Mods 10 with Cobblemon | 480 | 480 | 479 |
| Big Chad Guys Plus | 1,463 | 1,463 | 1,463 |

124 models that were made for this test run with the unit tests.

**Signs, chests, beds and shulker boxes**: the 82 shapes and states are compared with the model classes of the game (`EntityShapes`).

**Connected textures**: which of the tiles a face shows is compared with the code of Fusion for all 256 combinations of neighbours in
four layouts, and with what Athena draws for 360 random surroundings (`tools/athena-oracle`). There is no difference.

What this does not cover is in `tools/game-oracle/README.md`: block state selection, culling, shading and the loaders
that make geometry by code.

### What the comparison found (and the plugin fixed)

* A texture reference that is the bare name of a variable (`"texture": "all"`, used by the vanilla heavy core model).
* `uvlock`: the game turns the texture of a rotated face by the rotation of the model, adds the rotation of the face with the
  opposite sign, and rebuilds the texture area from two corners so it keeps its direction. The first version of the plugin got
  stairs, trapdoors and many mod models wrong. It was first noticed in a rendered picture, then fixed by transcribing the game's
  algorithm; 21,785 model references of the pack differed before.
* A texture area without height or width (a face that shows one line of pixels, used by food models of a mod): which edge of
  the quad the texture runs along was decided by values that are equal in that case. Decided by the number of quarter turns now.
* Composite models (`neoforge:composite`): NeoForge bakes each child as a model of its own. The children cannot use the texture
  variables of the composite model, the elements of the composite model itself are not used, a child can be a composite model
  again (it inherits the loader of its parent), and `separate_transforms` uses its `base` model. The plugin was more generous
  than that and now follows it.
* Faces that the game bakes with no area were counted as quads.

## 2. Unit tests

125 tests, run by `./gradlew build` with everything from public servers, and by `tools/run-tests.sh` without a connection: the golden test, the block state parser (variants, weights, multipart, `when` with lists, negation, `OR`/`AND`),
the configuration format, JSON that the game reads but Chunky's parser does not (byte order mark, comments, text after the
value), model resolution (parents, texture variables, composite, separate transforms, empty, own loader replacing the parent's),
asset discovery and path safety, settings precedence, the baker (tint guess, sharing of models and quads, a flat texture area,
uvlock turns). Since 0.2.0 also parts outside of the cell, light levels, materials, connected textures, signs, fluids and 3D models. Changing three of the behaviours on purpose (path safety, negation in `when`, the default of `autoDetect`) made
4 tests fail, and the new test for flat texture areas fails with the old code: the tests do check what they say.

## 3. Rendered pictures

Chunky renders a scene twice on the unmodified baseline: once with its own block classes, once with the plugin building the same
vanilla blocks from the game's JSON files (a test-only switch, by default the plugin leaves `minecraft:` blocks to Chunky). The
scenes are rows of block states seen from above (`modtest/gen_vanilla.py` of the session that made this, not part of this repo).
The pictures are path traced with 32 samples per pixel, so two renders of the *same* setup already differ by noise. Mean absolute
error per pixel (0 to 1) on three scenes, measured:

| scene | stock vs stock (two renders) | stock vs plugin |
|---|---|---|
| stairs (facing south) | 0.0081 | 0.0122 |
| walls | 0.0122 | 0.0146 |
| barrels | 0.0108 | 0.0118 |

The plugin renders of the other scenes (stairs from the north 0.0133, trapdoors 0.0137, slabs 0.0128, barrels from the north
0.0094) are in the same range. So the pictures are the same up to noise **and a small excess of 0.001 to 0.004**. The excess is not
noise: a few tiles differ by up to 0.15 where the picture of the blocks differs. The ones that were looked at one by one are blocks where
*Chunky's built-in model is not the game's model*; the plugin's quads for the same blocks are identical to the game's (section 1):

* logs: Chunky's `LogModel` draws the side faces mirrored compared with the game (`chunky-core-issues.md` #11);
* chains lying along x or z: Chunky's `ChainModel` has the texture running the other way round, end for end, than the game's blockstate
  rotation (`x=90,y=90` / `x=90`) gives; for a chain along y the quads are identical (checked by printing both sets of quads);
* amethyst clusters and buds: the built-in sprite model spans the whole block diagonal, the game's `cross` model spans 0.8 to 15.2 of 16;
* levers: the built-in handle sits about 1.35/16 higher than the game's model puts it (the game's handle turns about `y = 1`, the
  built-in one about `y = 2.35`).

Not every differing tile of every scene was classified. A render with the plugin on the unmodified Chunky of the blocks near the
coordinates of the original request (mods found next to the world) shows the mod blocks, without the plugin they are purple
unknown blocks. That picture is in the report of the session, not in this repo.

## 4. Robustness

Every block state file of the 494 jars, with every property combination that the file mentions (611,452 states) through the block
provider: no crashes, 591,391 give a block, 18,522 are approximated by a cube (the log says which and why), 1,491 draw nothing, 48 are
not provided at all (blocks without a model, and `minecraft:` names that Chunky draws itself). 50 seconds on one thread, with a
2 GB heap and no cache resets; the heap that is still in use at the end is 1.2 GB, for the whole pack. (Before the quads were shared
the same run needed more than 4 GB.)

**A large world** (2,858 chunks, 0.2.0): loading it and rendering a few samples took 27.9 seconds with the plugin and 28.2 seconds without it,
with at most 1.5 and 1.8 GB of memory in use. So the plugin makes no difference that can be measured there.

**Lamps**: in a scene at night with 24 lamps of mods the light levels of 18 were found. The other six are weaker than the lamps next to
them, which is the known limit of this method.

## 5. The user interface

Run on a virtual display (Xvfb, software rendering), not on the user's screen:

* The real Chunky window with the plugin loaded from `chunky.json`: "Mod blocks" is the last entry of the list of render controls
  (see the picture in the README). Selecting it shows the controls; the text wraps within the panel after a layout fix that this
  check found.
* The tab on its own, driven in code like a user would: a fresh scene, a scene with a world (the mods next to it are found and counted),
  turning the detection off and listing paths (the scene's `additionalData` has them afterwards), saving them as the default (the
  settings of Chunky have them afterwards), opening the list of blocks that are not drawn exactly.

* With 0.2.0, a program opened a saved scene in the real window and clicked through it: the blocks of mods in the scene are in the list of
  the *Materials* tab (this did not work at first and was fixed), the switch for the light changes the setting in the scene, and a render on
  the GPU in this window looks the same as one by Chunky's own renderer.

**Not verified**: the file and folder dialogs (they cannot be driven without a window manager), the *Reload chunks* button with a
real scene, how the list of problem blocks fills while chunks load in a real session, and anything on Windows or macOS.

## 6. Things that were wrong and were corrected

* The first "vanilla differential" never ran the plugin (it was not enabled in `chunky.json`), so it proved nothing. The harness
  now refuses to compare when the log does not show that the plugin produced blocks.
* A suspicion that plain textured cubes of Chunky are mirrored compared with the game was wrong (`AABBModel` flips `v` on top faces);
  only `LogModel` deviates.
* The claim that the game reads mod JSON leniently was wrong (strict Gson: byte order mark yes, comments no, text after the value is
  ignored). The plugin accepts comments anyway, it is more lenient than the game.
* The claim that Chunky does not reset `additionalData` for a new scene was wrong.
* A first reading that "the plugin needs Forge" was wrong for this pack: it is NeoForge.
* The first uvlock rewrite of the plugin matched the game on stairs, but not on faces with their own rotation, which the first
  comparison with the game's code showed.

## 7. Rendering on the GPU

514 blocks of 88 mods were rendered with Chunky's own path tracer and with
[chunky-opencl-parity](https://github.com/ads103/chunky-opencl-parity) 0.5.0. The images were compared area by area: the mean difference of
the color in tiles of 24 x 24 pixels, on a scale from 0 to 1. A difference of 0.02 is hard to see.

* 315 blocks in their default state on a flat floor, seen from above. 225 of the names were drawn at random from all names of the pack that
  have geometry, 45 were chosen because layers of their models are in the same plane, 45 because their models reach out of the
  cell of the block. Here every block was compared on its own: a block counts as different if the mean error is above 0.012 and more than
  twice that of two renders by Chunky itself. **No block differs.** With 0.1.0 and release 0.4.1 it was one.
* 21 images of 3D models, connected textures, signs, chests, beds, shulker boxes, fluids, dyed blocks and full blocks from all sides, two of
  unknown blocks, two of blocks that reach far out of their cell, and one of 24 lamps at night. No tile is over 0.02, the worst one is 0.0169.

**Not verified**: other GPUs than one AMD card (`gfx1100`, Linux), and the original chunky-opencl plugin with this version.
