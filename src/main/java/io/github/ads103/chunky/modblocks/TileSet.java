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

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The pictures for a face whose texture continues into the blocks next to it: for each combination of
 * sides and corners where it goes on there is a tile without the border there.
 *
 * <p>Tiles have numbers. Number 0 is the one for a block that stands alone.
 */
abstract class TileSet {
  // Where the texture goes on, clockwise from the top of the texture.
  static final int TOP = 1;
  static final int TOP_RIGHT = 2;
  static final int RIGHT = 4;
  static final int BOTTOM_RIGHT = 8;
  static final int BOTTOM = 16;
  static final int BOTTOM_LEFT = 32;
  static final int LEFT = 64;
  static final int TOP_LEFT = 128;
  private static final int SIDES = TOP | RIGHT | BOTTOM | LEFT;
  private static final int CORNERS = TOP_RIGHT | BOTTOM_RIGHT | BOTTOM_LEFT | TOP_LEFT;

  /**
   * The layout with a tile for each combination: what each tile of the sheet is for. A corner only counts
   * if the texture goes on at both sides next to it.
   */
  private static final int[][] FULL = {
    {0, 4, 68, 64, 20, 80, 21, 84},
    {16, 28, 124, 112, 5, 65, 69, 81},
    {17, 31, 255, 241, 23, 92, 29, 116},
    {1, 7, 199, 193, 197, 113, 71, 209},
    {119, 85, 95, 125, 93, 117, 247, 223},
    {221, -1, 215, 245, 87, 213, 253, 127},
  };
  private static final int[][] SIMPLE = {
    {0, 85, 16, 64},
    {68, 17, 4, 1},
    {21, 84, 20, 80},
    {69, 81, 5, 65},
  };
  private static final int[][] HORIZONTAL = {{0, RIGHT, LEFT | RIGHT, LEFT}};
  private static final int[][] VERTICAL = {{0}, {BOTTOM}, {TOP | BOTTOM}, {TOP}};

  private final Map<Integer, Texture> tiles = new ConcurrentHashMap<>();

  /** @return The number of the tile for these connections */
  abstract int number(int connections);

  final Texture tile(int number) {
    return tiles.computeIfAbsent(number, this::make);
  }

  abstract Texture make(int number);

  /** @return True if no pixel of a tile is transparent */
  abstract boolean isOpaque();

  /**
   * @param layout Name of the layout like the Fusion library calls it
   * @param image  All tiles
   * @return null if there is no such layout
   */
  static TileSet sheet(String layout, BitmapImage image) {
    switch (layout) {
      case "full":
        // Two more rows are allowed and not used, so that the image can be a square.
        return image.width == image.height ? new Sheet(FULL, image, 8, true) : new Sheet(FULL, image, 6, true);
      case "simple":
        return new Sheet(SIMPLE, image, 4, false);
      case "horizontal":
        return new Sheet(HORIZONTAL, image, 1, false);
      case "vertical":
        return new Sheet(VERTICAL, image, 4, false);
      case "compact": {
        BitmapImage[] tiles = row(image);
        return new Whole(tiles);
      }
      case "pieced":
        return new Pieces(row(image));
      default:
        return null;
    }
  }

  /** Animated textures have their frames below or next to each other. Take the first one. */
  static BitmapImage firstFrame(String layout, BitmapImage image) {
    int columns = layout.equals("vertical") ? 1 : layout.equals("full") ? 8
      : layout.equals("simple") || layout.equals("horizontal") ? 4 : 5;
    int rows = layout.equals("full") ? 6 : layout.equals("simple") || layout.equals("vertical") ? 4 : 1;
    int tile = Math.max(1, Math.min(image.width / columns, image.height / rows));
    return crop(image, 0, 0, columns * tile, rows * tile);
  }

  /**
   * The format of the CTM mod, that others use as well: the texture of a block that stands alone and an
   * image that has the four other tiles in two rows.
   */
  static TileSet withSingle(BitmapImage single, BitmapImage connected) {
    int width = connected.width / 2;
    int height = connected.height / 2;
    return pieces(single, crop(connected, 0, 0, width, height), crop(connected, width, 0, width, height),
      crop(connected, 0, height, width, height), crop(connected, width, height, width, height));
  }

  /**
   * Each quarter of a face is taken from one of these.
   *
   * @param single     With a border at all sides
   * @param all        Without a border
   * @param vertical   Goes on at the top and the bottom
   * @param horizontal Goes on at the left and the right
   * @param corners    Goes on at all sides, but not at the corners
   */
  static TileSet pieces(BitmapImage single, BitmapImage all, BitmapImage vertical, BitmapImage horizontal,
      BitmapImage corners) {
    return new Pieces(new BitmapImage[] {single, all, vertical, horizontal, corners});
  }

  private static BitmapImage[] row(BitmapImage image) {
    BitmapImage[] tiles = new BitmapImage[5];
    int width = Math.max(1, image.width / tiles.length);
    for (int i = 0; i < tiles.length; i++) {
      tiles[i] = crop(image, i * width, 0, width, image.height);
    }
    return tiles;
  }

