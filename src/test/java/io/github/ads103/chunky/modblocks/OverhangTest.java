/*
 * Copyright (c) 2026 Chunky contributors
 *
 * This file is part of Chunky.
 *
 * Chunky is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Chunky is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License
 * along with Chunky.  If not, see <http://www.gnu.org/licenses/>.
 */
package io.github.ads103.chunky.modblocks;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import se.llbit.chunky.block.Block;
import se.llbit.chunky.block.BlockSpec;
import se.llbit.chunky.block.MinecraftBlockProvider;
import se.llbit.chunky.block.minecraft.Air;
import se.llbit.chunky.chunk.BlockPalette;
import se.llbit.chunky.entity.Entity;
import se.llbit.math.Octree;
import se.llbit.math.Ray;
import se.llbit.math.Vector3;
import se.llbit.math.Vector3i;
import se.llbit.nbt.CompoundTag;
import se.llbit.nbt.StringTag;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** Puts blocks into an octree the way Chunky does it when it loads chunks. */
public class OverhangTest {
  private static final Vector3i ORIGIN = new Vector3i(-160, 16, 320);

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  private List<se.llbit.chunky.block.BlockProvider> providersBefore;
  private BlockPalette palette;
  private final Octree octree = new Octree("PACKED", 4);
  private final List<Entity> entities = new ArrayList<>();

  @Before
  public void configure() throws IOException {
    ModAssets.configure(Collections.singletonList(folder.getRoot()), Collections.emptyList());
    providersBefore = new ArrayList<>(BlockSpec.blockProviders);
    BlockSpec.blockProviders.clear();
    BlockSpec.blockProviders.add(new ModBlockProvider(null));
    BlockSpec.blockProviders.add(new MinecraftBlockProvider());
    palette = new BlockPalette();
    // A chair whose back is one and a half blocks high, and a table.
    block("chair", "{\"from\":[2,0,2],\"to\":[14,8,14],\"faces\":{\"up\":{\"texture\":\"#a\"}}},"
      + "{\"from\":[2,8,2],\"to\":[14,24,4],\"faces\":{\"north\":{\"texture\":\"#a\",\"uv\":[0,0,12,16]},"
      + "\"south\":{\"texture\":\"#a\",\"uv\":[0,0,12,16]},"
      + "\"up\":{\"texture\":\"#a\"}}}");
    block("table", "{\"from\":[0,14,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#a\"},\"down\":{\"texture\":\"#a\"}}}");
  }

  @After
  public void clean() {
    BlockSpec.blockProviders.clear();
    BlockSpec.blockProviders.addAll(providersBefore);
    ModAssets.configure(Collections.emptyList(), Collections.emptyList());
  }

  private void block(String name, String elements) throws IOException {
    write("models/block/" + name, "{\"textures\":{\"a\":\"t:block/a\"},\"elements\":[" + elements + "]}");
    write("blockstates/" + name, "{\"variants\":{\"\":{\"model\":\"t:block/" + name + "\"}}}");
  }

  private void write(String name, String json) throws IOException {
    File file = new File(folder.getRoot(), "assets/t/" + name + ".json");
    file.getParentFile().mkdirs();
    Files.write(file.toPath(), json.getBytes(StandardCharsets.UTF_8));
  }

  private static CompoundTag tag(String name, String... properties) {
    CompoundTag tag = new CompoundTag();
    tag.add("Name", new StringTag(name));
    if (properties.length > 0) {
      CompoundTag values = new CompoundTag();
      for (int i = 0; i < properties.length; i += 2) {
        values.add(properties[i], new StringTag(properties[i + 1]));
      }
      tag.add("Properties", values);
    }
    return tag;
  }

  /** Put a block into the scene, at a place relative to its origin. */
  private Block put(int x, int y, int z, CompoundTag tag) {
    int id = palette.put(tag);
    Block block = palette.get(id);
    octree.set(id, x, y, z);
    if (block.hasEntities()) {
      entities.addAll(block.createEntities(new Vector3(ORIGIN.x + x, ORIGIN.y + y, ORIGIN.z + z)));
      assertFalse("the block stays", block.isReplacedByEntities());
    }
    return block;
  }

  /** The end of loading. */
  private void finish() {
    for (Entity entity : entities) {
      assertTrue(entity.primitives(new Vector3()).isEmpty());
      assertNull("not saved", entity.toJson());
      entity.loadDataFromOctree(octree, palette, ORIGIN);
    }
  }

  private Block at(int x, int y, int z) {
    return octree.getBlock(x, y, z, palette);
  }

  private static int quads(Block block) {
    return ((ModBlock) block).cells().own().quads.size();
  }

