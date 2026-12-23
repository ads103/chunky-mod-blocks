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

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntIntMutablePair;
import se.llbit.chunky.block.Block;
import se.llbit.chunky.block.minecraft.Air;
import se.llbit.chunky.chunk.BlockPalette;
import se.llbit.log.Log;
import se.llbit.math.Octree;
import se.llbit.math.Vector3i;
import se.llbit.nbt.CompoundTag;
import se.llbit.nbt.StringTag;
import se.llbit.nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Gives the blocks of a scene the textures that fit to what is around them, see {@link ContextTexture}.
 *
 * <p>A block that does not look like it does when it stands alone is replaced by one that has the numbers
 * of what its faces show in its tag. The tag is saved with the scene, so the blocks look the same when the
 * scene is opened again.
 */
final class Looks {
  /** The entry with the numbers in the tag of a block. */
  static final String TAG = "modBlocksLooks";

  /**
   * How many blocks are made for one scene at most. One takes about a kilobyte, this is only here so that a
   * strange world can't use up the memory.
   */
  private static final int MAX_BLOCKS = 100_000;

  private record Look(ModBlock block, String numbers) {
  }

  private Looks() {
  }

  /**
   * @param blocks With positions in the octree
   * @return The blocks that are there now
   */
  static List<Placements.Placed> place(List<Placements.Placed> blocks, Octree octree, BlockPalette palette,
      Vector3i origin) {
    // First find out what all blocks look like, then change them, so that no block is changed while others
    // still look at it.
    OctreeSurroundings around = new OctreeSurroundings(octree, palette, origin);
    Map<Look, Integer> made = new HashMap<>();
    List<Placements.Placed> result = new ArrayList<>(blocks.size());
    int[] types = new int[blocks.size()];
    int skipped = 0;
    for (int i = 0; i < types.length; i++) {
      Placements.Placed placed = blocks.get(i);
      types[i] = -1;
      List<ContextTexture> textures = placed.block().cells().contextTextures();
      if (!textures.isEmpty()) {
        around.moveTo(placed.x(), placed.y(), placed.z());
        String numbers = numbers(textures, around);
        if (numbers != null) {
          Look look = new Look(placed.block(), numbers);
          Integer type = made.get(look);
          if (type == null && made.size() < MAX_BLOCKS) {
            type = make(look, palette);
            made.put(look, type);
          }
          if (type == null) {
            skipped++;
          } else if (palette.get(type) instanceof ModBlock) {
            types[i] = type;
            placed = new Placements.Placed((ModBlock) palette.get(type), placed.x(), placed.y(), placed.z());
          }
        }
      }
      result.add(placed);
    }
    for (int i = 0; i < types.length; i++) {
      if (types[i] >= 0) {
        Placements.Placed placed = blocks.get(i);
        octree.set(types[i], placed.x(), placed.y(), placed.z());
      }
    }
    if (skipped > 0) {
      Log.warnf("Mod blocks: too many different blocks with connected textures, %d of them look like they "
        + "stand alone", skipped);
    }
    return result;
  }

  /** @return null if the block looks like it does when it stands alone */
  private static String numbers(List<ContextTexture> textures, Surroundings around) {
    StringBuilder numbers = new StringBuilder();
    boolean alone = true;
    for (ContextTexture texture : textures) {
      int look = texture.look(around);
      alone &= look == 0;
      numbers.append(numbers.length() == 0 ? "" : ",").append(look);
    }
    return alone ? null : numbers.toString();
  }

  private static int make(Look look, BlockPalette palette) {
    CompoundTag tag = new CompoundTag();
    Overhang.addEntries(tag, look.block.tag());
    tag.add(TAG, new StringTag(look.numbers));
    int type = palette.put(tag);
    // The light of the block may have been found out while the chunks were loaded.
    Overhang.copyMaterial(look.block, palette.get(type));
    return type;
  }

  /** @return What the faces of a block show, null if the block looks like it does when it stands alone */
  static int[] read(Tag tag) {
    String value = tag.get(TAG).stringValue("");
    if (value.isEmpty()) {
      return null;
    }
    String[] parts = value.split(",");
    int[] numbers = new int[parts.length];
    try {
      for (int i = 0; i < parts.length; i++) {
        numbers[i] = Integer.parseInt(parts[i]);
      }
    } catch (NumberFormatException e) {
      return null;
    }
    return numbers;
  }

  private static final class OctreeSurroundings implements Surroundings {
    private final Octree octree;
    private final BlockPalette palette;
    private final Vector3i origin;
    private final int size;
    private final IntIntMutablePair node = new IntIntMutablePair(0, 0);
    private final Int2ObjectMap<WorldBlock> known = new Int2ObjectOpenHashMap<>();
    private int x;
    private int y;
    private int z;

    OctreeSurroundings(Octree octree, BlockPalette palette, Vector3i origin) {
      this.octree = octree;
      this.palette = palette;
      this.origin = origin;
      this.size = 1 << octree.getDepth();
      known.put(Octree.ANY_TYPE, WorldBlock.HIDDEN);
    }

    void moveTo(int x, int y, int z) {
      this.x = x;
      this.y = y;
      this.z = z;
    }

    private int type(int dx, int dy, int dz) {
      int px = x + dx;
      int py = y + dy;
      int pz = z + dz;
      if (px < 0 || py < 0 || pz < 0 || px >= size || py >= size || pz >= size) {
        return palette.airId;
      }
      octree.getImplementation().getWithLevel(node, px, py, pz);
      return node.leftInt();
    }

    @Override
    public WorldBlock at(int dx, int dy, int dz) {
      int type = type(dx, dy, dz);
      WorldBlock block = known.get(type);
      if (block == null) {
        Block there = palette.get(type);
        block = there instanceof Air ? WorldBlock.AIR
          : WorldBlock.of(palette.getBlockSpec(type).getTag(), there.name);
        known.put(type, block);
      }
      return block;
    }

    @Override
    public boolean hides(int dx, int dy, int dz) {
      int type = type(dx, dy, dz);
      return type == Octree.ANY_TYPE || palette.get(type).opaque;
    }

    @Override
    public int[] position() {
      return new int[] {x + origin.x, y + origin.y, z + origin.z};
    }
  }
}
