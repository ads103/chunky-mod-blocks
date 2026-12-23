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

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import se.llbit.chunky.block.Block;
import se.llbit.chunky.model.QuadModel;
import se.llbit.nbt.CompoundTag;
import se.llbit.nbt.ListTag;
import se.llbit.nbt.StringTag;
import se.llbit.nbt.Tag;

import java.io.IOException;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SignTextTest {
  @Rule
  public TestPack pack = new TestPack();

  private final ModBlockProvider provider = new ModBlockProvider(null);

  @Before
  public void makeSigns() throws IOException {
    pack.image("entity/signs/oaky", 64, 32);
    pack.image("entity/signs/hanging/oaky", 64, 32);
    for (String name : new String[] {"oaky_wall_sign", "oaky_hanging_sign", "oaky_planks"}) {
      pack.block(name, "{\"textures\":{\"particle\":\"t:block/x\"}}");
    }
  }

  private static CompoundTag tag(String name, String property, String value) {
    CompoundTag properties = new CompoundTag();
    properties.add(property, new StringTag(value));
    CompoundTag tag = new CompoundTag();
    tag.add("Name", new StringTag(name));
    tag.add("Properties", properties);
    return tag;
  }

  private static CompoundTag lines(String... lines) {
    ListTag messages = new ListTag(Tag.TAG_STRING, List.of());
    for (String line : lines) {
      messages.add(new StringTag(line));
    }
    CompoundTag text = new CompoundTag();
    text.add("messages", messages);
    text.add("color", new StringTag("red"));
    return text;
  }

  private static int quads(Block block) {
    return ((QuadModel) ((ModBlock) block).getModel()).getQuads().length;
  }

  @Test
  public void aSignGetsItsTextFromTheWorld() {
    for (CompoundTag tag : new CompoundTag[] {tag("t:oaky_wall_sign", "facing", "north"), tag("t:oaky_hanging_sign", "rotation", "3")}) {
      Block sign = provider.getBlockByTag(tag.get("Name").stringValue(""), tag);
      assertTrue(sign.isModifiedByBlockEntity());
      CompoundTag data = new CompoundTag();
      data.add("front_text", lines("\"a\"", "\"\"", "\"\"", "\"\""));
      data.add("back_text", lines("\"\"", "\"\"", "\"\"", "\"\""));
      Tag withText = sign.getNewTagWithBlockEntity(tag, data);
      Block written = provider.getBlockByTag(sign.name, withText);
      assertEquals(quads(sign) + 1, quads(written));
      assertFalse("only once", written.isModifiedByBlockEntity());
      assertTrue(((ModBlock) written).isSignWithText((ModBlock) sign));

      CompoundTag bothSides = new CompoundTag();
      bothSides.add("front_text", lines("\"a\"", "\"\"", "\"\"", "\"\""));
      bothSides.add("back_text", lines("\"b\"", "\"\"", "\"\"", "\"\""));
      assertEquals(quads(sign) + 2, quads(provider.getBlockByTag(sign.name, sign.getNewTagWithBlockEntity(tag, bothSides))));
    }
  }

  @Test
  public void signsOfOlderVersionsHaveOneSide() {
    CompoundTag tag = tag("t:oaky_wall_sign", "facing", "north");
    Block sign = provider.getBlockByTag("t:oaky_wall_sign", tag);
    CompoundTag data = new CompoundTag();
    for (int i = 1; i <= 4; i++) {
      data.add("Text" + i, new StringTag(i == 2 ? "{\"text\":\"hello\"}" : "{\"text\":\"\"}"));
    }
    assertEquals(quads(sign) + 1, quads(provider.getBlockByTag(sign.name, sign.getNewTagWithBlockEntity(tag, data))));
  }

  @Test
  public void aSignWithoutTextStaysAsItIs() {
    CompoundTag tag = tag("t:oaky_wall_sign", "facing", "north");
    Block sign = provider.getBlockByTag("t:oaky_wall_sign", tag);
    assertNull(sign.getNewTagWithBlockEntity(tag, new CompoundTag()));
    CompoundTag data = new CompoundTag();
    data.add("front_text", lines("\"\"", "\"\"", "\"\"", "\"\""));
    assertNull(sign.getNewTagWithBlockEntity(tag, data));
    assertFalse(provider.getBlockByTag("t:oaky_planks", tag("t:oaky_planks", "facing", "north")).isModifiedByBlockEntity());
  }
}
