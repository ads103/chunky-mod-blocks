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
import se.llbit.chunky.block.Block;
import se.llbit.chunky.block.BlockProvider;
import se.llbit.chunky.block.BlockSpec;
import se.llbit.chunky.block.MinecraftBlockProvider;
import se.llbit.chunky.chunk.BlockPalette;
import se.llbit.chunky.entity.Entity;
import se.llbit.chunky.model.QuadModel;
import se.llbit.chunky.resources.BitmapImage;
import se.llbit.json.JsonParser;
import se.llbit.math.Octree;
import se.llbit.math.Quad;
import se.llbit.math.Ray;
import se.llbit.math.Vector3;
import se.llbit.math.Vector3i;
import se.llbit.nbt.CompoundTag;
import se.llbit.nbt.StringTag;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Textures that depend on the blocks next to a block, from the files of a mod to the octree of a scene. */
public class ConnectedTexturesTest {
  private static final Vector3i ORIGIN = new Vector3i(-160, 16, 320);

  @Rule
  public TestPack pack = new TestPack();

  private final List<BlockProvider> providersBefore = new ArrayList<>(BlockSpec.blockProviders);
  private BlockPalette palette;
  private final Octree octree = new Octree("PACKED", 4);
  private final List<Entity> entities = new ArrayList<>();

  @Before
  public void start() {
    BlockSpec.blockProviders.clear();
    BlockSpec.blockProviders.add(new ModBlockProvider(null));
    BlockSpec.blockProviders.add(new MinecraftBlockProvider());
    palette = new BlockPalette();
  }

  @After
  public void end() {
    BlockSpec.blockProviders.clear();
    BlockSpec.blockProviders.addAll(providersBefore);
  }

  /** The number of the tile is in the red and the green part of the color: column and row. */
  private void sheet(String name, int columns, int rows, String fusion) throws IOException {
    int[] colors = new int[columns * rows];
    for (int i = 0; i < colors.length; i++) {
      colors[i] = 0xFF000000 | i % columns << 16 | i / columns << 8;
    }
    pack.texture(name, columns, colors);
    pack.file("assets/t/textures/block/" + name + ".png.mcmeta", "{\"fusion\":{\"type\":\"connecting\"," + fusion + "}}");
  }

  private void put(int x, int y, int z, String name, String... properties) {
    CompoundTag tag = new CompoundTag();
    tag.add("Name", new StringTag(name));
    CompoundTag values = new CompoundTag();
    for (int i = 0; i < properties.length; i += 2) {
      values.add(properties[i], new StringTag(properties[i + 1]));
    }
    tag.add("Properties", values);
    int id = palette.put(tag);
    octree.set(id, x, y, z);
    if (palette.get(id).hasEntities()) {
      entities.addAll(palette.get(id).createEntities(new Vector3(ORIGIN.x + x, ORIGIN.y + y, ORIGIN.z + z)));
    }
  }

  private void finish() {
    for (Entity entity : entities) {
      entity.loadDataFromOctree(octree, palette, ORIGIN);
    }
  }

  /** @return Column and row of the tile on a side of a block, "" if the side is not drawn */
  private static String tile(BlockPalette palette, Octree octree, int x, int y, int z, int nx, int ny, int nz) {
    Block block = octree.getBlock(x, y, z, palette);
    QuadModel model = (QuadModel) ((ModBlock) block).getModel();
    for (int i = 0; i < model.getQuads().length; i++) {
      Quad quad = model.getQuads()[i];
      if (quad.n.x == nx && quad.n.y == ny && quad.n.z == nz) {
        BitmapImage image = model.getTextures()[i].getBitmap();
        int argb = image.getPixel(0, 0);
        return (argb >>> 24) == 0 ? "" : (argb >> 16 & 255) + "," + (argb >> 8 & 255);
      }
    }
    return "";
  }

  private String south(int x, int y, int z) {
    return tile(palette, octree, x, y, z, 0, 0, 1);
  }

  @Test
  public void tilesAreChosenByTheBlocksAround() throws IOException {
    sheet("sheet", 4, 1, "\"layout\":\"horizontal\"");
    pack.block("wall", "{\"loader\":\"fusion:model\",\"type\":\"connecting\",\"connections\":{\"type\":\"is_same_block\"},"
      + "\"textures\":{\"all\":\"t:block/sheet\"}," + TestPack.CUBE + "}");
    pack.block("other", "{\"textures\":{\"all\":\"t:block/x\"}," + TestPack.CUBE + "}");
    for (int x = 4; x < 7; x++) {
      put(x, 5, 5, "t:wall");
    }
    put(7, 5, 5, "t:other");
    put(4, 8, 5, "t:wall");
    put(15, 5, 5, "t:wall");
    finish();
    String alone = south(4, 8, 5);
    String left = south(4, 5, 5);
    String middle = south(5, 5, 5);
    String right = south(6, 5, 5);
    assertEquals("0,0", alone);
    assertEquals("four different tiles", 4, java.util.Set.of(alone, left, middle, right).size());
    assertEquals("the edge of the scene", alone, south(15, 5, 5));
    assertEquals("the same from behind, where left is right", right, tile(palette, octree, 4, 5, 5, 0, 0, -1));

    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    palette.write(new DataOutputStream(bytes));
    BlockPalette saved = BlockPalette.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    assertEquals("a saved scene looks the same", middle, tile(saved, octree, 5, 5, 5, 0, 0, 1));
  }

