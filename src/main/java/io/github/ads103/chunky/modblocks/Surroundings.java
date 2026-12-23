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

/** Where a block is in the world and what is around it. Offsets are relative to the block. */
interface Surroundings {
  /** @return The block there, the block itself for 0, 0, 0 */
  WorldBlock at(int x, int y, int z);

  /** @return True if the block there hides the side of the block next to it */
  boolean hides(int x, int y, int z);

  /** @return The position of the block in the world: x, y, z */
  int[] position();
}
