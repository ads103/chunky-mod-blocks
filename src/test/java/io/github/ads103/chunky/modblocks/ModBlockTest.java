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
import se.llbit.chunky.model.Tint;
import se.llbit.chunky.resources.BitmapImage;
import se.llbit.chunky.resources.Texture;
import se.llbit.math.Quad;
import se.llbit.math.Ray;
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ModBlockTest {
  private static final int RED = 0xFFFF0000;
  private static final int GREEN = 0xFF00FF00;
  private static final int CLEAR = 0x00000000;

  private static Texture texture(int argb) {
    BitmapImage image = new BitmapImage(1, 1);
    image.setPixel(0, 0, argb);
    return new Texture(image);
  }

  /** Add a horizontal quad that faces up. */
  private static void add(ModBaker.Baked baked, double y, int argb) {
    baked.quads.add(new Quad(new Vector3(0, y, 1), new Vector3(1, y, 1), new Vector3(0, y, 0),
      new Vector4(0, 1, 0, 1)));
    baked.textures.add(texture(argb));
    baked.tints.add(Tint.NONE);
  }

  /** Look down at the model from the top of its cell. */
  private static Ray lookDown(ModBlock.Model model) {
    Ray ray = new Ray();
    ray.o.set(0.4, 1, 0.4);
    ray.d.set(0, -1, 0);
    assertTrue(model.intersect(ray, null));
    return ray;
  }

  @Test
  public void laterQuadInTheSamePlaneWins() {
    ModBaker.Baked baked = new ModBaker.Baked();
    add(baked, 0.5, RED);
    add(baked, 0.5, GREEN);
    Ray ray = lookDown(new ModBlock.Model(baked));
    assertEquals(0, ray.color.x, 0);
    assertEquals(1, ray.color.y, 0);
    assertEquals(0.5, ray.distance, 1e-9);
  }

  @Test
  public void transparentQuadDoesNotHideTheOneBelow() {
    ModBaker.Baked baked = new ModBaker.Baked();
    add(baked, 0.5, RED);
    add(baked, 0.5, CLEAR);
    assertEquals(1, lookDown(new ModBlock.Model(baked)).color.x, 0);
  }

  @Test
  public void nearerQuadWinsInAnyOrder() {
    for (boolean nearFirst : new boolean[] {true, false}) {
      ModBaker.Baked baked = new ModBaker.Baked();
      add(baked, nearFirst ? 0.75 : 0.25, nearFirst ? GREEN : RED);
      add(baked, nearFirst ? 0.25 : 0.75, nearFirst ? RED : GREEN);
      assertEquals(1, lookDown(new ModBlock.Model(baked)).color.y, 0);
    }
  }

  /** Renderers that only read the quads keep the first of two quads at the same distance. */
  @Test
  public void quadsAreExportedLastDrawnFirst() {
    ModBaker.Baked baked = new ModBaker.Baked();
    add(baked, 0.5, RED);
    add(baked, 0.5, GREEN);
    ModBlock.Model model = new ModBlock.Model(baked);
    for (int i = 0; i < 2; ++i) {
      assertSame(baked.quads.get(1 - i), model.getQuads()[i]);
      assertSame(baked.textures.get(1 - i), model.getTextures()[i]);
    }
  }
}
