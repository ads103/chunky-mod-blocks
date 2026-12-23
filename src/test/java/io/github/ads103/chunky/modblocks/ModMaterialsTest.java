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
import se.llbit.chunky.block.Block;
import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.chunky.world.MaterialStore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ModMaterialsTest {
  private static Block block(String name) {
    return new ModBlock(name, ModelCells.split(new ModBaker.Baked()), "", null, null);
  }

  @Test
  public void settingsOfTheSceneAreUsedForAllStatesOfABlock() {
    Block one = block("materials:lamp");
    Block two = block("materials:lamp");
    Block other = block("materials:other");
    ModMaterials.register(one);
    ModMaterials.register(two);
    ModMaterials.register(other);
    assertTrue(ModMaterials.names().contains("materials:lamp"));
    assertEquals(2, MaterialStore.collections.get("materials:lamp").size());

    Scene scene = new Scene();
    scene.setEmittance("materials:lamp", 0.5f);
    scene.importMaterials();
    assertEquals(0.5f, one.emittance, 0);
    assertEquals(0.5f, two.emittance, 0);
    assertEquals(0, other.emittance, 0);
  }

  @Test
  public void theListOfTheMaterialsTabHearsAboutNewNames() {
    int[] calls = {0};
    ModMaterials.onNewName(() -> calls[0]++);
    try {
      ModMaterials.register(block("materials:new"));
      ModMaterials.register(block("materials:new"));
      assertEquals(1, calls[0]);
      ModMaterials.register(block("materials:new_too"));
      assertEquals(2, calls[0]);
    } finally {
      ModMaterials.onNewName(() -> {
      });
    }
  }

  @Test
  public void blocksThatChunkyKnowsAreLeftToIt() {
    MaterialStore.blockIds.add("materials:known");
    ModMaterials.register(block("materials:known"));
    assertFalse(MaterialStore.collections.containsKey("materials:known"));
  }
}
