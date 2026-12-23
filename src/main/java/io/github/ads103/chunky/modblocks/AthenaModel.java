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

import se.llbit.chunky.model.Tint;
import se.llbit.chunky.resources.BitmapImage;
import se.llbit.chunky.resources.Texture;
import se.llbit.json.JsonMember;
import se.llbit.json.JsonObject;
import se.llbit.math.Quad;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Blocks whose block state file tells the Athena library how their textures go on in the blocks next to
 * them (the blocks of Chipped, for example). The models in that file are only there for the case that
 * Athena is not installed.
 */
final class AthenaModel {
  private static final Set<String> TYPES = new HashSet<>(Arrays.asList(
    "ctm", "giant", "pillar", "limited_pillar", "carpet_ctm", "pane_ctm", "pane_pillar"));

  private final String type;
  private final Map<String, String> textures = new LinkedHashMap<>();
  private final int width;
  private final int height;
  private final ConnectionRule rule;
  private final Map<String, ModBaker.Baked> baked = new ConcurrentHashMap<>();
  private volatile TileSet tiles = null;

  private AthenaModel(String type, JsonObject json) {
    this.type = type;
    for (JsonMember texture : json.get("ctm_textures").object()) {
      textures.put(texture.name, texture.value.asString(""));
    }
    width = Math.max(1, json.get("width").asInt(1));
    height = Math.max(1, json.get("height").asInt(1));
    String connectTo = json.get("connect_to").object().get("type").asString("sameState");
    // Conditions with tags would need the data packs of the world.
    rule = connectTo.equals("sameState") ? ConnectionRule.SAME_STATE : ConnectionRule.SAME_BLOCK;
  }

  /** @return null if the block state file has nothing for Athena, or something that is not known */
  static AthenaModel parse(JsonObject blockState) {
    String loader = blockState.get("athena:loader").asString("");
    if (!loader.startsWith("athena:") || !TYPES.contains(loader.substring(7))
      || !blockState.get("ctm_textures").isObject()) {
      return null;
    }
    return new AthenaModel(loader.substring(7), blockState);
  }

  ModBaker.Baked bake(Map<String, String> properties) {
    String key;
    if (type.startsWith("pane")) {
      key = properties.get("north") + properties.get("east") + properties.get("south") + properties.get("west");
    } else {
      key = type.equals("pillar") ? properties.getOrDefault("axis", "") : "";
    }
    return baked.computeIfAbsent(key, k -> {
      ModBaker.Baked result = new ModBaker.Baked();
      switch (type) {
        case "ctm":
          for (ModelData.Direction side : ModelData.Direction.values()) {
            add(result, side, 0, 0, 0, 16, 16, 16, 0, this::connected);
          }
          break;
        case "giant":
          for (ModelData.Direction side : ModelData.Direction.values()) {
            add(result, side, 0, 0, 0, 16, 16, 16, 0, this::giant);
          }
          break;
        case "pillar":
          bakePillar(result, k);
          break;
        case "limited_pillar":
          for (ModelData.Direction side : ModelData.Direction.values()) {
            boolean end = side == ModelData.Direction.UP || side == ModelData.Direction.DOWN;
            add(result, side, 0, 0, 0, 16, 16, 16, 0, quad -> hiddenInside(
              end ? texture("particle") : pillar(quad, ConnectionRule.SAME_BLOCK), quad));
          }
          break;
        case "carpet_ctm":
          for (ModelData.Direction side : ModelData.Direction.values()) {
            boolean flat = side == ModelData.Direction.UP || side == ModelData.Direction.DOWN;
            // The underside is at the same height as the top, that is how Athena does it.
            add(result, side, 0, side == ModelData.Direction.DOWN ? 1 : 0, 0, 16, 1, 16, 0, quad -> flat
              ? ContextTexture.connected(tiles(), rule, quad) : texture("particle"));
          }
          break;
        default:
          bakePane(result, properties);
          break;
      }
      if (!type.startsWith("pane") && !type.equals("carpet_ctm")) {
        result.fullOpaqueCube = result.textures.stream().allMatch(ModTextures::isOpaque);
      }
      return result;
    });
  }

  private void bakePillar(ModBaker.Baked result, String axis) {
    for (ModelData.Direction side : ModelData.Direction.values()) {
      boolean end;
      // How the texture is turned so that its top points up, to the west or to the north.
      int turn;
      switch (axis) {
        case "x":
          end = side == ModelData.Direction.WEST || side == ModelData.Direction.EAST;
          turn = side == ModelData.Direction.NORTH ? 90 : 270;
          break;
        case "y":
          end = side == ModelData.Direction.UP || side == ModelData.Direction.DOWN;
          turn = 0;
          break;
        case "z":
          end = side == ModelData.Direction.NORTH || side == ModelData.Direction.SOUTH;
          turn = side == ModelData.Direction.UP ? 0 : side == ModelData.Direction.DOWN ? 180
            : side == ModelData.Direction.EAST ? 90 : 270;
          break;
        default:
          add(result, side, 0, 0, 0, 16, 16, 16, 0, quad -> texture("self"));
          continue;
      }
      add(result, side, 0, 0, 0, 16, 16, 16, end ? 0 : turn, quad -> end
        ? texture("particle") : pillar(quad, ConnectionRule.SAME_STATE));
    }
  }

