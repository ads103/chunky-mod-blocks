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

import it.unimi.dsi.fastutil.ints.IntIntMutablePair;
import se.llbit.chunky.block.Block;
import se.llbit.chunky.block.BlockSpec;
import se.llbit.chunky.block.minecraft.Air;
import se.llbit.chunky.chunk.BlockPalette;
import se.llbit.chunky.world.Material;
import se.llbit.log.Log;
import se.llbit.math.Octree;
import se.llbit.nbt.CompoundTag;
import se.llbit.nbt.IntTag;
import se.llbit.nbt.ListTag;
import se.llbit.nbt.NamedTag;
import se.llbit.nbt.SpecificTag;
import se.llbit.nbt.StringTag;
import se.llbit.nbt.Tag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws the parts of blocks that are outside of the cell of the block, like the back of a chair that is
 * higher than one block.
 *
 * <p>A ray only looks at the block of the cell that it is in. So when all blocks of a scene are in place,
 * the cells that a block reaches into get a new block: what was there, together with the part.
 *
 * <p>The new block has a tag like all blocks do: the tag of what was there, with an extra entry that lists
 * the parts. Chunky saves the tags with the scene, so {@link ModBlockProvider} can make the block again
 * when the scene is opened. Without the plugin, only the parts are missing.
 */
final class Overhang {
  /** The entry with the parts of other blocks in the tag of a block. */
  static final String PARTS = "modBlocksParts";

  /**
   * How many different combinations are made for one scene. A combination takes a few kilobytes, this is
   * only here so that a strange world can't use up the memory.
   */
  private static final int MAX_COMBINATIONS = 30_000;

  private record Cell(int x, int y, int z) {
  }

  /** What one block has in one cell next to it. */
  private record Part(ModBlock block, int number, ModelCells.Offset offset) {
    static final Comparator<Part> ORDER = Comparator.comparing(Part::offset).thenComparingInt(Part::number);
  }

  private record Combination(int type, List<Part> parts) {
  }

  /** Block states for which this is equal have the same parts, so only one of them is used for all. */
  private record Look(String name, ModelCells cells, float emittance) {
  }

  private final ModBlockProvider provider;

  Overhang(ModBlockProvider provider) {
    this.provider = provider;
  }

  /**
   * Put the parts of blocks into the cells next to them.
   *
   * @param blocks With positions in the octree
   */
  void place(List<Placements.Placed> blocks, Octree octree, BlockPalette palette) {
    int size = 1 << octree.getDepth();
    Map<ModBlock, List<Part>> partsOf = new IdentityHashMap<>();
    Map<Look, List<Part>> looks = new HashMap<>();
    Map<Cell, List<Part>> cells = new LinkedHashMap<>();
    for (Placements.Placed block : blocks) {
      for (Part part : partsOf.computeIfAbsent(block.block(), b -> parts(b, looks))) {
        Cell cell = new Cell(block.x() + part.offset.x(), block.y() + part.offset.y(), block.z() + part.offset.z());
        if (cell.x >= 0 && cell.y >= 0 && cell.z >= 0 && cell.x < size && cell.y < size && cell.z < size) {
          cells.computeIfAbsent(cell, c -> new ArrayList<>(2)).add(part);
        }
      }
    }

    Map<Combination, Integer> made = new HashMap<>();
    IntIntMutablePair node = new IntIntMutablePair(0, 0);
    int skipped = 0;
    for (Map.Entry<Cell, List<Part>> entry : cells.entrySet()) {
      Cell cell = entry.getKey();
      octree.getImplementation().getWithLevel(node, cell.x, cell.y, cell.z);
      List<Part> parts = entry.getValue();
      parts.sort(Part.ORDER);
      Combination combination = new Combination(node.leftInt(), parts);
      Integer type = made.get(combination);
      if (type == null) {
        if (made.size() >= MAX_COMBINATIONS) {
          skipped++;
          continue;
        }
        type = make(palette, combination);
        made.put(combination, type);
      }
      if (type != combination.type) {
        octree.set(type, cell.x, cell.y, cell.z);
      }
    }
    if (skipped > 0) {
      Log.warnf("Mod blocks: too many different combinations of blocks that are larger than one block, "
        + "%d of them are cut off", skipped);
    }
  }

  private static List<Part> parts(ModBlock block, Map<Look, List<Part>> looks) {
    Look look = new Look(block.name, block.cells(), block.emittance);
    List<Part> parts = looks.get(look);
    if (parts == null) {
      parts = new ArrayList<>();
      for (ModelCells.Offset offset : block.cells().outside().keySet()) {
        parts.add(new Part(block, looks.size(), offset));
      }
      looks.put(look, parts);
    }
    return parts;
  }