  @Test
  public void theSidesBetweenGlassAreNotDrawn() throws IOException {
    pack.texture("tinted", 1, 0x80102030);
    pack.block("glass", "{\"textures\":{\"all\":\"t:block/tinted\"}," + TestPack.CUBE + "}");
    put(5, 5, 5, "t:glass");
    put(6, 5, 5, "t:glass");
    finish();
    assertEquals("", tile(palette, octree, 5, 5, 5, 1, 0, 0));
    assertEquals("16,32", tile(palette, octree, 5, 5, 5, -1, 0, 0));
    assertEquals("", tile(palette, octree, 6, 5, 5, -1, 0, 0));
  }

  /** @return The height of a block there, 0 if there is nothing */
  private double height(int x, int y, int z, double dx, double dz) {
    Ray ray = new Ray();
    ray.setDefault();
    ray.o.set(dx, 1, dz);
    ray.d.set(0, -1, 0);
    return ((ModBlock) octree.getBlock(x, y, z, palette)).getModel().intersect(ray, null) ? 1 - ray.distance : 0;
  }

  /** @return The heights of the corners of the surface in 1/63 from the north west clockwise, and the number of quads */
  private String fluid(int x, int y, int z) {
    double[][] corners = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
    StringBuilder result = new StringBuilder();
    for (double[] corner : corners) {
      // The surface is flat next to a corner, so its height there follows from two points close to it.
      double cx = 0.5 - corner[0];
      double cz = 0.5 - corner[1];
      double near = height(x, y, z, corner[0] + cx * 0.1, corner[1] + cz * 0.1);
      double far = height(x, y, z, corner[0] + cx * 0.2, corner[1] + cz * 0.2);
      result.append(Math.round((2 * near - far) * 63)).append(' ');
    }
    return result + "| " + ((QuadModel) ((ModBlock) octree.getBlock(x, y, z, palette)).getModel()).getQuads().length;
  }

  @Test
  public void fluidsHaveTheShapeOfWater() throws IOException {
    pack.texture("oil_still", 1, 0x80102030);
    pack.block("oil", "{\"textures\":{\"particle\":\"t:block/oil_still\"}}");
    pack.block("stone", "{\"textures\":{\"all\":\"t:block/x\"}," + TestPack.CUBE + "}");
    // A pool of 3x3 sources between solid blocks
    for (int x = 1; x < 6; x++) {
      for (int z = 1; z < 6; z++) {
        boolean isEdge = x == 1 || x == 5 || z == 1 || z == 5;
        put(x, 2, z, isEdge ? "t:stone" : "t:oil", "level", "0");
      }
    }
    // A waterfall, that flows away at the bottom
    put(8, 6, 4, "t:oil", "level", "0");
    put(8, 5, 4, "t:oil", "level", "8");
    put(9, 5, 4, "t:oil", "level", "1");
    put(12, 5, 5, "t:oil", "level", "0");
    finish();
    assertEquals("flat, with surface (2 quads), bottom and no sides", "56 56 56 56 | 3", fluid(3, 2, 3));
    assertEquals("also at the edge of the pool, where the sides are behind stone", "56 56 56 56 | 5", fluid(2, 2, 2));
    // With air on two sides: (10 * 8/9 + 0 + 0) / 12
    assertEquals("47 47 47 47 | 7", fluid(12, 5, 5));
    assertEquals("the same if it was not changed", "47 47 47 47 | 7", fluid(12, 5, 5));
    assertEquals("full below the same fluid, without surface", "0 0 0 0 | 4", fluid(8, 5, 4));
    assertEquals("without bottom", "47 47 47 47 | 6", fluid(8, 6, 4));
    // On one side as high as the full block. On the other there is air: (7/9 + 0 + 0) / 3
    assertEquals("63 16 16 63 | 6", fluid(9, 5, 4));
  }

