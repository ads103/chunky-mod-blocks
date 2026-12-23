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

import se.llbit.chunky.resources.BitmapImage;
import se.llbit.chunky.resources.Texture;
import se.llbit.math.Quad;
import se.llbit.math.Vector3;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The texture of a face that depends on where the block is and on what is around it. As a texture it is
 * what the face shows if nothing is known about that (on the map, for example). {@link Looks} replaces it
 * when all blocks of a scene are in place.
 *
 * <p>What a face can show has numbers, so that they can be saved with the scene. Number 0 is what this
 * texture itself shows.
 */
abstract class ContextTexture extends Texture {
  /** The number for a face that is not drawn. */
  static final int HIDDEN = -1;

  private static final Map<Object, ContextTexture> cache = new ConcurrentHashMap<>();

  /** Where the face looks: x, y, z. */
  final int[] side;

  private ContextTexture(Texture texture, int[] side) {
    super(texture.getBitmap());
    this.side = side;
  }

  static void reset() {
    cache.clear();
  }

  /** @return The number of what the face shows with these surroundings */
  abstract int look(Surroundings around);

  /** @return The texture with that number, null if the face is not drawn */
  abstract Texture texture(int look);

  /** @return True if no pixel is transparent, whatever is shown */
  abstract boolean isOpaque();

  /** How the texture is on the face of a block. */
  private record Orientation(int side, int up, int right) {
    private static final int[][] DIRECTIONS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    static Orientation of(Quad quad) {
      return new Orientation(nearest(quad.n, 1), nearest(quad.yv, quad.uv.w), nearest(quad.xv, quad.uv.y));
    }

    private static int nearest(Vector3 vector, double sign) {
      double x = sign < 0 ? -vector.x : vector.x;
      double y = sign < 0 ? -vector.y : vector.y;
      double z = sign < 0 ? -vector.z : vector.z;
      double largest = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
      if (Math.abs(y) == largest) {
        return y < 0 ? 0 : 1;
      }
      if (Math.abs(z) == largest) {
        return z < 0 ? 2 : 3;
      }
      return x < 0 ? 4 : 5;
    }

    static int[] direction(int index) {
      return DIRECTIONS[index];
    }
  }

  private record ConnectedKey(TileSet tiles, ConnectionRule rule, Orientation orientation) {
  }

  /** A face whose texture goes on in the blocks next to it. */
  static ContextTexture connected(TileSet tiles, ConnectionRule rule, Quad quad) {
    Orientation orientation = Orientation.of(quad);
    return cache.computeIfAbsent(new ConnectedKey(tiles, rule, orientation), k -> new Connected(tiles, rule, orientation));
  }

  private static final class Connected extends ContextTexture {
    private final TileSet tiles;
    private final ConnectionRule rule;
    private final int[] up;
    private final int[] right;

    Connected(TileSet tiles, ConnectionRule rule, Orientation orientation) {
      super(tiles.tile(0), Orientation.direction(orientation.side));
      this.tiles = tiles;
      this.rule = rule;
      this.up = Orientation.direction(orientation.up);
      this.right = Orientation.direction(orientation.right);
    }

    @Override
    int look(Surroundings around) {
      if (around.hides(side[0], side[1], side[2])) {
        return 0; // nobody can see it
      }
      boolean top = connects(around, 1, 0, 0);
      boolean right = connects(around, 0, 1, 2);
      boolean bottom = connects(around, -1, 0, 4);
      boolean left = connects(around, 0, -1, 6);
      int connections = (top ? TileSet.TOP : 0) | (right ? TileSet.RIGHT : 0) | (bottom ? TileSet.BOTTOM : 0)
        | (left ? TileSet.LEFT : 0);
      // The other corners make no difference.
      if (top && right && connects(around, 1, 1, 1)) {
        connections |= TileSet.TOP_RIGHT;
      }
      if (bottom && right && connects(around, -1, 1, 3)) {
        connections |= TileSet.BOTTOM_RIGHT;
      }
      if (bottom && left && connects(around, -1, -1, 5)) {
        connections |= TileSet.BOTTOM_LEFT;
      }
      if (top && left && connects(around, 1, -1, 7)) {
        connections |= TileSet.TOP_LEFT;
      }
      return tiles.number(connections);
    }

    private boolean connects(Surroundings around, int u, int r, int direction) {
      return rule.connects(new ConnectionRule.Link(around, up[0] * u + right[0] * r, up[1] * u + right[1] * r,
        up[2] * u + right[2] * r, side, direction));
    }

    @Override
    Texture texture(int look) {
      return tiles.tile(look);
    }

    @Override
    boolean isOpaque() {
      return tiles.isOpaque();
    }
  }

  /** A picture that is several blocks wide and high. */
  static ContextTexture repeated(Texture alone, Texture[] textures, int width, int height, Quad quad) {
    return new Repeated(alone, textures, width, height, Orientation.direction(Orientation.of(quad).side));
  }

  private static final class Repeated extends ContextTexture {
    private final Texture[] textures;
    private final int width;
    private final int height;

    Repeated(Texture alone, Texture[] textures, int width, int height, int[] side) {
      super(alone, side);
      this.textures = textures;
      this.width = width;
      this.height = height;
    }

    @Override
    int look(Surroundings around) {
      // This is how the Athena library counts, including the picture being mirrored where the coordinates
      // are negative.
      int[] position = around.position();
      int x = Math.abs(position[0]);
      int y = Math.abs(position[1]);
      int z = Math.abs(position[2]);
      if (side[0] != 0) {
        return 1 + (side[0] > 0 ? Math.abs(z - width - 1) : z) % width + y % height * height;
      }
      if (side[2] != 0) {
        return 1 + (side[2] < 0 ? Math.abs(x - width - 1) : x) % width + y % height * height;
      }
      return 1 + x % width + (side[1] < 0 ? Math.abs(z - width - 1) : z) % height * height;
    }

