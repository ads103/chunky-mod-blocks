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

import org.junit.Rule;
import org.junit.Test;
import se.llbit.chunky.resources.Texture;
import se.llbit.json.JsonArray;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonParser;
import se.llbit.json.JsonValue;
import se.llbit.math.Quad;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class EntityModelsTest {
  @Rule
  public TestPack pack = new TestPack();

  private static double[][] corners(Quad q) {
    double[][] corners = new double[4][];
    for (int i = 0; i < 4; i++) {
      double s = i & 1;
      double t = i >> 1;
      corners[i] = new double[] {q.o.x + s * q.xv.x + t * q.yv.x, q.o.y + s * q.xv.y + t * q.yv.y,
        q.o.z + s * q.xv.z + t * q.yv.z, q.uv.x + s * q.uv.y, 1 - (q.uv.z + t * q.uv.w)};
    }
    return corners;
  }

  private static double[][] corners(JsonArray json) {
    double[][] corners = new double[4][5];
    for (int i = 0; i < 4; i++) {
      for (int k = 0; k < 5; k++) {
        corners[i][k] = json.get(i).array().get(k).doubleValue(0);
      }
    }
    return corners;
  }

  private static boolean same(double[][] a, double[][] b) {
    for (double[] corner : a) {
      boolean found = false;
      for (double[] other : b) {
        double difference = 0;
        for (int k = 0; k < 5; k++) {
          difference = Math.max(difference, Math.abs(corner[k] - other[k]));
        }
        found |= difference < 1e-4;
      }
      if (!found) {
        return false;
      }
    }
    return true;
  }

  /** @return Where the front of a face is: the game has the corners counterclockwise. Null if it has no area. */
  private static double[] normal(double[][] corners) {
    double[] n = new double[3];
    for (int i = 0; i < 3; i++) {
      int a = (i + 1) % 3;
      int b = (i + 2) % 3;
      n[i] = (corners[1][a] - corners[0][a]) * (corners[3][b] - corners[0][b])
        - (corners[1][b] - corners[0][b]) * (corners[3][a] - corners[0][a]);
    }
    double length = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
    return length < 1e-6 ? null : new double[] {n[0] / length, n[1] / length, n[2] / length};
  }

  private static ModBaker.Baked bake(String shape, Map<String, String> state) {
    double turn = state.containsKey("rotation") ? Integer.parseInt(state.get("rotation")) * 22.5
      : List.of("south", "west", "north", "east").indexOf(state.get("facing")) * 90;
    switch (shape) {
      case "sign":
      case "wall_sign":
        return EntityModels.sign(Texture.stone, turn, shape.equals("sign"));
      case "hanging_sign":
      case "wall_hanging_sign":
        return EntityModels.hangingSign(Texture.stone, turn, shape.equals("hanging_sign"), "true".equals(state.get("attached")));
      case "chest":
        return EntityModels.chest(Texture.stone, turn, state.get("type"));
      case "bed":
        return EntityModels.bed(Texture.stone, turn, state.get("part").equals("head"));
      default:
        return EntityModels.shulkerBox(Texture.stone, state.get("facing"));
    }
  }

  /** The shapes that the game makes for all states of the blocks, see tools/game-oracle (EntityShapes). */
  @Test
  public void theShapesAreThoseOfTheGame() throws IOException, URISyntaxException, JsonParser.SyntaxError {
    File dump = new File(EntityModelsTest.class.getResource("/golden/entity-shapes.jsonl.gz").toURI());
    Map<String, Integer> states = new TreeMap<>();
    try (BufferedReader in = GameGolden.open(dump)) {
      for (String line; (line = in.readLine()) != null; ) {
        JsonObject json;
        try (JsonParser parser = new JsonParser(new ByteArrayInputStream(line.getBytes(StandardCharsets.UTF_8)))) {
          json = parser.parse().object();
        }
        String shape = json.get("shape").stringValue("");
        Map<String, String> state = new TreeMap<>();
        for (String property : json.get("state").stringValue("").split(",")) {
          state.put(property.substring(0, property.indexOf('=')), property.substring(property.indexOf('=') + 1));
        }
        String name = shape + state;
        List<Quad> ours = new ArrayList<>(bake(shape, state).quads);
        for (JsonValue quad : json.get("q").array()) {
          double[][] game = corners(quad.object().get("v").array());
          double[] normal = normal(game);
          if (normal == null) {
            continue; // the edges of a chain without depth
          }
          Quad match = null;
          for (Quad candidate : ours) {
            if (same(game, corners(candidate)) && Math.abs(candidate.n.x - normal[0]) + Math.abs(candidate.n.y - normal[1])
              + Math.abs(candidate.n.z - normal[2]) < 1e-3) {
              match = candidate;
            }
          }
          assertTrue(name + ": no quad at " + java.util.Arrays.deepToString(game), match != null);
          ours.remove(match);
        }
        assertEquals(name + ": quads that the game does not have", 0, ours.size());
        states.merge(shape, 1, Integer::sum);
      }
    }
    assertEquals("{bed=8, chest=12, hanging_sign=32, shulker_box=6, sign=16, wall_hanging_sign=4, wall_sign=4}", states.toString());
  }

  private static String texture(String block, String... state) {
    Map<String, String> properties = new TreeMap<>();
    for (int i = 0; i < state.length; i += 2) {
      properties.put(state[i], state[i + 1]);
    }
    ModBaker.Baked baked = EntityModels.bake(ResourceLocation.parse(block), properties);
    if (baked == null) {
      return null;
    }
    for (String path : IMAGES) {
      if (ModTextures.get(new ResourceLocation("t", path)) == baked.textures.get(0)) {
        return path;
      }
    }
    return "?";
  }

  private static final String[] IMAGES = {"entity/signs/birch", "entity/signs/dark_birch", "entity/signs/hanging/birch",
    "entity/signs/hanging/canvas_red", "entity/chest_boat/birch", "entity/chest/birch/single", "entity/chest/birch/left",
    "entity/chest/birch/right", "entity/chest/birch/trapped", "more_chests/oak/normal", "more_chests/oak/trap",
    "entity/chest/large_only/left", "entity/tiles/bed/birch_bed", "entity/shulker/shulker_red", "entity/chest/t", "gui/chest/iron"};

  @Test
  public void texturesAreFoundByTheirNames() throws IOException {
    for (String path : IMAGES) {
      pack.image(path, path.contains("boat") ? 128 : 64, path.contains("signs") ? 32 : path.contains("boat") ? 128 : 64);
    }
    assertEquals("entity/signs/birch", texture("t:birch_sign", "rotation", "3"));
    assertEquals("entity/signs/birch", texture("t:birch_wall_sign", "facing", "north"));
    assertEquals("entity/signs/birch", texture("t:birch_sign_wall", "facing", "north"));
    assertEquals("entity/signs/dark_birch", texture("t:dark_birch_sign", "rotation", "3"));
    assertEquals("entity/signs/hanging/birch", texture("t:birch_hanging_sign", "rotation", "3"));
    assertEquals("entity/signs/hanging/canvas_red", texture("t:red_wall_hanging_canvas_sign", "facing", "west"));
    assertEquals("entity/chest/birch/single", texture("t:birch_chest", "facing", "west"));
    assertEquals("entity/chest/birch/left", texture("t:birch_chest", "facing", "west", "type", "left"));
    assertEquals("entity/chest/birch/right", texture("t:birch_chest", "facing", "west", "type", "right"));
    assertEquals("entity/chest/birch/trapped", texture("t:birch_trapped_chest", "facing", "west", "type", "single"));
    assertEquals("more_chests/oak/normal", texture("t:oak_chest", "facing", "west"));
    assertEquals("more_chests/oak/trap", texture("t:trapped_oak_chest", "facing", "west"));
    assertEquals("the name of the mod does not have to be there", "entity/chest/t", texture("t:t_chest", "facing", "west"));
    assertEquals("entity/tiles/bed/birch_bed", texture("t:birch_bed", "facing", "west", "part", "head"));
    assertEquals("entity/shulker/shulker_red", texture("t:red_shulker_box", "facing", "up"));

    assertEquals("only half of a chest", null, texture("t:large_only_chest", "facing", "west"));
    assertEquals("not for a block", null, texture("t:iron_chest", "facing", "west"));
    assertEquals("unknown wood", null, texture("t:maple_sign", "rotation", "0"));
    assertEquals("a block that has no direction", null, texture("t:birch_chest"));
    assertEquals("a bed of flowers", null, texture("t:birch_bed", "facing", "west"));
    assertEquals("something else", null, texture("t:birch_planks", "facing", "west"));
  }
}
