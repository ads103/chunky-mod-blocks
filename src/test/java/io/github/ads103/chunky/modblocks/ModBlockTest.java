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
import java.util.Random;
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

  /** Chunky does this with all blocks that give off light. */
  @Test
  public void facesOfLightSourcesCanBeSampled() {
    ModBaker.Baked quads = new ModBaker.Baked();
    add(quads, 0.5, RED);
    for (ModBaker.Baked baked : new ModBaker.Baked[] {new ModBaker.Baked(), quads}) {
      ModBlock block = new ModBlock("t:lamp", ModelCells.split(baked), "", null, null);
      Random random = new Random(1);
      Vector3 location = new Vector3();
      int face = random.nextInt(block.faceCount());
      block.sample(face, location, random);
      assertEquals(0.5, location.y, 1e-9);
      assertEquals(baked.quads.size(), block.surfaceArea(face), 1e-9);
    }
  }

  /** Models with many quads look for the one that is hit in another way. It has to be the same one. */
  @Test
  public void theRightOneOfManyQuadsIsHit() {
    Random random = new Random(3);
    for (int count : new int[] {1, 5, 40, QuadBoxes.MIN_QUADS, 300}) {
      ModBaker.Baked baked = new ModBaker.Baked();
      for (int i = 0; i < count; i++) {
        Texture texture = texture(random.nextInt(4) == 0 ? CLEAR : 0xFF000000 | random.nextInt(0x1000000));
        if (i > 0 && random.nextInt(4) == 0) {
          baked.add(baked.quads.get(random.nextInt(i)), texture, Tint.NONE); // another layer
          continue;
        }
        Vector3 origin = new Vector3(random.nextDouble(), random.nextDouble(), random.nextDouble());
        Vector3 a = new Vector3(random.nextGaussian(), random.nextGaussian(), random.nextInt(3) == 0 ? 0 : random.nextGaussian());
        Vector3 b = new Vector3();
        b.cross(a, new Vector3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()));
        a.scale(0.3);
        b.scale(0.2);
        a.add(origin);
        b.add(origin);
        baked.add(new Quad(origin, a, b, new Vector4(0, 1, 0, 1)), texture, Tint.NONE);
      }
      ModBlock.Model model = new ModBlock.Model(baked);
      int hits = 0;
      for (int r = 0; r < 4000; r++) {
        Ray ray = new Ray();
        ray.setDefault();
        ray.o.set(random.nextDouble(), random.nextDouble(), random.nextDouble());
        ray.d.set(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
        if (r % 5 == 0) {
          ray.d.set(r % 3 - 1, (r / 3) % 3 - 1, (r / 9) % 3 == 0 && r % 3 == 1 && (r / 3) % 3 == 1 ? 1 : (r / 9) % 3 - 1);
        }
        if (ray.d.lengthSquared() == 0) {
          continue;
        }
        ray.d.normalize();
        Ray expected = new Ray(ray);
        int nearest = -1;
        double[] distance = new double[count];
        for (int i = 0; i < count; i++) {
          expected.t = Double.POSITIVE_INFINITY;
          boolean isHit = model.getQuads()[i].intersect(expected) && model.getTextures()[i].getColor(0.5, 0.5)[3] > 0;
          distance[i] = isHit ? expected.tNext : Double.POSITIVE_INFINITY;
          if (isHit && (nearest < 0 || distance[i] < distance[nearest] - 1e-9)) {
            nearest = i;
          }
        }
        Vector3 end = new Vector3(ray.o);
        if (nearest >= 0) {
          end.scaleAdd(distance[nearest], ray.d);
        }
        boolean isInside = Math.min(end.x, Math.min(end.y, end.z)) >= 0 && Math.max(end.x, Math.max(end.y, end.z)) <= 1;
        boolean isHit = model.intersect(ray, null);
        assertEquals(count + " quads, ray " + r, nearest >= 0 && isInside, isHit);
        if (isHit) {
          hits++;
          assertEquals(distance[nearest], ray.distance, 1e-8);
          assertEquals(model.getTextures()[nearest].getColor(0.5, 0.5)[1], ray.color.y, 0);
          assertEquals(model.getQuads()[nearest].n.x, ray.getNormal().x, 0);
        }
      }
      assertTrue(count == 1 || hits > 20);
    }
  }
}
