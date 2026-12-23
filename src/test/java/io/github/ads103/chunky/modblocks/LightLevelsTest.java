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

import org.junit.Test;
import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.nbt.ByteArrayTag;
import se.llbit.nbt.ByteTag;
import se.llbit.nbt.CompoundTag;
import se.llbit.nbt.ErrorTag;
import se.llbit.nbt.ListTag;
import se.llbit.nbt.Tag;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LightLevelsTest {
  private final Scene scene = new Scene();
  private final LightLevels levels = new LightLevels(() -> scene);

  @Test
  public void aPlaceThatIsDarkTellsThatTheBlockGivesNoLight() {
    LightLevels.Guess guess = levels.new Guess("t:stone");
    assertTrue(guess.judge(0, 7));
    assertEquals(0, guess.level());
  }

  @Test
  public void aBlockThatIsBrighterThanWhatIsNextToItGivesLight() {
    LightLevels.Guess guess = levels.new Guess("t:lamp");
    assertFalse("one place can be wrong", guess.judge(12, 11));
    assertEquals(12, guess.level());
    assertFalse("two lamps next to each other", guess.judge(12, 12));
    assertFalse("lit by something else, that tells nothing", guess.judge(14, 15));
    assertTrue(guess.judge(12, 0));
    assertEquals(12, guess.level());
  }

  @Test
  public void lightFromOutsideIsNotFromTheBlock() {
    LightLevels.Guess guess = levels.new Guess("t:stone");
    assertFalse(guess.judge(13, 14));
    assertFalse("the light next to it is not known", guess.judge(9, -1));
    assertFalse(guess.judge(-1, 3));
    assertEquals(0, guess.level());
  }

  @Test
  public void aBlockIsNotALampIfAnotherPlaceIsDarker() {
    LightLevels.Guess guess = levels.new Guess("t:frame");
    guess.judge(12, 11);
    assertTrue(guess.judge(4, 5));
    assertEquals(0, guess.level());

    guess = levels.new Guess("t:frame");
    guess.judge(12, 11);
    assertTrue("another level", guess.judge(15, 14));
    assertEquals(0, guess.level());
  }

  @Test
  public void levelsAreSavedWithTheScene() {
    levels.new Guess("t:lamp[lit=true]").judge(12, 11);
    levels.new Guess("t:small").judge(3, 2);
    assertEquals(12, levels.saved("t:lamp[lit=true]"));
    assertEquals(12, levels.new Guess("t:lamp[lit=true]").level());
    assertEquals(0, levels.saved("t:lamp[lit=false]"));

    // The mod was changed and the lamp gives no light anymore.
    levels.new Guess("t:lamp[lit=true]").judge(0, 0);
    assertEquals(0, levels.saved("t:lamp[lit=true]"));
    assertEquals(3, levels.saved("t:small"));
  }

  private static Map<String, Tag> chunk(boolean lit, byte[] light, int section) {
    CompoundTag tag = new CompoundTag();
    tag.add("Y", new ByteTag(section));
    tag.add("BlockLight", new ByteArrayTag(light));
    Map<String, Tag> data = new HashMap<>();
    data.put(".sections", new ListTag(Tag.TAG_COMPOUND, Collections.singletonList(tag)));
    data.put(".Level.Sections", new ErrorTag(""));
    data.put(".isLightOn", lit ? new ByteTag(1) : new ErrorTag(""));
    return data;
  }

  @Test
  public void theLightOfAChunkIsRead() {
    byte[] light = new byte[2048];
    int index = (3 << 8) + (5 << 4) + 6; // y, z, x
    light[index / 2] = (byte) 0xE9; // the lower half is for the even x
    LightLevels.ChunkLight chunk = LightLevels.ChunkLight.of(chunk(true, light, -4));
    assertEquals(9, chunk.level(6, -64 + 3, 5));
    assertEquals(14, chunk.level(7, -64 + 3, 5));
    assertEquals(0, chunk.level(8, -64 + 3, 5));
    assertEquals("a section that is not saved is dark", 0, chunk.level(6, 3, 5));
  }

  @Test
  public void aChunkWithoutLightTellsNothing() {
    LightLevels.ChunkLight chunk = LightLevels.ChunkLight.of(chunk(false, new byte[2048], 0));
    assertEquals(-1, chunk.level(6, 3, 5));
  }

  @Test
  public void propertiesOfABlockStateAreInOrder() {
    Map<String, String> properties = new HashMap<>();
    assertEquals("t:a", ModBlockProvider.stateName("t:a", properties));
    properties.put("lit", "true");
    properties.put("facing", "up");
    assertEquals("t:a[facing=up,lit=true]", ModBlockProvider.stateName("t:a", properties));
  }
}
