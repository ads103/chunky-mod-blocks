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

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The geometry and texture coordinates are checked against the game in {@link ModBakerGoldenTest}. */
public class ModBakerTest {
  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  @Before
  public void configure() {
    ModAssets.configure(Collections.singletonList(folder.getRoot()), Collections.emptyList());
  }

  @After
  public void clean() {
    ModAssets.configure(Collections.emptyList(), Collections.emptyList());
  }

  private void model(String name, String json) throws IOException {
    File file = new File(folder.getRoot(), "assets/t/models/block/" + name + ".json");
    file.getParentFile().mkdirs();
    Files.write(file.toPath(), json.getBytes(StandardCharsets.UTF_8));
  }

  private static ModBaker.Baked bake(String name) {
    return ModBaker.bake("t:test", new ModBlockStates.ModelRef(ResourceLocation.parse("t:block/" + name), 0, 0, false, 1));
  }

  @Test
  public void aModelThatIsEmptyDrawsNothing() throws IOException {
    model("air", "{}");
    ModBaker.Baked baked = bake("air");
    assertTrue(baked.quads.isEmpty());
    assertFalse(baked.approximated);
  }

  @Test
  public void aModelThatOnlyHasAParticleIsDrawnByTheCodeOfTheModAndShownAsACube() throws IOException {
    model("chest", "{\"parent\":\"minecraft:builtin/entity\",\"textures\":{\"particle\":\"t:block/p\"}}");
    model("marker", "{\"textures\":{\"particle\":\"t:block/p\"}}");
    for (String name : new String[] {"chest", "marker"}) {
      ModBaker.Baked baked = bake(name);
      assertEquals(name, 6, baked.quads.size());
      assertTrue(name, baked.approximated);
    }
  }

  @Test
  public void aMissingModelIsShownAsACube() {
    ModBaker.Baked baked = bake("nothing_here");
    assertEquals(6, baked.quads.size());
    assertTrue(baked.approximated);
  }

  @Test
  public void aFullOpaqueCubeIsRecognised() throws IOException {
    model("cube", "{\"textures\":{\"all\":\"t:block/x\"},\"elements\":[{\"from\":[0,0,0],\"to\":[16,16,16],"
      + "\"faces\":{\"down\":{\"texture\":\"#all\"},\"up\":{\"texture\":\"#all\"},\"north\":{\"texture\":\"#all\"},"
      + "\"south\":{\"texture\":\"#all\"},\"west\":{\"texture\":\"#all\"},\"east\":{\"texture\":\"#all\"}}}]}");
    ModBaker.Baked baked = bake("cube");
    assertEquals(6, baked.quads.size());
    assertFalse(baked.approximated);
    // the texture is missing here, which is drawn with a checkerboard that has no holes
    assertTrue(baked.fullOpaqueCube);
  }

  @Test
  public void flatElementsKeepOnlyTheirFacesWithArea() throws IOException {
    model("flat", "{\"textures\":{\"all\":\"t:block/x\"},\"elements\":[{\"from\":[0,0,8],\"to\":[16,16,8],"
      + "\"faces\":{\"north\":{\"texture\":\"#all\"},\"south\":{\"texture\":\"#all\"},\"up\":{\"texture\":\"#all\"},"
      + "\"down\":{\"texture\":\"#all\"}}}]}");
    assertEquals(2, bake("flat").quads.size());
  }

  private static final String CUBE_FACES = "\"faces\":{\"down\":{\"texture\":\"#all\",\"tintindex\":0},"
    + "\"up\":{\"texture\":\"#all\",\"tintindex\":0},\"north\":{\"texture\":\"#all\",\"tintindex\":0},"
    + "\"south\":{\"texture\":\"#all\",\"tintindex\":0},\"west\":{\"texture\":\"#all\",\"tintindex\":0},"
    + "\"east\":{\"texture\":\"#all\",\"tintindex\":0}}";

  private void tintedCube(String name, String texture) throws IOException {
    model(name, "{\"textures\":{\"all\":\"t:block/" + texture + "\"},\"elements\":[{\"from\":[0,0,0],"
      + "\"to\":[16,16,16]," + CUBE_FACES + "}]}");
  }

