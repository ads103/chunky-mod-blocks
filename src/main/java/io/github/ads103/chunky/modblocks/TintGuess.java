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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The colors of faces with a tint index. The game asks the code of the block for these. Chunky can't, so they are
 * guessed from the names of the block and the texture.
 */
final class TintGuess {
  private static final String LEAVES = "leaves";
  private static final String GRASS = "grass";
  /**
   * The dyes and the color that a block with this color has on a map of the game. Most mods use it if they have one
   * gray texture for blocks of all colors. The order matters: "light_blue" has "blue" in it.
   */
  private static final Map<String, Integer> DYES = new LinkedHashMap<>();
  /** Fewer blocks that have the name of a color instead of another one are not a set of dyed blocks. */
  private static final int MIN_DYES = 8;

  static {
    DYES.put("light_blue", 0x6699D8);
    DYES.put("light_gray", 0x999999);
    DYES.put("white", 0xFFFFFF);
    DYES.put("orange", 0xD87F33);
    DYES.put("magenta", 0xB24CD8);
    DYES.put("yellow", 0xE5E533);
    DYES.put("lime", 0x7FCC19);
    DYES.put("pink", 0xF27FA5);
    DYES.put("gray", 0x4C4C4C);
    DYES.put("cyan", 0x4C7F99);
    DYES.put("purple", 0x7F3FB2);
    DYES.put("blue", 0x334CB2);
    DYES.put("brown", 0x664C33);
    DYES.put("green", 0x667F33);
    DYES.put("red", 0x993333);
    DYES.put("black", 0x191919);
  }

  /** Name of a block with * instead of the color -> true if there are such blocks for the other dyes. */
  private static final Map<ResourceLocation, Boolean> sets = new ConcurrentHashMap<>();

  private TintGuess() {
  }

  static void reset() {
    sets.clear();
  }

  /**
   * @return The part of the name of a block that matters for its tint: "leaves" if it suggests foliage, "grass" if it
   *         suggests grass, the name of a dye if there are blocks like this for all dyes, else ""
   */
  static String hint(String blockName) {
    String kind = plant(blockName.toLowerCase());
    if (!kind.isEmpty()) {
      return kind;
    }
    ResourceLocation block = ResourceLocation.parse(blockName);
    for (String dye : DYES.keySet()) {
      int start = wordStart(block.path, dye);
      if (start >= 0) {
        String before = block.path.substring(0, start);
        String after = block.path.substring(start + dye.length());
        return sets.computeIfAbsent(new ResourceLocation(block.namespace, before + "*" + after),
          pattern -> isSet(block.namespace, before, after)) ? dye : "";
      }
    }
    return "";
  }

  private static String plant(String names) {
    if (names.contains("leaves") || names.contains("leaf") || names.contains("foliage")) {
      return LEAVES;
    }
    return names.contains("grass") || names.contains("fern") ? GRASS : "";
  }

  private static boolean isSet(String namespace, String before, String after) {
    int count = 0;
    for (String dye : DYES.keySet()) {
      ResourceLocation block = new ResourceLocation(namespace, before + dye + after);
      count += ModAssets.read(block.assetPath("blockstates", ".json")) != null ? 1 : 0;
    }
    return count >= MIN_DYES;
  }

  /** @return Where a name has some words that are separated by underscores or slashes from the rest, or -1 */
  private static int wordStart(String name, String words) {
    for (int start = name.indexOf(words); start >= 0; start = name.indexOf(words, start + 1)) {
      int end = start + words.length();
      if ((start == 0 || !Character.isLetterOrDigit(name.charAt(start - 1)))
        && (end == name.length() || !Character.isLetterOrDigit(name.charAt(end)))) {
        return start;
      }
    }
    return -1;
  }

  /**
   * @param hint        See {@link #hint}
   * @param textureName Name of the texture that is on the face
   */
  static Tint of(String hint, String textureName) {
    String kind = plant((hint + " " + textureName).toLowerCase());
    if (kind.equals(LEAVES)) {
      return Tint.BIOME_FOLIAGE;
    }
    if (kind.equals(GRASS)) {
      return Tint.BIOME_GRASS;
    }
    // A texture that is named after the dye has its color already.
    Integer color = DYES.get(hint);
    return color == null || wordStart(textureName, hint) >= 0 ? Tint.NONE : new Tint(color | 0xFF000000);
  }
}
