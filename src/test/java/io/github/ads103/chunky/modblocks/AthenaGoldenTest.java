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
import se.llbit.chunky.resources.Texture;
import se.llbit.json.JsonArray;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonParser;
import se.llbit.json.JsonValue;
import se.llbit.math.Quad;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Puts blocks into random surroundings and compares each texel of each side with what the real Athena
 * library shows there (version 4.0.6 for Minecraft 1.21.1, see {@code tools/athena-oracle}).
 */
public class AthenaGoldenTest {
  private static final String[] TEXTURES = {"particle", "center", "vertical", "horizontal", "empty", "self", "top",
    "bottom", "edge", "side_edge", "n1", "n2", "n3", "n4", "n5", "n6", "n7", "n8", "n9", "n10", "n11", "n12", "n13",
    "n14", "n15", "n16"};

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  /** Each texel of each texture has a color of its own. The first one is transparent, so this is like glass. */
  private static int color(int texture, int x, int y) {
    return x == 0 && y == 0 ? 0 : 0xFF000000 | (texture + 1) << 16 | x << 8 | y;
  }

  @Before
  public void configure() throws IOException {
    File textures = new File(folder.getRoot(), "assets/t/textures");
    textures.mkdirs();
    for (int i = 0; i < TEXTURES.length; i++) {
      BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
      for (int y = 0; y < 16; y++) {
        for (int x = 0; x < 16; x++) {
          image.setRGB(x, y, color(i, x, y));
        }
      }
      ImageIO.write(image, "png", new File(textures, TEXTURES[i] + ".png"));
    }
    ModAssets.configure(Collections.singletonList(folder.getRoot()), Collections.emptyList());
  }

  @After
  public void clean() {
    ModAssets.configure(Collections.emptyList(), Collections.emptyList());
  }

  @Test
  public void everyTexelIsWhereAthenaPutsIt() throws IOException, URISyntaxException {
    File dump = new File(getClass().getResource("/golden/athena-quads.jsonl.gz").toURI());
    int models = 0;
    int cases = 0;
    long points = 0;
    try (BufferedReader reader = GameGolden.open(dump)) {
      AthenaModel model = null;
      String name = "";
      for (String line = reader.readLine(); line != null; line = reader.readLine()) {
        JsonObject json = parse(line);
        if (json.get("model").isObject()) {
          name = json.get("model").toCompactString();
          model = AthenaModel.parse(json.get("model").object());
          assertNotNull(name, model);
          models++;
        } else {
          points += compare(name + " " + line.substring(0, line.indexOf("\"q\"")), model, json);
          cases++;
        }
      }
    }
    assertEquals(12, models);
    assertEquals(12 * 30, cases);
    assertTrue("points where both show something: " + points, points > 250_000);
  }

  private static JsonObject parse(String line) throws IOException {
    try (JsonParser parser = new JsonParser(new ByteArrayInputStream(line.getBytes(StandardCharsets.UTF_8)))) {
      return parser.parse().object();
    } catch (JsonParser.SyntaxError e) {
      throw new IOException(e);
    }
  }

  private static WorldBlock block(String state) {
    int bracket = state.indexOf('[');
    if (state.equals("minecraft:air")) {
      return WorldBlock.AIR;
    }
    Map<String, String> properties = new HashMap<>();
    if (bracket >= 0) {
      for (String property : state.substring(bracket + 1, state.length() - 1).split(",")) {
        properties.put(property.substring(0, property.indexOf('=')), property.substring(property.indexOf('=') + 1));
      }
    }
    return new WorldBlock(bracket < 0 ? state : state.substring(0, bracket), properties);
  }

