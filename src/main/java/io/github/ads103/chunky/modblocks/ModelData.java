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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A block model from a model JSON file with its parents applied: the textures of the model and the
 * cuboids (elements) it consists of.
 */
public final class ModelData {

  /** The six sides of a cuboid. The order is the order of the faces in the game. */
  public enum Direction {
    DOWN("down"), UP("up"), NORTH("north"), SOUTH("south"), WEST("west"), EAST("east");

    public final String key;

    Direction(String key) {
      this.key = key;
    }

    public static Direction byKey(String key) {
      for (Direction direction : values()) {
        if (direction.key.equals(key)) {
          return direction;
        }
      }
      return null;
    }
  }

  /** Rotation of a single element. */
  public static final class Rotation {
    public final double[] origin;
    public final char axis;
    public final double angle;
    public final boolean rescale;

    public Rotation(double[] origin, char axis, double angle, boolean rescale) {
      this.origin = origin;
      this.axis = axis;
      this.angle = angle;
      this.rescale = rescale;
    }
  }

  /** One side of an element. */
  public static final class Face {
    /** Texture name, either a texture or a variable like {@code #side}. */
    public String texture = "";
    /** Texture area in pixels of a 16x16 texture: u0, v0, u1, v1 or null for the default. */
    public double[] uv = null;
    /** Rotation of the texture on the face in degrees (0, 90, 180 or 270). */
    public int rotation = 0;
    /** Index of the tint to apply (the game asks the block for the color), -1 for none. */
    public int tintIndex = -1;
    /** Light the face emits (0 to 15), from the NeoForge face data. */
    public int blockLight = 0;
    /** Color multiplier (ARGB), from the NeoForge face data. */
    public int color = 0xFFFFFFFF;
  }

  /** A cuboid. Coordinates are in pixels, a block is 16 pixels wide. */
  public static final class Element {
    public final double[] from = new double[3];
    public final double[] to = new double[3];
    public Rotation rotation = null;
    public final Face[] faces = new Face[Direction.values().length];

    public boolean isFullCube() {
      return from[0] == 0 && from[1] == 0 && from[2] == 0
        && to[0] == 16 && to[1] == 16 && to[2] == 16 && rotation == null;
    }
  }

  public final ResourceLocation location;
  /** Texture variables. Values can refer to other variables. */
  public final Map<String, String> textures = new LinkedHashMap<>();
  public final List<Element> elements = new ArrayList<>();
  /** Models that are drawn together with this one (composite models). */
  public final List<ModelData> children = new ArrayList<>();
  public String renderType = null;
  /** True if the model has no geometry on purpose. */
  public boolean empty = false;
  /**
   * True if the geometry of the model comes from a loader that combines other models (composite,
   * separate transforms, empty). The game then ignores the elements of the model and of its parents.
   */
  public boolean customGeometry = false;
  /** The name of a model loader that Chunky can't use, if the model uses one. */
  public String unsupportedLoader = null;
  /** True if the model is drawn by code in the game (chests, signs, ...). */
  public boolean builtinEntity = false;

  public ModelData(ResourceLocation location) {
    this.location = location;
  }

  /**
   * Resolve a texture reference with the texture variables of this model.
   *
   * @return The texture name or null if it can not be resolved
   */
  public String resolveTexture(String reference) {
    String name = reference;
    if (name != null && !name.startsWith("#") && textures.containsKey(name)) {
      // The game also takes the name of a texture variable without the #: the model of the
      // heavy core of the game itself says "texture": "all".
      name = textures.get(name);
    }
    for (int depth = 0; depth < 16 && name != null && name.startsWith("#"); depth++) {
      name = textures.get(name.substring(1));
    }
    if (name == null || name.startsWith("#")) {
      return null;
    }
    return name;
  }

  /** @return True if this model or one of its children has geometry. */
  public boolean hasGeometry() {
    if (!elements.isEmpty()) {
      return true;
    }
    for (ModelData child : children) {
      if (child.hasGeometry()) {
        return true;
      }
    }
    return false;
  }
}
