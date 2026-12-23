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
import se.llbit.chunky.model.Tint;

import java.io.IOException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

/** The colors of faces with a tint index are guessed from names. */
public class TintGuessTest {
  private static final String[] DYES = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
    "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};

  @Rule
  public TestPack pack = new TestPack();

  /** Make blocks that have the name of a dye instead of the star. */
  private void blocks(String pattern, int count) throws IOException {
    for (int i = 0; i < count; i++) {
      pack.file("assets/t/blockstates/" + pattern.replace("*", DYES[i]) + ".json", "{}");
    }
  }

  @Test
  public void plantsHaveTheColorOfTheBiome() {
    assertSame(Tint.BIOME_FOLIAGE, TintGuess.of(TintGuess.hint("t:oak_leaves"), "t:block/x"));
    assertSame(Tint.BIOME_GRASS, TintGuess.of(TintGuess.hint("t:tall_grass"), "t:block/x"));
    assertSame("the name of the texture counts too", Tint.BIOME_GRASS, TintGuess.of("", "t:block/fern"));
    assertSame(Tint.NONE, TintGuess.of(TintGuess.hint("t:machine"), "t:block/x"));
  }

  @Test
  public void aBlockInAllColorsHasTheColorOfItsDye() throws IOException {
    blocks("*_glass_pane", 16);
    assertEquals("red", TintGuess.hint("t:red_glass_pane"));
    assertEquals("not blue", "light_blue", TintGuess.hint("t:light_blue_glass_pane"));
    Tint tint = TintGuess.of("red", "t:block/glass");
    assertEquals(Tint.TintType.CONSTANT, tint.type);
    assertEquals(Math.pow(0x99 / 255.0, 2.2), tint.tint[0], 1e-3);
    assertEquals(Math.pow(0x33 / 255.0, 2.2), tint.tint[1], 1e-3);
    assertSame("the color is in the texture", Tint.NONE, TintGuess.of("red", "t:block/red_glass"));
  }

  @Test
  public void otherNamesWithColorsMeanNothing() throws IOException {
    blocks("*_cherry_planks", 1);
    blocks("*_petals", 3);
    pack.file("assets/t/blockstates/black_cherry_planks.json", "{}");
    assertEquals("", TintGuess.hint("t:black_cherry_planks"));
    assertEquals("", TintGuess.hint("t:orange_petals"));
    blocks("*stone_lamp", 16);
    assertEquals("not a word of its own", "", TintGuess.hint("t:redstone_lamp"));
  }
}
