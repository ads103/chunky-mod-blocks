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
import se.llbit.chunky.resources.Texture;
import se.llbit.math.Quad;
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The shapes of blocks that the game draws with code instead of model files: signs, chests, beds and shulker
 * boxes. Mods with such blocks use the code of the game too, and have their own textures for it. These are in the
 * same folders as those of the game, or at least have names that say what they are for.
 *
 * <p>The boxes and how they are placed are compared with those of the game in {@code EntityModelsTest}.
 */
final class EntityModels {
  /** Words that say which kind of sign a block is. Of these, only "hanging" is in the names of the textures. */
  private static final Set<String> SIGN_WORDS = Set.of("sign", "signs", "wall", "hanging", "standing", "ceiling");
  /** Which quads are the two sides of the board of a sign. The board is the first box of the model. */
  static final int SIGN_FRONT = 3;
  static final int SIGN_BACK = 5;
  private static final String[] SIDES = {"south", "west", "north", "east"};

  private EntityModels() {
  }

  /** @return null if the block is of another kind, or if the mod has no texture for it */
  static ModBaker.Baked bake(ResourceLocation block, Map<String, String> properties) {
    Set<String> words = new HashSet<>(ModAssets.words(block.path.substring(block.path.lastIndexOf('/') + 1)));
    // Which way the block looks, clockwise and starting in the south.
    double turn = Arrays.asList(SIDES).indexOf(properties.getOrDefault("facing", "")) * 90;
    if (words.contains("sign")) {
      boolean standing = properties.containsKey("rotation");
      if (standing) {
        turn = number(properties.get("rotation")) * 22.5;
      }
      boolean hanging = words.contains("hanging");
      words.removeAll(SIGN_WORDS);
      if (hanging) {
        words.add("hanging");
      }
      Texture texture = turn < 0 ? null
        : ModAssets.findEntityTexture(block.namespace, "sign", words, hanging ? Set.of() : Set.of("hanging"), 2);
      if (texture == null) {
        return null;
      }
      return hanging ? hangingSign(texture, turn, standing, properties.getOrDefault("attached", "").equals("true"))
        : sign(texture, turn, standing);
    }
    if (words.contains("shulker") && properties.containsKey("facing")) {
      words.removeAll(Set.of("shulker", "box"));
      Texture texture = ModAssets.findEntityTexture(block.namespace, "shulker", words, Set.of(), 1);
      return texture == null ? null : shulkerBox(texture, properties.get("facing"));
    }
    if (turn < 0) {
      return null;
    }
    if (words.contains("chest")) {
      words.remove("chest");
      Set<String> others = new HashSet<>(List.of("left", "right", "boat"));
      if (!words.contains("trapped")) {
        others.add("trapped");
      }
      String type = properties.getOrDefault("type", "single");
      if (type.equals("left") || type.equals("right")) {
        Set<String> half = new HashSet<>(words);
        half.add(type);
        Set<String> otherHalf = new HashSet<>(others);
        otherHalf.remove(type);
        Texture texture = ModAssets.findEntityTexture(block.namespace, "chest", half, otherHalf, 1);
        if (texture != null) {
          return chest(texture, turn, type);
        }
      }
      Texture texture = ModAssets.findEntityTexture(block.namespace, "chest", words, others, 1);
      return texture == null ? null : chest(texture, turn, "single");
    }
    if (words.contains("bed") && properties.containsKey("part")) {
      words.remove("bed");
      Texture texture = ModAssets.findEntityTexture(block.namespace, "bed", words, Set.of(), 1);
      return texture == null ? null : bed(texture, turn, properties.get("part").equals("head"));
    }
    return null;
  }