  private static long compare(String name, AthenaModel model, JsonObject json) {
    WorldBlock[] blocks = json.get("blocks").array().elements.stream().map(b -> block(b.asString(""))).toArray(WorldBlock[]::new);
    int[] at = json.get("at").array().elements.stream().mapToInt(v -> v.asInt(0)).toArray();
    Surroundings around = new Surroundings() {
      @Override
      public WorldBlock at(int x, int y, int z) {
        return blocks[(y + 1) * 9 + (z + 1) * 3 + x + 1];
      }

      @Override
      public boolean hides(int x, int y, int z) {
        return false;
      }

      @Override
      public int[] position() {
        return at;
      }
    };
    ModelCells cells = ModelCells.split(model.bake(around.at(0, 0, 0).properties()));
    int[] looks = cells.contextTextures().stream().mapToInt(texture -> texture.look(around)).toArray();
    cells = cells.withLooks(looks);
    assertEquals(0, cells.outside().size());

    long points = 0;
    JsonArray expected = json.get("q").array();
    for (int side = 0; side < 6; side++) {
      for (int a = 0; a < 16; a++) {
        for (int b = 0; b < 16; b++) {
          double[] point = new double[3];
          int axis = side / 2;
          // not in the middle of a texel, so that a texture that is mirrored can't look the same
          point[(axis + 1) % 3] = (a + 0.3) / 16;
          point[(axis + 2) % 3] = (b + 0.6) / 16;
          TreeSet<String> want = new TreeSet<>();
          for (JsonValue quad : expected) {
            addExpected(quad.object(), side, point, want);
          }
          TreeSet<String> have = new TreeSet<>();
          for (int i = 0; i < cells.own().quads.size(); i++) {
            addActual(cells.own().quads.get(i), cells.own().textures.get(i), side, point, have);
          }
          if (want.size() > have.size() && isInsideJunction(blocks[13], side, point)) {
            continue;
          }
          assertEquals(name + " side " + side + " at " + a + "," + b, want, have);
          points += want.isEmpty() ? 0 : 1;
        }
      }
    }
    return points;
  }

  /**
   * If a wall of panes is connected in all directions, Athena also draws the strip of it that is inside of
   * the arm towards the viewer. In all other cases it leaves it out, and so does the plugin always.
   */
  private static boolean isInsideJunction(WorldBlock pane, int side, double[] point) {
    double across = side / 2 == 0 ? point[2] : point[0];
    return side / 2 != 1 && "true".equals(pane.properties().get(new String[] {"west", "east", "", "", "north", "south"}[side]))
      && across > 7 / 16.0 && across < 9 / 16.0;
  }

  private static int side(String direction) {
    return java.util.Arrays.asList("west", "east", "down", "up", "north", "south").indexOf(direction);
  }

  /** Where the point is on a quad with this corner and these edges, null if it is next to it. */
  private static double[] locate(double[] origin, double[] first, double[] second, int axis, double[] point) {
    int p = (axis + 1) % 3;
    int q = (axis + 2) % 3;
    double dp = point[p] - origin[p];
    double dq = point[q] - origin[q];
    double determinant = first[p] * second[q] - first[q] * second[p];
    double s = (dp * second[q] - dq * second[p]) / determinant;
    double t = (first[p] * dq - first[q] * dp) / determinant;
    return s < 0 || s > 1 || t < 0 || t > 1 ? null : new double[] {s, t};
  }

  private static void addExpected(JsonObject quad, int side, double[] point, TreeSet<String> result) {
    if (side(quad.get("d").asString("")) != side) {
      return;
    }
    double[][] v = quad.get("v").array().elements.stream()
      .map(c -> c.array().elements.stream().mapToDouble(n -> n.asDouble(0)).toArray()).toArray(double[][]::new);
    double[] first = {v[1][0] - v[0][0], v[1][1] - v[0][1], v[1][2] - v[0][2]};
    double[] second = {v[3][0] - v[0][0], v[3][1] - v[0][1], v[3][2] - v[0][2]};
    double[] at = locate(v[0], first, second, side / 2, point);
    if (at != null) {
      double tu = v[0][3] + at[0] * (v[1][3] - v[0][3]) + at[1] * (v[3][3] - v[0][3]);
      double tv = v[0][4] + at[0] * (v[1][4] - v[0][4]) + at[1] * (v[3][4] - v[0][4]);
      int texture = java.util.Arrays.asList(TEXTURES).indexOf(quad.get("t").asString("").substring(2));
      add(result, v[0][side / 2], color(texture, (int) (tu * 16), (int) (tv * 16)));
    }
  }

  private static void addActual(Quad quad, Texture texture, int side, double[] point, TreeSet<String> result) {
    double[] normal = {quad.n.x, quad.n.y, quad.n.z};
    if (normal[side / 2] * (side % 2 == 0 ? -1 : 1) < 0.5) {
      return;
    }
    double[] origin = {quad.o.x, quad.o.y, quad.o.z};
    double[] at = locate(origin, new double[] {quad.xv.x, quad.xv.y, quad.xv.z},
      new double[] {quad.yv.x, quad.yv.y, quad.yv.z}, side / 2, point);
    if (at != null) {
      double u = quad.uv.x + at[0] * quad.uv.y;
      double v = quad.uv.z + at[1] * quad.uv.w;
      add(result, origin[side / 2], texture.getBitmap().getPixel((int) (u * texture.getWidth()), (int) ((1 - v) * texture.getHeight())));
    }
  }

  private static void add(TreeSet<String> result, double depth, int color) {
    if (color >>> 24 != 0) {
      result.add(String.format("%.3f %08x", depth, color));
    }
  }
}
