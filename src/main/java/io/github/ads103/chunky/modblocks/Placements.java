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

import se.llbit.chunky.block.Block;
import se.llbit.chunky.chunk.BlockPalette;
import se.llbit.chunky.entity.Entity;
import se.llbit.json.JsonValue;
import se.llbit.math.Octree;
import se.llbit.math.Vector3;
import se.llbit.math.Vector3i;
import se.llbit.math.primitive.Primitive;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * Remembers where the blocks are that depend on their surroundings, and finishes them when all blocks of a
 * scene are in place. Only then it is known what is next to a block.
 */
final class Placements {
  /** A block of the scene. The position is the one in the world, or in the octree. */
  record Placed(ModBlock block, int x, int y, int z) {
  }

  private final Overhang overhang;
  private List<Placed> placed = new ArrayList<>();

  Placements(ModBlockProvider provider) {
    this.overhang = new Overhang(provider);
  }

  Overhang overhang() {
    return overhang;
  }

  synchronized void add(ModBlock block, Vector3 position) {
    placed.add(new Placed(block, (int) Math.round(position.x), (int) Math.round(position.y),
      (int) Math.round(position.z)));
  }

  /**
   * An entity that draws nothing. Chunky calls it when all blocks are in place, and at least one is needed
   * for that.
   */
  Entity trigger(Vector3 position) {
    return new Trigger(position, this);
  }

  private static final class Trigger extends Entity {
    private final Placements placements;

    Trigger(Vector3 position, Placements placements) {
      super(position);
      this.placements = placements;
    }

    @Override
    public Collection<Primitive> primitives(Vector3 offset) {
      return Collections.emptyList();
    }

    @Override
    public void loadDataFromOctree(Octree octree, BlockPalette palette, Vector3i origin) {
      placements.finish(octree, palette, origin);
    }

    @Override
    public JsonValue toJson() {
      // Not saved. What was made is saved as blocks.
      return null;
    }
  }

  /** Finish the blocks that were added. */
  synchronized void finish(Octree octree, BlockPalette palette, Vector3i origin) {
    if (placed.isEmpty()) {
      return;
    }
    List<Placed> blocks = new ArrayList<>(placed.size());
    int size = 1 << octree.getDepth();
    for (Placed block : placed) {
      int x = block.x - origin.x;
      int y = block.y - origin.y;
      int z = block.z - origin.z;
      if (x < 0 || y < 0 || z < 0 || x >= size || y >= size || z >= size) {
        continue;
      }
      Block there = octree.getBlock(x, y, z, palette);
      if (there != block.block && !(there instanceof ModBlock && ((ModBlock) there).isSignWithText(block.block))) {
        // Each scene has its own blocks, so this one is left over from loading that was interrupted. Or it is
        // completely enclosed.
        continue;
      }
      blocks.add(new Placed((ModBlock) there, x, y, z));
    }
    placed = new ArrayList<>();
    blocks = Looks.place(blocks, octree, palette, origin);
    overhang.place(blocks, octree, palette);
  }
}