  static BitmapImage crop(BitmapImage image, int x0, int y0, int width, int height) {
    BitmapImage result = new BitmapImage(width, height);
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        result.setPixel(x, y, image.getPixel(Math.min(x0 + x, image.width - 1), Math.min(y0 + y, image.height - 1)));
      }
    }
    return result;
  }

  private static boolean isOpaque(BitmapImage image) {
    for (int argb : image.data) {
      if (argb >>> 24 != 0xFF) {
        return false;
      }
    }
    return true;
  }

  /** Remove the corners where the texture does not go on at both sides. */
  private static int withoutLooseCorners(int connections) {
    int result = connections & SIDES;
    for (int corner = TOP_RIGHT; corner <= TOP_LEFT; corner <<= 2) {
      int next = corner == TOP_LEFT ? TOP : corner << 1;
      if ((connections & corner) != 0 && (connections & corner >> 1) != 0 && (connections & next) != 0) {
        result |= corner;
      }
    }
    return result;
  }

  /** One tile of a sheet for each face. */
  private static final class Sheet extends TileSet {
    private final BitmapImage image;
    private final boolean corners;
    private final int columns;
    private final int width;
    private final int height;
    private final Map<Integer, Integer> numbers = new HashMap<>();
    private final boolean opaque;

    Sheet(int[][] layout, BitmapImage image, int rows, boolean corners) {
      this.image = image;
      this.corners = corners;
      columns = layout[0].length;
      width = Math.max(1, image.width / columns);
      height = Math.max(1, image.height / rows);
      boolean allOpaque = true;
      for (int row = 0; row < layout.length; row++) {
        for (int column = 0; column < columns; column++) {
          if (layout[row][column] >= 0) {
            numbers.put(layout[row][column], row * columns + column);
            allOpaque &= TileSet.isOpaque(crop(image, column * width, row * height, width, height));
          }
        }
      }
      opaque = allOpaque;
    }

    @Override
    int number(int connections) {
      int known = corners ? withoutLooseCorners(connections) : connections & SIDES;
      Integer number = numbers.get(known);
      if (number == null) {
        // The layouts for one direction.
        int wanted = 0;
        for (int candidate : numbers.keySet()) {
          wanted |= candidate;
        }
        number = numbers.getOrDefault(known & wanted, 0);
      }
      return number;
    }

    @Override
    Texture make(int number) {
      return new Texture(crop(image, number % columns * width, number / columns * height, width, height));
    }

    @Override
    boolean isOpaque() {
      return opaque;
    }
  }

  /** Five tiles, each face shows one of them. */
  private static final class Whole extends TileSet {
    private final BitmapImage[] images;

    Whole(BitmapImage[] images) {
      this.images = images;
    }

    @Override
    int number(int connections) {
      if ((connections & SIDES) == SIDES) {
        return (connections & CORNERS) == CORNERS ? 1 : 4;
      }
      if ((connections & (TOP | BOTTOM)) == (TOP | BOTTOM)) {
        return 2;
      }
      return (connections & (LEFT | RIGHT)) == (LEFT | RIGHT) ? 3 : 0;
    }

    @Override
    Texture make(int number) {
      return new Texture(images[number]);
    }

    @Override
    boolean isOpaque() {
      return allOpaque(images);
    }
  }

  /** Five tiles, each quarter of a face is taken from one of them. */
  private static final class Pieces extends TileSet {
    private final BitmapImage[] images;

    Pieces(BitmapImage[] images) {
      this.images = images;
    }

    @Override
    int number(int connections) {
      return piece(connections, TOP, LEFT, TOP_LEFT)
        + 5 * (piece(connections, TOP, RIGHT, TOP_RIGHT)
        + 5 * (piece(connections, BOTTOM, LEFT, BOTTOM_LEFT)
        + 5 * piece(connections, BOTTOM, RIGHT, BOTTOM_RIGHT)));
    }

    private static int piece(int connections, int vertical, int horizontal, int corner) {
      if ((connections & vertical) == 0) {
        return (connections & horizontal) == 0 ? 0 : 3;
      }
      if ((connections & horizontal) == 0) {
        return 2;
      }
      return (connections & corner) != 0 ? 1 : 4;
    }

    @Override
    Texture make(int number) {
      int width = 0;
      int height = 0;
      for (BitmapImage image : images) {
        // They can have different resolutions.
        width = Math.max(width, image.width);
        height = Math.max(height, image.height);
      }
      BitmapImage result = new BitmapImage(width, height);
      for (int y = 0; y < height; y++) {
        for (int x = 0; x < width; x++) {
          int quarter = (y * 2 < height ? 0 : 2) + (x * 2 < width ? 0 : 1);
          BitmapImage image = images[number / POWERS[quarter] % 5];
          result.setPixel(x, y, image.getPixel(x * image.width / width, y * image.height / height));
        }
      }
      return new Texture(result);
    }

    private static final int[] POWERS = {1, 5, 25, 125};

    @Override
    boolean isOpaque() {
      return allOpaque(images);
    }
  }

  private static boolean allOpaque(BitmapImage[] images) {
    for (BitmapImage image : images) {
      if (!isOpaque(image)) {
        return false;
      }
    }
    return true;
  }
}
