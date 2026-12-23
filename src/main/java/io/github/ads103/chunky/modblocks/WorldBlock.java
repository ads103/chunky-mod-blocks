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

import se.llbit.nbt.NamedTag;
import se.llbit.nbt.StringTag;
import se.llbit.nbt.Tag;
import se.llbit.chunky.block.BlockSpec;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A block of the world like the rules for connected textures see it: its name and its properties.
 */
record WorldBlock(String name, Map<String, String> properties) {
  static final WorldBlock AIR = new WorldBlock("minecraft:air", Collections.emptyMap());
  /** A block that is completely enclosed by others. Chunky does not remember which one it was. */
  static final WorldBlock HIDDEN = new WorldBlock("", Collections.emptyMap());

  /** @param name The name to use if the tag has none (like the tags that Chunky makes itself) */
  static WorldBlock of(Tag tag, String name) {
    if (tag instanceof StringTag) {
      // Since 26.3 a block without properties can be just its name.
      return new WorldBlock(tag.stringValue(name), Collections.emptyMap());
    }
    return new WorldBlock(tag.get("Name").stringValue(name), properties(tag));
  }

  static Map<String, String> properties(Tag tag) {
    Map<String, String> properties = new LinkedHashMap<>();
    for (NamedTag property : BlockSpec.getPropertiesTag(tag).asCompound()) {
      properties.put(property.name, property.tag.stringValue(""));
    }
    return properties;
  }

  boolean isAir() {
    return name.equals("minecraft:air") || name.equals("minecraft:cave_air") || name.equals("minecraft:void_air");
  }
}
