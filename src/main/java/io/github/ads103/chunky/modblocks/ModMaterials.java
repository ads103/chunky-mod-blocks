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
import se.llbit.chunky.world.MaterialStore;

import java.lang.ref.WeakReference;
import java.util.AbstractCollection;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Makes the material settings of Chunky (the Materials tab, and the materials in a scene file) work for the
 * blocks of mods. Chunky only applies them to the names in {@link MaterialStore}, and the blocks of mods are
 * not known before they are found in a world.
 */
public final class ModMaterials {
  private static final Set<String> names = ConcurrentHashMap.newKeySet();
  private static volatile Runnable onNewName = () -> {
  };

  private ModMaterials() {
  }

  /**
   * Make the settings work for a block of the scene. Chunky goes through the collections when it applies the
   * settings, and it holds the lock of the scene while it does. So this must only be called with that lock.
   */
  static void register(Block block) {
    Collection<Block> blocks = MaterialStore.collections.get(block.name);
    if (blocks == null) {
      if (MaterialStore.blockIds.contains(block.name)) {
        return;
      }
      blocks = new Blocks();
      MaterialStore.collections.put(block.name, blocks);
      names.add(block.name);
      onNewName.run();
    }
    if (blocks instanceof Blocks) {
      blocks.add(block);
    }
  }

  /**
   * @param listener Called for every new name, by the thread that loads the scene. This happens for blocks that are loaded
   *     from a world and for those of a saved scene, Chunky only tells its tabs about the first case.
   */
  public static void onNewName(Runnable listener) {
    onNewName = listener;
  }

  /** @return The names of the blocks that have material settings because of this plugin */
  public static Set<String> names() {
    return names;
  }

  /**
   * All blocks with one name, in the scenes that are in memory. This does not keep the blocks of old scenes
   * in memory, except for the last one: the Materials tab shows the settings of a block of the collection.
   */
  private static final class Blocks extends AbstractCollection<Block> {
    private final List<WeakReference<Block>> blocks = new ArrayList<>();
    private int cleanUpAt = 64;
    private Block last;

    @Override
    public synchronized boolean add(Block block) {
      if (blocks.size() >= cleanUpAt) {
        blocks.removeIf(reference -> reference.get() == null);
        cleanUpAt = Math.max(64, 2 * blocks.size());
      }
      blocks.add(new WeakReference<>(block));
      last = block;
      return true;
    }

    private synchronized List<Block> alive() {
      List<Block> alive = new ArrayList<>(blocks.size());
      for (WeakReference<Block> reference : blocks) {
        Block block = reference.get();
        if (block != null) {
          alive.add(block);
        }
      }
      return alive;
    }

    @Override
    public Iterator<Block> iterator() {
      return alive().iterator();
    }

    @Override
    public int size() {
      return alive().size();
    }
  }
}