  /** The shape of a glass pane: up to four arms from the middle to the sides. */
  private void bakePane(ModBaker.Baked result, Map<String, String> properties) {
    ConnectionRule rule = new ConnectionRule.SamePane();
    Function<Quad, Texture> front = type.equals("pane_ctm")
      ? quad -> ContextTexture.connected(tiles(), rule, quad) : quad -> pillar(quad, rule);
    Function<Quad, Texture> edge = quad -> ContextTexture.culled(
      texture(textures.containsKey("edge") ? "edge" : "particle"), ConnectionRule.SAME_STATE, quad);
    Function<Quad, Texture> post = quad -> ContextTexture.culled(
      texture(textures.containsKey("side_edge") ? "side_edge" : "particle"), quad);
    boolean north = "true".equals(properties.get("north"));
    boolean south = "true".equals(properties.get("south"));
    boolean west = "true".equals(properties.get("west"));
    boolean east = "true".equals(properties.get("east"));
    for (ModelData.Direction side : ModelData.Direction.values()) {
      if (side == ModelData.Direction.UP || side == ModelData.Direction.DOWN) {
        add(result, side, 7, 0, 7, 9, 16, 9, 0, edge);
        if (north) {
          add(result, side, 7, 0, 0, 9, 16, 7, 0, edge);
        }
        if (south) {
          add(result, side, 7, 0, 9, 9, 16, 16, 0, edge);
        }
        if (west) {
          add(result, side, 0, 0, 7, 7, 16, 9, 0, edge);
        }
        if (east) {
          add(result, side, 9, 0, 7, 16, 16, 9, 0, edge);
        }
        continue;
      }
      boolean alongX = side == ModelData.Direction.NORTH || side == ModelData.Direction.SOUTH;
      boolean first = alongX ? west : north;
      boolean second = alongX ? east : south;
      boolean towards = side == ModelData.Direction.NORTH ? north : side == ModelData.Direction.SOUTH ? south
        : side == ModelData.Direction.WEST ? west : east;
      Function<Quad, Texture> texture = first && second ? front
        : first || second ? quad -> texture("particle") : post;
      if (first && second && !towards) {
        addPaneFront(result, side, alongX, 0, 16, texture);
        continue;
      }
      if (first) {
        addPaneFront(result, side, alongX, 0, towards ? 7 : 9, texture);
      }
      if (second) {
        addPaneFront(result, side, alongX, towards ? 9 : 7, 16, texture);
      }
      if (!first && !second && !towards) {
        addPaneFront(result, side, alongX, 7, 9, texture);
      }
    }
  }

  private static void addPaneFront(ModBaker.Baked result, ModelData.Direction side, boolean alongX, double from,
      double to, Function<Quad, Texture> texture) {
    if (alongX) {
      add(result, side, from, 0, 7, to, 16, 9, 0, texture);
    } else {
      add(result, side, 7, 0, from, 9, 16, to, 0, texture);
    }
  }

  /** Add one side of a box. */
  private static void add(ModBaker.Baked result, ModelData.Direction side, double x0, double y0, double z0,
      double x1, double y1, double z1, int turn, Function<Quad, Texture> texture) {
    ModelData.Element box = new ModelData.Element();
    System.arraycopy(new double[] {x0, y0, z0}, 0, box.from, 0, 3);
    System.arraycopy(new double[] {x1, y1, z1}, 0, box.to, 0, 3);
    Quad quad = ModBaker.shared(ModBaker.bakeFace(box, side, null, turn, Matrix.IDENTITY, 0, 0, false));
    result.add(quad, texture.apply(quad), Tint.NONE);
  }

  private Texture connected(Quad quad) {
    return hiddenInside(ContextTexture.connected(tiles(), rule, quad), quad);
  }

  private Texture giant(Quad quad) {
    Texture[] parts = new Texture[width * height];
    for (int i = 0; i < parts.length; i++) {
      parts[i] = texture(Integer.toString(i + 1));
    }
    return ContextTexture.repeated(texture("particle"), parts, width, height, quad);
  }

  private Texture pillar(Quad quad, ConnectionRule rule) {
    return ContextTexture.pillar(texture("self"), texture("top"), texture("center"), texture("bottom"), rule, quad);
  }

  /** What one can look through is not drawn between two blocks of the same kind. */
  private static Texture hiddenInside(Texture texture, Quad quad) {
    return ModTextures.isOpaque(texture) ? texture : ContextTexture.culled(texture, quad);
  }

  private TileSet tiles() {
    TileSet current = tiles;
    if (current == null) {
      current = TileSet.pieces(image("particle"), image("empty"), image("vertical"), image("horizontal"), image("center"));
      tiles = current;
    }
    return current;
  }

  private BitmapImage image(String name) {
    return texture(name).getBitmap();
  }

  private Texture texture(String name) {
    String texture = textures.get(name);
    if (texture == null || texture.isEmpty()) {
      texture = textures.getOrDefault("particle", "");
    }
    return texture.isEmpty() ? ModTextures.MISSING : ModTextures.get(ResourceLocation.parse(texture));
  }
}