  private static double number(String value) {
    try {
      return Double.parseDouble(value);
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  static ModBaker.Baked sign(Texture texture, double turn, boolean standing) {
    Shape shape = new Shape(texture, 64, 32);
    shape.translate(0.5, 0.5, 0.5);
    shape.rotate(1, -turn);
    if (!standing) {
      shape.translate(0, -5 / 16.0, -7 / 16.0);
    }
    shape.scale(2 / 3.0, -2 / 3.0, -2 / 3.0);
    shape.box(0, 0, -12, -14, -1, 24, 12, 2);
    if (standing) {
      shape.box(0, 14, -1, -2, -1, 2, 14, 2);
    }
    shape.baked.sign = SignText.Kind.NORMAL;
    return shape.baked;
  }

  static ModBaker.Baked hangingSign(Texture texture, double turn, boolean ceiling, boolean attached) {
    Shape shape = new Shape(texture, 64, 32);
    shape.translate(0.5, 15 / 16.0, 0.5);
    shape.rotate(1, -turn);
    shape.translate(0, -5 / 16.0, 0);
    shape.scale(1, -1, -1);
    shape.box(0, 12, -7, 0, -1, 14, 10, 2);
    if (!ceiling) {
      shape.box(0, 0, -8, -6, -2, 16, 2, 4);
    }
    if (ceiling && attached) {
      shape.box(14, 6, -6, -6, 0, 12, 6, 0);
    } else {
      double[] board = shape.place;
      for (int side = -1; side <= 1; side += 2) {
        for (int chain = 0; chain < 2; chain++) {
          shape.translate(side * 5 / 16.0, -6 / 16.0, 0);
          shape.rotate(1, chain == 0 ? -45 : 45);
          shape.box(chain * 6, 6, -1.5, 0, 0, 3, 6, 0);
          shape.place = board;
        }
      }
    }
    shape.baked.sign = SignText.Kind.HANGING;
    return shape.baked;
  }

  static ModBaker.Baked chest(Texture texture, double turn, String type) {
    Shape shape = new Shape(texture, 64, 64);
    shape.turnInBlock(1, -turn);
    // A half of a large chest goes on to the side of the block where the other half is.
    int left = type.equals("left") ? 0 : 1;
    int width = type.equals("single") ? 14 : 15;
    int lock = type.equals("single") ? 7 : type.equals("left") ? 0 : 15;
    shape.box(0, 19, left, 0, 1, width, 10, 14);
    shape.box(0, 0, left, 9, 1, width, 5, 14);
    shape.box(0, 0, lock, 7, 15, type.equals("single") ? 2 : 1, 4, 1);
    return shape.baked;
  }

  static ModBaker.Baked bed(Texture texture, double turn, boolean head) {
    Shape shape = new Shape(texture, 64, 64);
    shape.translate(0, 9 / 16.0, 0);
    shape.rotate(0, 90);
    shape.turnInBlock(2, 180 + turn);
    shape.box(0, head ? 0 : 22, 0, 0, 0, 16, 16, 6);
    double[] mattress = shape.place;
    for (int leg = 0; leg < 2; leg++) {
      shape.rotate(2, (leg == 0 ? 0 : 90) + (head ? 90 : 0) + (leg == 1 && !head ? 180 : 0));
      shape.rotate(0, 90);
      shape.box(50, (head ? 6 : 0) + leg * 12, leg == 0 ? 0 : -16, 6, head ? 0 : -16, 3, 3, 3);
      shape.place = mattress;
    }
    return shape.baked;
  }

  static ModBaker.Baked shulkerBox(Texture texture, String facing) {
    Shape shape = new Shape(texture, 64, 64);
    shape.translate(0.5, 0.5, 0.5);
    shape.scale(0.9995, 0.9995, 0.9995);
    int side = Arrays.asList(SIDES).indexOf(facing);
    if (facing.equals("down")) {
      shape.rotate(0, 180);
    } else if (side >= 0) {
      shape.rotate(1, -side * 90);
      shape.rotate(0, 90);
    }
    shape.scale(1, -1, -1);
    shape.translate(0, -1, 0);
    shape.box(0, 28, -8, 16, -8, 16, 8, 16);
    shape.box(0, 0, -8, 8, -8, 16, 12, 16);
    return shape.baked;
  }

  /** Makes the quads of boxes, with the textures laid out the way the game does it for its code. */
  private static final class Shape {
    final ModBaker.Baked baked = new ModBaker.Baked();
    private final Texture texture;
    /** The size of the texture that the positions in it are for. The image can be larger. */
    private final double width;
    private final double height;
    /** Where the boxes go: three rows of a matrix with four columns. */
    double[] place = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};

    Shape(Texture texture, double width, double height) {
      this.texture = texture;
      this.width = width;
      this.height = height;
    }

    private void apply(double[] m) {
      double[] result = new double[12];
      for (int row = 0; row < 3; row++) {
        for (int column = 0; column < 4; column++) {
          double sum = column == 3 ? place[row * 4 + 3] : 0;
          for (int i = 0; i < 3; i++) {
            sum += place[row * 4 + i] * m[i * 4 + column];
          }
          result[row * 4 + column] = sum;
        }
      }
      place = result;
    }

    void translate(double x, double y, double z) {
      apply(new double[] {1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z});
    }

    void scale(double x, double y, double z) {
      apply(new double[] {x, 0, 0, 0, 0, y, 0, 0, 0, 0, z, 0});
    }

    /** @param axis 0 for x, 1 for y, 2 for z */
    void rotate(int axis, double degrees) {
      double sin = Math.sin(Math.toRadians(degrees));
      double cos = Math.cos(Math.toRadians(degrees));
      int a = (axis + 1) % 3;
      int b = (axis + 2) % 3;
      double[] m = new double[12];
      m[axis * 4 + axis] = 1;
      m[a * 4 + a] = cos;
      m[a * 4 + b] = -sin;
      m[b * 4 + a] = sin;
      m[b * 4 + b] = cos;
      apply(m);
    }

    /** Rotate around the center of the block. */
    void turnInBlock(int axis, double degrees) {
      translate(0.5, 0.5, 0.5);
      rotate(axis, degrees);
      translate(-0.5, -0.5, -0.5);
    }

    private Vector3 point(double x, double y, double z) {
      double[] p = new double[3];
      for (int row = 0; row < 3; row++) {
        double value = (place[row * 4] * x + place[row * 4 + 1] * y + place[row * 4 + 2] * z) / 16 + place[row * 4 + 3];
        // What is on the border of the block shall be exactly there.
        p[row] = Math.abs(value - Math.rint(value)) < 1e-9 ? Math.rint(value) : value;
      }
      return new Vector3(p[0], p[1], p[2]);
    }

    /**
     * @param u Where the texture of the box begins, in pixels from the top left corner
     * @param x The corner of the box with the smallest coordinates, in 16ths of a block
     * @param w The size of the box
     */
    void box(double u, double v, double x, double y, double z, double w, double h, double d) {
      double x1 = x + w;
      double y1 = y + h;
      double z1 = z + d;
      // The texture of a box is unfolded: first the bottom and the top, below that the four sides. The y axis of
      // the shapes points down in most of them, so the first row is the top of the block there.
      face(point(x, y, z), point(x1, y, z), point(x, y, z1), u + d, v + d, w, -d);
      face(point(x, y1, z1), point(x1, y1, z1), point(x, y1, z), u + d + w, v, w, d);
      face(point(x, y1, z1), point(x, y1, z), point(x, y, z1), u, v + d + h, d, -h);
      face(point(x, y1, z), point(x1, y1, z), point(x, y, z), u + d, v + d + h, w, -h);
      face(point(x1, y1, z), point(x1, y1, z1), point(x1, y, z), u + d + w, v + d + h, d, -h);
      face(point(x1, y1, z1), point(x, y1, z1), point(x1, y, z1), u + d + w + d, v + d + h, w, -h);
    }

    /**
     * @param u The position in the texture that is at the origin of the quad
     * @param w How far the texture goes from there to the end of the first side
     * @param h How far the texture goes from there to the end of the second side, downwards
     */
    private void face(Vector3 origin, Vector3 first, Vector3 second, double u, double v, double w, double h) {
      if (w == 0 || h == 0) {
        return;
      }
      double bottom = 1 - v / height;
      Quad quad = new Quad(origin, first, second,
        new Vector4(u / width, (u + w) / width, bottom, bottom - h / height));
      baked.add(ModBaker.shared(quad), texture, Tint.NONE);
    }
  }
}