  /** @return The type of the block with the parts, or the type of what is there if they can't be added */
  private static int make(BlockPalette palette, Combination combination) {
    if (combination.type == Octree.ANY_TYPE) {
      return combination.type; // enclosed by other blocks
    }
    Block there = palette.get(combination.type);
    boolean empty = there instanceof Air;
    if (!empty && (there.opaque || quads(there) == null)) {
      return combination.type;
    }

    Material material = empty ? combination.parts.get(0).block : there;
    List<CompoundTag> parts = new ArrayList<>();
    for (Part part : combination.parts) {
      // A block has one material for everything in it, so a lamp can't share a cell with a chair.
      if (sameMaterial(part.block, material)) {
        CompoundTag tag = new CompoundTag();
        tag.add("Block", (SpecificTag) part.block.tag());
        tag.add("X", new IntTag(part.offset.x()));
        tag.add("Y", new IntTag(part.offset.y()));
        tag.add("Z", new IntTag(part.offset.z()));
        parts.add(tag);
      }
    }
    if (parts.isEmpty()) {
      return combination.type;
    }
    CompoundTag tag = new CompoundTag();
    if (empty) {
      tag.add("Name", new StringTag("minecraft:air"));
    } else {
      addEntries(tag, palette.getBlockSpec(combination.type).getTag());
    }
    tag.add(PARTS, new ListTag(Tag.TAG_COMPOUND, parts));
    return palette.put(tag);
  }

  /** Copy the entries that say which block it is. */
  static void addEntries(CompoundTag tag, Tag from) {
    if (from instanceof StringTag) {
      // Since 26.3 a block without properties can be just its name.
      tag.add("Name", (StringTag) from);
      return;
    }
    for (NamedTag entry : from.asCompound()) {
      if (!entry.name.equals(PARTS)) {
        tag.add(entry.name, entry.tag);
      }
    }
  }

  static boolean hasParts(Tag tag) {
    return tag.get(PARTS).isList();
  }

  /** Make the block for a tag with parts. */
  Block combine(Tag tag) {
    CompoundTag baseTag = new CompoundTag();
    addEntries(baseTag, tag);
    Block base = new BlockSpec(baseTag).toBlock();
    ModBaker.Baked all = new ModBaker.Baked();
    StringBuilder description = new StringBuilder();
    Block material = null;
    int parts = 0;
    if (!(base instanceof Air)) {
      ModBaker.Baked quads = quads(base);
      if (quads == null) {
        return base;
      }
      all.addAll(quads);
      material = base;
      description.append(base.description());
    }
    for (SpecificTag part : tag.get(PARTS).asList()) {
      Tag blockTag = part.get("Block");
      Block block = provider.getBlockByTag(blockTag.get("Name").stringValue(""), blockTag);
      if (!(block instanceof ModBlock)) {
        continue; // the mod is not there anymore
      }
      ModBaker.Baked quads = ((ModBlock) block).cells().outside().get(new ModelCells.Offset(
        part.get("X").intValue(0), part.get("Y").intValue(0), part.get("Z").intValue(0)));
      if (quads == null) {
        continue; // the mod has another model for the block now
      }
      all.addAll(quads);
      parts++;
      if (material == null) {
        material = block;
      }
      description.append(description.length() > 0 ? ", " : "").append("part of ").append(block.name);
    }
    if (parts == 0) {
      return base;
    }
    ModBlock combined = new ModBlock(material.name, ModelCells.split(all), description.toString(), tag, null);
    copyMaterial(material, combined);
    return combined;
  }

  /** @return The quads of a block in the order in which they are drawn, or null if it isn't made of quads */
  private static ModBaker.Baked quads(Block block) {
    return block instanceof ModBlock ? ((ModBlock) block).cells().own() : ModelQuads.of(block);
  }

  private static boolean sameMaterial(Material a, Material b) {
    return a.emittance == b.emittance && a.specular == b.specular && a.roughness == b.roughness
      && a.metalness == b.metalness && a.ior == b.ior && a.refractive == b.refractive
      && a.subSurfaceScattering == b.subSurfaceScattering;
  }

  static void copyMaterial(Material from, Material to) {
    to.emittance = from.emittance;
    to.specular = from.specular;
    to.roughness = from.roughness;
    to.metalness = from.metalness;
    to.ior = from.ior;
    to.refractive = from.refractive;
    to.subSurfaceScattering = from.subSurfaceScattering;
  }
}