  @Test
  public void aPartIsPutIntoTheAirAboveTheBlock() {
    Block chair = put(5, 5, 5, tag("t:chair"));
    finish();
    assertSame(chair, at(5, 5, 5));
    assertEquals("the seat and the back, without its top", 3, quads(chair));
    Block above = at(5, 6, 5);
    assertEquals("the back with its top", 3, quads(above));
    assertEquals("material settings go by the name", "t:chair", above.name);
    assertFalse(above.hasEntities());
    for (int[] other : new int[][] {{5, 7, 5}, {5, 4, 5}, {4, 6, 5}, {5, 6, 4}}) {
      assertSame(Air.INSTANCE, at(other[0], other[1], other[2]));
    }

    Ray ray = new Ray();
    ray.setCurrentMaterial(Air.INSTANCE);
    ray.o.set(5.5, 6.25, 6.9);
    ray.d.set(0, 0, -1);
    assertTrue(octree.enterBlock(null, ray, palette));
    assertEquals(1.65, ray.distance, 1e-9);
  }

  @Test
  public void sameSurroundingsShareABlock() {
    for (int x = 1; x < 15; x += 2) {
      put(x, 5, 5, tag("t:chair"));
    }
    int before = palette.getPalette().size();
    finish();
    assertEquals(before + 1, palette.getPalette().size());
    assertSame(at(1, 6, 5), at(13, 6, 5));
    assertEquals("one is enough to be told when everything is in place", 1, entities.size());
  }

  @Test
  public void aPartSharesTheCellWithOtherBlocks() {
    put(1, 5, 5, tag("t:chair"));
    put(1, 6, 5, tag("t:table"));
    put(3, 5, 5, tag("t:chair"));
    put(3, 6, 5, tag("minecraft:oak_slab", "type", "bottom", "waterlogged", "true"));
    finish();
    assertEquals(2 + 3, quads(at(1, 6, 5)));
    assertEquals("t:table", at(1, 6, 5).name);
    assertEquals(6 + 3, quads(at(3, 6, 5)));
    assertEquals("minecraft:oak_slab", at(3, 6, 5).name);
    assertTrue(at(3, 6, 5).isWaterlogged());
  }

  @Test
  public void solidBlocksStayAsTheyAre() {
    put(1, 5, 5, tag("t:chair"));
    Block stone = put(1, 6, 5, tag("minecraft:stone"));
    put(3, 5, 5, tag("t:chair"));
    octree.set(Octree.ANY_TYPE, 3, 6, 5);
    put(5, 5, 5, tag("t:chair"));
    Block lava = put(5, 6, 5, tag("minecraft:lava"));
    put(7, 5, 5, tag("t:chair"));
    Block torch = put(7, 6, 5, tag("minecraft:torch")); // or the chair would glow
    int before = palette.getPalette().size();
    finish();
    assertSame(stone, at(1, 6, 5));
    assertSame(palette.stone, at(3, 6, 5));
    assertSame(lava, at(5, 6, 5));
    assertSame(torch, at(7, 6, 5));
    assertEquals(before, palette.getPalette().size());
  }

  @Test
  public void theEdgeOfTheSceneIsNoProblem() {
    put(0, 15, 0, tag("t:chair"));
    finish();
    assertEquals(3, quads(at(0, 15, 0)));
  }

  @Test
  public void leftoversOfInterruptedLoadingAreIgnored() {
    put(5, 5, 5, tag("t:chair"));
    octree.set(palette.airId, 5, 5, 5); // the next scene has no block there
    finish();
    assertSame(Air.INSTANCE, at(5, 6, 5));
  }

  /** Chunky saves the tags of the blocks and makes the blocks from them when the scene is opened. */
  @Test
  public void partsAreThereWhenASavedSceneIsOpened() throws IOException {
    put(1, 5, 5, tag("t:chair"));
    put(3, 5, 5, tag("t:chair"));
    put(3, 6, 5, tag("minecraft:oak_slab", "type", "bottom"));
    finish();
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    palette.write(new DataOutputStream(bytes));

    BlockPalette saved = BlockPalette.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    assertEquals("t:chair", octree.getBlock(1, 6, 5, saved).name);
    assertEquals(3, quads(octree.getBlock(1, 6, 5, saved)));
    assertEquals(9, quads(octree.getBlock(3, 6, 5, saved)));

    // Without the mod, what was there before is left.
    ModAssets.configure(Collections.emptyList(), Collections.emptyList());
    saved = BlockPalette.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    assertSame(Air.INSTANCE, octree.getBlock(1, 6, 5, saved));
    Block slab = octree.getBlock(3, 6, 5, saved);
    assertEquals("minecraft:oak_slab", slab.name);
    assertFalse(slab instanceof ModBlock);
  }
}
