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
import se.llbit.chunky.block.AbstractModelBlock;
import se.llbit.chunky.model.AABBModel;
import se.llbit.chunky.model.QuadModel;
import se.llbit.chunky.model.Tint;
import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.chunky.resources.BitmapImage;
import se.llbit.chunky.resources.Texture;
import se.llbit.math.AABB;
import se.llbit.math.Quad;
import se.llbit.math.Ray;
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;

import java.util.Arrays;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ModelQuadsTest {
  /** A texture on which each pixel has another color. */
  private static Texture texture(int blue) {
    return texture(blue, false);
  }

  private static Texture texture(int blue, boolean holes) {
    BitmapImage image = new BitmapImage(16, 16);
    for (int y = 0; y < 16; y++) {
      for (int x = 0; x < 16; x++) {
        int alpha = holes && (x * 7 + y * 3) % 5 == 0 ? 0 : 0xFF;
        image.setPixel(x, y, alpha << 24 | (x * 16 + 8) << 16 | (y * 16 + 8) << 8 | blue);
      }
    }
    return new Texture(image);
  }

  private static class Boxes extends AABBModel {
    final AABB[] boxes;
    final Texture[][] textures;
    final UVMapping[][] mapping;

    Boxes(Random random, int count) {
      boxes = new AABB[count];
      textures = new Texture[count][6];
      mapping = new UVMapping[count][6];
      UVMapping[] all = UVMapping.values();
      for (int i = 0; i < count; i++) {
        double[] p = random.doubles(6).toArray();
        boxes[i] = new AABB(p[0] * 0.5, 0.5 + p[1] * 0.5, p[2] * 0.5, 0.5 + p[3] * 0.5, p[4] * 0.5, 0.5 + p[5] * 0.5);
        for (int face = 0; face < 6; face++) {
          // AABBModel takes the distance from a box that has a hole there if it hit another box before.
          textures[i][face] = random.nextInt(8) == 0 && count == 1 ? null : texture(40 * i + face, count == 1);
          mapping[i][face] = random.nextInt(8) == 0 ? null : all[random.nextInt(all.length)];
        }
      }
    }

    @Override
    public AABB[] getBoxes() {
      return boxes;
    }

    @Override
    public Texture[][] getTextures() {
      return textures;
    }

    @Override
    public UVMapping[][] getUVMapping() {
      return mapping;
    }
  }

  private static AbstractModelBlock block(se.llbit.chunky.model.BlockModel blockModel) {
    return new AbstractModelBlock("t:block", texture(0)) {
      {
        model = blockModel;
      }
    };
  }

  /** A ray from the side of the cell to a place in the cell. */
  private static Ray ray(Random random, AbstractModelBlock block) {
    Ray ray = new Ray();
    double[] from = random.doubles(3).toArray();
    int axis = random.nextInt(3);
    from[axis] = random.nextInt(2);
    double[] to = random.doubles(3).toArray();
    ray.o.set(from[0], from[1], from[2]);
    ray.d.set(to[0] - from[0], to[1] - from[1], to[2] - from[2]);
    ray.d.normalize();
    ray.setCurrentMaterial(block);
    return ray;
  }

  @Test
  public void boxesLookTheSameAsQuads() {
    Random random = new Random(1);
    int hits = 0;
    for (int m = 0; m < 200; m++) {
      AbstractModelBlock block = block(new Boxes(random, 1 + m % 3));
      ModBlock.Model quads = new ModBlock.Model(ModelQuads.of(block));
      for (int i = 0; i < 200; i++) {
        long seed = random.nextLong();
        Ray a = ray(new Random(seed), block);
        Ray b = ray(new Random(seed), block);
        boolean hit = block.getModel().intersect(a, null);
        assertEquals(hit, quads.intersect(b, null));
        if (hit) {
          hits++;
          assertEquals(a.distance, b.distance, 1e-9);
          assertEquals("red " + a.getNormal(), a.color.x, b.color.x, 0);
          assertEquals("green " + a.getNormal(), a.color.y, b.color.y, 0);
          assertEquals("blue " + a.getNormal(), a.color.z, b.color.z, 0);
          assertEquals(1, a.getNormal().dot(b.getNormal()), 1e-9);
        }
      }
    }
    assertTrue("" + hits, hits > 10000);
  }

  @Test
  public void theFirstQuadOfChunkyStaysOnTop() {
    Quad quad = new Quad(new Vector3(0, 0.5, 1), new Vector3(1, 0.5, 1), new Vector3(0, 0.5, 0), new Vector4(0, 1, 0, 1));
    Texture first = texture(1);
    Texture second = texture(2);
    AbstractModelBlock block = block(new QuadModel() {
      @Override
      public Quad[] getQuads() {
        return new Quad[] {quad, quad};
      }

      @Override
      public Texture[] getTextures() {
        return new Texture[] {first, second};
      }
    });
    ModBaker.Baked quads = ModelQuads.of(block);
    assertEquals(Arrays.asList(second, first), quads.textures);
    assertEquals(Arrays.asList(Tint.NONE, Tint.NONE), quads.tints);
  }

  @Test
  public void blocksThatDoMoreThanToDrawAModelAreLeftOut() {
    assertNotNull(ModelQuads.of(block(new Boxes(new Random(1), 1))));
    assertNull(ModelQuads.of(block(new Boxes(new Random(1), 1) {
      @Override
      public boolean intersect(Ray ray, Scene scene) {
        return false;
      }
    })));
    assertNull(ModelQuads.of(new AbstractModelBlock("t:block", texture(0)) {
      @Override
      public boolean intersect(Ray ray, Scene scene) {
        return false;
      }
    }));
  }
}