  @Test
  public void theTintIsGuessedFromTheNamesOfTheBlockAndTheTexture() throws IOException {
    tintedCube("plain", "stone");
    tintedCube("greens", "oak_leaves");
    ModBlockStates.ModelRef plain = new ModBlockStates.ModelRef(ResourceLocation.parse("t:block/plain"), 0, 0, false, 1);
    ModBlockStates.ModelRef greens = new ModBlockStates.ModelRef(ResourceLocation.parse("t:block/greens"), 0, 0, false, 1);
    assertEquals(se.llbit.chunky.model.Tint.NONE, ModBaker.bake("t:stone_thing", plain).tints.get(0));
    assertEquals(se.llbit.chunky.model.Tint.BIOME_FOLIAGE, ModBaker.bake("t:stone_thing", greens).tints.get(0));
    assertEquals(se.llbit.chunky.model.Tint.BIOME_FOLIAGE, ModBaker.bake("t:Maple_Leaves", plain).tints.get(0));
    assertEquals(se.llbit.chunky.model.Tint.BIOME_GRASS, ModBaker.bake("t:tall_grass", plain).tints.get(0));
    assertEquals(se.llbit.chunky.model.Tint.BIOME_GRASS, ModBaker.bake("t:fern", plain).tints.get(0));
    // foliage wins over grass, whichever of the two names says it
    assertEquals(se.llbit.chunky.model.Tint.BIOME_FOLIAGE, ModBaker.bake("t:grass_leaves", plain).tints.get(0));
    assertEquals(se.llbit.chunky.model.Tint.BIOME_FOLIAGE, ModBaker.bake("t:tall_grass", greens).tints.get(0));
  }

  @Test
  public void blocksWithTheSameTintGuessShareTheBakedModel() throws IOException {
    tintedCube("plain", "stone");
    ModBlockStates.ModelRef ref = new ModBlockStates.ModelRef(ResourceLocation.parse("t:block/plain"), 0, 0, false, 1);
    assertSame(ModBaker.bake("t:a", ref), ModBaker.bake("t:b", ref));
    assertSame(ModBaker.bake("t:oak_leaves", ref), ModBaker.bake("t:birch_leaves", ref));
    assertNotSame(ModBaker.bake("t:a", ref), ModBaker.bake("t:oak_leaves", ref));
  }

  @Test
  public void equalQuadsOfDifferentModelsAreTheSameObject() throws IOException {
    tintedCube("one", "stone");
    tintedCube("two", "dirt");
    ModBaker.Baked one = bake("one");
    ModBaker.Baked two = bake("two");
    assertEquals(6, one.quads.size());
    for (int i = 0; i < 6; i++) {
      assertSame(one.quads.get(i), two.quads.get(i));
    }
    // a different shape is a different quad
    model("slab", "{\"textures\":{\"all\":\"t:block/stone\"},\"elements\":[{\"from\":[0,0,0],\"to\":[16,8,16],"
      + CUBE_FACES + "}]}");
    assertNotSame(one.quads.get(1), bake("slab").quads.get(1));
  }

  @Test
  public void aTextureAreaWithoutHeightStillRunsAlongTheRightEdge() throws IOException {
    // a face that shows one line of pixels: u runs from 8 to 10, v is 7.5 and does not change
    model("line", "{\"textures\":{\"all\":\"t:block/x\"},\"elements\":[{\"from\":[2,0,2],\"to\":[6,0,10],"
      + "\"faces\":{\"up\":{\"texture\":\"#all\",\"uv\":[8,7.5,10,7.5]},"
      + "\"down\":{\"texture\":\"#all\",\"uv\":[8,7.5,10,7.5],\"rotation\":90}}}]}");
    ModBaker.Baked baked = bake("line");
    assertEquals(2, baked.quads.size());
    for (se.llbit.math.Quad quad : baked.quads) {
      // the pixels of the line change along the x axis of the quad, nothing changes along its y axis
      // (a quad keeps its texture area as the start and the length of u and of v)
      assertTrue(Math.abs(quad.uv.y) > 1e-9);
      assertEquals(0, quad.uv.w, 1e-12);
      // and the x axis is the edge that the texture runs along: the face that is turned by 90
      // degrees has it on the other edge of the face (it is 4 long in x, 8 long in z)
      double length = Math.sqrt(quad.xv.lengthSquared());
      assertEquals(quad.n.y > 0 ? 0.25 : 0.5, length, 1e-9);
    }
  }

  @Test
  public void uvlockTurnsTheTextureBySideAndRotation() {
    // The side faces turn with the block around the y axis, so nothing changes for them, the top and
    // bottom faces turn. Checked against the game's quads in the golden test.
    assertEquals(0, ModBaker.uvLockTurns(ModelData.Direction.NORTH, 0, 90));
    assertEquals(0, ModBaker.uvLockTurns(ModelData.Direction.EAST, 0, 270));
    assertEquals(1, ModBaker.uvLockTurns(ModelData.Direction.UP, 0, 90));
    assertEquals(2, ModBaker.uvLockTurns(ModelData.Direction.UP, 0, 180));
    assertEquals(3, ModBaker.uvLockTurns(ModelData.Direction.UP, 0, 270));
    assertEquals(3, ModBaker.uvLockTurns(ModelData.Direction.DOWN, 0, 90));
    assertEquals(0, ModBaker.uvLockTurns(ModelData.Direction.UP, 0, 0));
    assertNotNull(ModelData.Direction.UP);
  }
}