    @Override
    Texture texture(int look) {
      return look >= 1 && look <= textures.length ? textures[look - 1] : this;
    }

    @Override
    boolean isOpaque() {
      return Arrays.stream(textures).allMatch(ModTextures::isOpaque);
    }
  }

  /** The side of a pillar: it has other textures at its ends than in between. */
  static ContextTexture pillar(Texture alone, Texture top, Texture center, Texture bottom, ConnectionRule rule, Quad quad) {
    Orientation orientation = Orientation.of(quad);
    return new Pillar(new Texture[] {alone, top, center, bottom}, rule, Orientation.direction(orientation.side),
      Orientation.direction(orientation.up));
  }

  private static final class Pillar extends ContextTexture {
    private final Texture[] textures;
    private final ConnectionRule rule;
    private final int[] up;

    Pillar(Texture[] textures, ConnectionRule rule, int[] side, int[] up) {
      super(textures[0], side);
      this.textures = textures;
      this.rule = rule;
      this.up = up;
    }

    @Override
    int look(Surroundings around) {
      boolean above = rule.connects(new ConnectionRule.Link(around, up[0], up[1], up[2], side, 0));
      boolean below = rule.connects(new ConnectionRule.Link(around, -up[0], -up[1], -up[2], side, 4));
      return above ? (below ? 2 : 3) : (below ? 1 : 0);
    }

    @Override
    Texture texture(int look) {
      return textures[look & 3];
    }

    @Override
    boolean isOpaque() {
      return Arrays.stream(textures).allMatch(ModTextures::isOpaque);
    }
  }

  private record CulledKey(Texture texture, ConnectionRule rule, int side) {
  }

  /**
   * A face that is not drawn between two blocks of the same kind. That is how the game draws glass and
   * other blocks that one can look through.
   */
  static ContextTexture culled(Texture texture, Quad quad) {
    return culled(texture, ConnectionRule.SAME_BLOCK, quad);
  }

  /** @param rule For which blocks in front of it the face is not drawn */
  static ContextTexture culled(Texture texture, ConnectionRule rule, Quad quad) {
    if (texture instanceof Culled) {
      return (ContextTexture) texture;
    }
    int side = Orientation.of(quad).side;
    return cache.computeIfAbsent(new CulledKey(texture, rule, side),
      k -> new Culled(texture, rule, Orientation.direction(side)));
  }

  private static final class Culled extends ContextTexture {
    private final Texture texture;
    private final ConnectionRule rule;

    Culled(Texture texture, ConnectionRule rule, int[] side) {
      super(texture, side);
      this.texture = texture;
      this.rule = rule;
    }

    @Override
    int look(Surroundings around) {
      if (rule.connects(new ConnectionRule.Link(around, side[0], side[1], side[2], side, 0))) {
        return HIDDEN;
      }
      return texture instanceof ContextTexture ? ((ContextTexture) texture).look(around) : 0;
    }

    @Override
    Texture texture(int look) {
      if (look == HIDDEN) {
        return null;
      }
      return texture instanceof ContextTexture ? ((ContextTexture) texture).texture(look) : texture;
    }

    @Override
    boolean isOpaque() {
      return ModTextures.isOpaque(texture);
    }
  }

  /** The faces of a fluid. All but the last are drawn if there is nothing around the fluid. */
  enum FluidFace {
    SURFACE, BOTTOM, SIDE, SIDE_BELOW_FLUID;

    /** @param side The side of the block that the face looks at */
    boolean isDrawn(Surroundings around, int[] side) {
      switch (this) {
        case SURFACE:
          return !isSame(around, 0, 1, 0);
        case BOTTOM:
          return !isSame(around, 0, -1, 0);
        case SIDE:
          return !isSame(around, side[0], side[1], side[2]);
        default:
          return isSame(around, 0, 1, 0) && !isSame(around, side[0], side[1], side[2]);
      }
    }

    private static boolean isSame(Surroundings around, int x, int y, int z) {
      return around.at(0, 0, 0).name().equals(around.at(x, y, z).name());
    }
  }

  private record FluidKey(Texture texture, FluidFace face, int side) {
  }

  static ContextTexture fluid(Texture texture, FluidFace face, Quad quad) {
    int side = Orientation.of(quad).side;
    return cache.computeIfAbsent(new FluidKey(texture, face, side),
      k -> new Fluid(texture, face, Orientation.direction(side)));
  }

  private static final class Fluid extends ContextTexture {
    private static final Texture NOTHING = new Texture(new BitmapImage(1, 1));

    private final Texture texture;
    private final FluidFace face;

    Fluid(Texture texture, FluidFace face, int[] side) {
      super(face == FluidFace.SIDE_BELOW_FLUID ? NOTHING : texture, side);
      this.texture = texture;
      this.face = face;
    }

    @Override
    int look(Surroundings around) {
      boolean drawn = face.isDrawn(around, side);
      if (face == FluidFace.SIDE_BELOW_FLUID) {
        return drawn ? 1 : 0;
      }
      return drawn ? 0 : HIDDEN;
    }

    @Override
    Texture texture(int look) {
      return look == (face == FluidFace.SIDE_BELOW_FLUID ? 1 : 0) ? texture : null;
    }

    @Override
    boolean isOpaque() {
      return false;
    }
  }
}
