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
import se.llbit.math.Quad;
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntBinaryOperator;

/**
 * The shape of the fluids of mods, which the game makes with code: the heights of the four corners are the average of
 * the blocks around them, next to the same fluid there is no side, and below it the fluid fills the whole block.
 *
 * <p>How a fluid looks is a number with the heights of the corners (six bits each) and which faces are not drawn. It
 * is saved with the scene, see {@link Looks}. 0 is a fluid with nothing around it.
 */
final class FluidModel {
  /** Heights are saved in this many steps. All heights that a block of the fluid can have (ninths) are exact. */
  private static final int STEPS = 63;
  /** The corners in the order of their bits: x and z. Two neighbours in this list have a side between them. */
  private static final int[][] CORNERS = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
  /** What is next to the side between a corner and the next one: x and z. */
  private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
  private static final int NO_SURFACE = 1 << 24;
  private static final int NO_BOTTOM = 1 << 25;
  private static final int NO_SIDE = 1 << 26;
  /** Rows of a texture that is cut off along a line, for each row of the texture. */
  private static final int FINER = 8;

  private static final Map<Object, Texture> cutTextures = new ConcurrentHashMap<>();

  private final Texture still;
  private final Texture side;
  /** How much of the texture is on a side. It is twice as large as a side if it can also be turned on the surface. */
  private final double part;
  private final Tint tint;
  private final int level;

  private FluidModel(Texture still, Texture side, double part, Tint tint, int level) {
    this.still = still;
    this.side = side;
    this.part = part;
    this.tint = tint;
    this.level = level;
  }

  static void reset() {
    cutTextures.clear();
  }

  /**
   * @param block The name of the block
   * @param name  The texture that is in the model of the block, for its particles
   * @param level 0 for a source, 1 to 7 for how far it flowed, 8 and more for a fluid that falls
   * @return The fluid with nothing around it, null if there is no texture
   */
  static ModBaker.Baked bake(ResourceLocation block, ResourceLocation name, int level) {
    Tint tint = Tint.NONE;
    if (name.namespace.equals(ResourceLocation.DEFAULT_NAMESPACE)) {
      // Many mods have just the model of water here. Maybe there is a texture with the name of the block.
      ResourceLocation own = ModAssets.findTexture(block);
      if (own != null && own.path.matches(".*(still|source|fluid|liquid).*")) {
        name = own;
      } else if (name.path.contains("water")) {
        tint = Tint.BIOME_WATER;
      }
    }
    Texture still = ModTextures.get(name);
    if (still == ModTextures.MISSING) {
      return null;
    }
    Texture side = still;
    double part = 1;
    for (String flowing : new String[] {name.path.replace("still", "flow"), name.path.replace("still", "flowing"),
        name.path.replace("source", "flowing")}) {
      ResourceLocation location = new ResourceLocation(name.namespace, flowing);
      if (!location.equals(name) && ModAssets.read(location.assetPath("textures", ".png")) != null) {
        side = ModTextures.get(location);
        part = side.getWidth() >= still.getWidth() * 2 ? 0.5 : 1;
        break;
      }
    }
    return new FluidModel(still, side, part, tint, level).bake(0);
  }

  private static double ownHeight(int level) {
    return (level > 0 && level < 8 ? 8 - level : 8) / 9.0;
  }

  // The following is like LiquidBlockRenderer of the game.

  /** @return How the fluid looks with these surroundings */
  int look(Surroundings around) {
    int look = 0;
    double own = height(around, 0, 0);
    for (int i = 0; i < 4; i++) {
      double height = own;
      if (own < 1) {
        int x = CORNERS[i][0] * 2 - 1;
        int z = CORNERS[i][1] * 2 - 1;
        height = average(own, height(around, 0, z), height(around, x, 0), height(around, x, z));
      }
      look |= (int) Math.round(height * STEPS) << (i * 6);
      look |= isSame(around, SIDES[i][0], 0, SIDES[i][1]) ? NO_SIDE << i : 0;
    }
    look |= isSame(around, 0, 1, 0) ? NO_SURFACE : 0;
    look |= isSame(around, 0, -1, 0) ? NO_BOTTOM : 0;
    return look == alone() ? 0 : look;
  }

  /** Next to a fluid is nothing, and that lowers its corners: in the game even a single source is not flat. */
  private int alone() {
    int height = (int) Math.round(average(ownHeight(level), 0, 0, 0) * STEPS);
    return height | height << 6 | height << 12 | height << 18;
  }

  private static double average(double own, double next1, double next2, double diagonal) {
    if (next1 >= 1 || next2 >= 1) {
      return 1;
    }
    boolean isNextToFluid = next1 > 0 || next2 > 0;
    if (isNextToFluid && diagonal >= 1) {
      return 1;
    }
    double sum = 0;
    double weights = 0;
    for (double height : new double[] {own, next1, next2, isNextToFluid ? diagonal : -1}) {
      double weight = height >= 0.8 ? 10 : height >= 0 ? 1 : 0;
      sum += height * weight;
      weights += weight;
    }
    return sum / weights;
  }

  private static boolean isSame(Surroundings around, int x, int y, int z) {
    return around.at(0, 0, 0).name().equals(around.at(x, y, z).name());
  }