  @Test
  public void aSurfaceThatIsNotFlatHasTwoTriangles() throws IOException {
    pack.texture("oil_still", 1, 0x80102030);
    pack.block("oil", "{\"textures\":{\"particle\":\"t:block/oil_still\"}}");
    put(5, 5, 5, "t:oil", "level", "1");
    put(4, 5, 5, "t:oil", "level", "0");
    put(5, 5, 4, "t:oil", "level", "0");
    put(4, 5, 4, "t:oil", "level", "0");
    finish();
    // The corner with three sources: (3 * 10 * 8/9 + 7/9) / 31. With one of them: (10 * 8/9 + 7/9) / 13. No source: 7/9 / 3
    assertEquals("two triangles from two sides, the bottom and two sides", "56 47 16 47 | 7", fluid(5, 5, 5));
    // There are no gaps between the triangles.
    for (int i = 0; i < 1000; i++) {
      assertTrue(height(5, 5, 5, 0.001 + i / 1002.0, 0.001 + i / 1002.0) > 0.2);
      assertTrue(height(5, 5, 5, 0.001 + i / 1002.0, 0.999 - i / 1002.0) > 0.2);
    }
  }

  @Test
  public void rulesOfFusionAreRead() throws IOException {
    WorldBlock self = new WorldBlock("t:a", java.util.Map.of("lit", "true"));
    WorldBlock same = new WorldBlock("t:a", java.util.Map.of("lit", "false"));
    WorldBlock other = new WorldBlock("t:b", java.util.Map.of());
    String[] rules = {"{\"type\":\"is_same_block\"}", "{\"type\":\"is_same_state\"}", "{\"type\":\"match_block\",\"block\":\"t:b\"}",
      "{\"type\":\"not\",\"predicate\":{\"type\":\"is_same_block\"}}",
      "{\"type\":\"or\",\"predicates\":[{\"type\":\"is_same_state\"},{\"type\":\"match_block\",\"block\":\"t:b\"}]}",
      "[{\"type\":\"is_same_block\"},{\"type\":\"match_block\",\"block\":\"t:b\"}]"};
    String[] expected = {"110", "100", "001", "001", "101", "111"};
    for (int i = 0; i < rules.length; i++) {
      ConnectionRule rule;
      try (JsonParser parser = new JsonParser(new ByteArrayInputStream(rules[i].getBytes(StandardCharsets.UTF_8)))) {
        rule = ConnectionRule.fromFusion(parser.parse());
      } catch (JsonParser.SyntaxError e) {
        throw new IOException(e);
      }
      StringBuilder result = new StringBuilder();
      for (WorldBlock there : new WorldBlock[] {self, same, other}) {
        Surroundings around = new Surroundings() {
          @Override
          public WorldBlock at(int dx, int dy, int dz) {
            return dx == 0 && dy == 0 && dz == 0 ? self : dx == 1 ? there : WorldBlock.AIR;
          }

          @Override
          public boolean hides(int dx, int dy, int dz) {
            return false;
          }

          @Override
          public int[] position() {
            return new int[3];
          }
        };
        result.append(rule.connects(new ConnectionRule.Link(around, 1, 0, 0, new int[] {0, 0, 1}, 1)) ? 1 : 0);
      }
      assertEquals(rules[i], expected[i], result.toString());
    }
  }

  /** Which tile of a sheet is for which connections, from the program code of Fusion 1.3.18 for all 256 cases. */
  @Test
  public void allTilesAreTheOnesThatFusionUses() throws IOException {
    try (BufferedReader in = new BufferedReader(new InputStreamReader(
        ConnectedTexturesTest.class.getResourceAsStream("/golden/connected-tiles.txt"), StandardCharsets.UTF_8))) {
      int layouts = 0;
      for (String line; (line = in.readLine()) != null; layouts++) {
        String layout = line.substring(0, line.indexOf(':')).toLowerCase();
        String[] expected = line.substring(line.indexOf(':') + 1).trim().split(",");
        assertEquals(256, expected.length);
        int columns = layout.equals("full") ? 8 : layout.equals("vertical") ? 1 : 4;
        int rows = layout.equals("full") ? 8 : layout.equals("horizontal") ? 1 : 4;
        int[] colors = new int[columns * rows];
        for (int i = 0; i < colors.length; i++) {
          colors[i] = 0xFF000000 | i % columns << 16 | i / columns << 8;
        }
        BitmapImage image = new BitmapImage(columns * 2, rows * 2);
        for (int y = 0; y < image.height; y++) {
          for (int x = 0; x < image.width; x++) {
            image.setPixel(x, y, colors[y / 2 * columns + x / 2]);
          }
        }
        TileSet tiles = TileSet.sheet(layout, image);
        for (int connections = 0; connections < 256; connections++) {
          int argb = tiles.tile(tiles.number(connections)).getBitmap().getPixel(0, 0);
          assertEquals(layout + " " + connections, expected[connections], (argb >> 16 & 255) + "" + (argb >> 8 & 255));
        }
      }
      assertEquals(4, layouts);
    }
  }
}