  /** @return The height of the fluid there, 0 for air and the like, -1 for a solid block */
  private static double height(Surroundings around, int x, int z) {
    if (!isSame(around, x, 0, z)) {
      return around.hides(x, 0, z) ? -1 : 0;
    }
    if (isSame(around, x, 1, z)) {
      return 1;
    }
    String level = around.at(x, 0, z).properties().getOrDefault("level", "0");
    return ownHeight(level.matches("[0-9]{1,2}") ? Integer.parseInt(level) : 0);
  }

  /** @param look From {@link #look} */
  ModBaker.Baked bake(int look) {
    ModBaker.Baked baked = new ModBaker.Baked();
    baked.fluid = this;
    if (look == 0) {
      look = alone();
    }
    double[] height = new double[4];
    for (int i = 0; i < 4; i++) {
      height[i] = (look >> (i * 6) & STEPS) / (double) STEPS;
    }
    if ((look & NO_BOTTOM) == 0) {
      baked.add(new Quad(new Vector3(0, 0, 0), new Vector3(1, 0, 0), new Vector3(0, 0, 1), new Vector4(0, 1, 1, 0)), still, tint);
    }
    for (int i = 0; i < 4; i++) {
      if ((look & NO_SIDE << i) == 0) {
        addSide(baked, CORNERS[(i + 1) % 4], CORNERS[i], height[(i + 1) % 4], height[i]);
      }
    }
    if ((look & NO_SURFACE) == 0) {
      if (Math.abs(height[0] + height[2] - height[1] - height[3]) < 1e-9) {
        addSurface(baked, still, 3, height);
      } else {
        // Two triangles. A quad is a parallelogram, so the other half of each is cut off.
        addSurface(baked, cut(still, "lower left", 1, still.getWidth(), (x, y) -> x - y), 3, height);
        addSurface(baked, cut(still, "upper right", 1, still.getWidth(), (x, y) -> y - x), 1, height);
      }
    }
    // One of the textures looks around for the whole fluid.
    if (baked.textures.isEmpty()) {
      baked.add(new Quad(new Vector3(0, 0, 0), new Vector3(1, 0, 0), new Vector3(0, 0, 1), new Vector4(0, 1, 0, 1)),
        ModTextures.NOTHING, tint);
    }
    baked.textures.set(0, ContextTexture.fluid(this, baked.textures.get(0)));
    return baked;
  }

  /** @param at The corner where the quad begins. The next corner and the one before are at the ends of its sides. */
  private void addSurface(ModBaker.Baked baked, Texture texture, int at, double[] height) {
    int next = (at + 3) % 4;
    int before = (at + 1) % 4;
    Vector3 origin = new Vector3(CORNERS[at][0], height[at], CORNERS[at][1]);
    Vector3 alongX = new Vector3(CORNERS[next][0], height[next], CORNERS[next][1]);
    Vector3 alongZ = new Vector3(CORNERS[before][0], height[before], CORNERS[before][1]);
    double u = CORNERS[at][0];
    double v = 1 - CORNERS[at][1];
    // From above and from below. The second quad begins at the end of the first side.
    baked.add(new Quad(origin, alongX, alongZ, new Vector4(u, 1 - u, v, 1 - v)), texture, tint);
    Vector3 last = new Vector3(alongX.x + alongZ.x - origin.x, alongX.y + alongZ.y - origin.y, alongX.z + alongZ.z - origin.z);
    baked.add(new Quad(alongX, origin, last, new Vector4(1 - u, u, v, 1 - v)), texture, tint);
  }

  private void addSide(ModBaker.Baked baked, int[] left, int[] right, double leftHeight, double rightHeight) {
    double height = Math.max(leftHeight, rightHeight);
    if (height <= 0) {
      return;
    }
    Texture texture = side;
    double width = part;
    double bottom = 1 - part;
    if (leftHeight != rightHeight) {
      int size = Math.max(1, (int) Math.round(side.getWidth() * part));
      int rows = size * FINER;
      texture = cut(side, leftHeight + " " + rightHeight, FINER, size,
        (x, y) -> rows - y - 0.5 < rows * (leftHeight + (rightHeight - leftHeight) * (x + 0.5) / size) ? 0 : 1);
      width = 1;
      bottom = 0;
    }
    baked.add(new Quad(new Vector3(left[0], 0, left[1]), new Vector3(right[0], 0, right[1]), new Vector3(left[0], height, left[1]),
      new Vector4(0, width, bottom, bottom + height * (1 - bottom))), texture, tint);
  }

  private record Cut(Texture texture, String shape) {
  }

  /**
   * @param finer Rows of the result for each row of the texture
   * @param size  How much of the texture is used, from the top left corner
   * @param shape Is more than 0 for the pixels that are cut off
   */
  private static Texture cut(Texture texture, String shape, int finer, int size, IntBinaryOperator isCut) {
    return cutTextures.computeIfAbsent(new Cut(texture, shape), k -> {
      BitmapImage from = texture.getBitmap();
      BitmapImage image = new BitmapImage(size, size * finer);
      for (int y = 0; y < image.height; y++) {
        for (int x = 0; x < size; x++) {
          image.setPixel(x, y, isCut.applyAsInt(x, y) > 0 ? 0 : from.getPixel(x, Math.min(from.height - 1, y / finer)));
        }
      }
      return new Texture(image);
    });
  }
}
