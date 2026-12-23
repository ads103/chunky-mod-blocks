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
import se.llbit.math.Transform;
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;

import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ModelCellsTest {
  private static final Texture TEXTURE = new Texture(new BitmapImage(1, 1));

  /** Add the six sides of a box (in blocks). */
  static void box(ModBaker.Baked baked, double x0, double y0, double z0, double x1, double y1, double z1) {
    side(baked, x1, y0, z0, x0, y0, z0, x1, y1, z0); // north
    side(baked, x0, y0, z1, x1, y0, z1, x0, y1, z1); // south
    side(baked, x0, y0, z0, x0, y0, z1, x0, y1, z0); // west
    side(baked, x1, y0, z1, x1, y0, z0, x1, y1, z1); // east
    side(baked, x0, y1, z1, x1, y1, z1, x0, y1, z0); // up
    side(baked, x0, y0, z0, x1, y0, z0, x0, y0, z1); // down
  }

  private static void side(ModBaker.Baked baked, double... p) {
    baked.add(new Quad(new Vector3(p[0], p[1], p[2]), new Vector3(p[3], p[4], p[5]), new Vector3(p[6], p[7], p[8]),
      new Vector4(0, 1, 0, 1)), TEXTURE, Tint.NONE);
  }

  private static ModelCells.Offset at(int x, int y, int z) {
    return new ModelCells.Offset(x, y, z);
  }

  @Test
  public void aBlockThatFillsItsCellStaysAsItIs() {
    ModBaker.Baked baked = new ModBaker.Baked();
    box(baked, 0, 0, 0, 1, 1, 1);
    ModelCells cells = ModelCells.split(baked);
    assertSame(baked, cells.own());
    assertTrue(cells.outside().isEmpty());
  }

  @Test
  public void aTallBoxIsInTwoCells() {
    ModBaker.Baked baked = new ModBaker.Baked();
    box(baked, 0.25, 0, 0.25, 0.75, 1.5, 0.75);
    ModelCells cells = ModelCells.split(baked);
    assertEquals("the top is not in the cell of the block", 5, cells.own().quads.size());
    assertEquals(Set.of(at(0, 1, 0)), cells.outside().keySet());
    ModBaker.Baked above = cells.outside().get(at(0, 1, 0));
    assertEquals("the bottom is not in the cell above", 5, above.quads.size());
    Quad top = above.quads.get(4);
    assertEquals(1, top.n.y, 1e-9);
    assertEquals(0.5, top.o.y, 1e-9);
    assertEquals(-1, above.quads.get(0).o.y, 1e-9);
  }

  @Test
  public void aLayerJustOutsideOfTheBlockIsDrawnOnTheBlock() {
    ModBaker.Baked baked = new ModBaker.Baked();
    double gap = 0.01 / 16;
    box(baked, -gap, -gap, -gap, 1 + gap, 1 + gap, 1 + gap); // drawn before the block and still in front of it
    box(baked, 0, 0, 0, 1, 1, 1);
    ModelCells cells = ModelCells.split(baked);
    assertTrue(cells.outside().isEmpty());
    assertEquals(12, cells.own().quads.size());
    for (int i = 0; i < 6; i++) {
      assertSame("first the block", baked.quads.get(6 + i), cells.own().quads.get(i));
      Quad layer = cells.own().quads.get(6 + i);
      Vector3 n = layer.n;
      double onSide = n.x + n.y + n.z > 0 ? 1 : 0;
      assertEquals(onSide, Math.abs(n.dot(layer.o)), 1e-12);
    }
  }

  @Test
  public void theLayerThatIsFartherOutIsOnTop() {
    ModBaker.Baked baked = new ModBaker.Baked();
    side(baked, 0, 1.008, 1, 1, 1.008, 1, 0, 1.008, 0);
    side(baked, 0, 1.002, 1, 1, 1.002, 1, 0, 1.002, 0.5);
    ModBaker.Baked own = ModelCells.split(baked).own();
    assertEquals(2, own.quads.size());
    assertEquals(-0.5, own.quads.get(0).yv.z, 1e-9);
    assertEquals(-1, own.quads.get(1).yv.z, 1e-9);
  }

  @Test
  public void aSideBetweenTwoOtherCellsIsInOnlyOneOfThem() {
    for (boolean up : new boolean[] {true, false}) {
      ModBaker.Baked baked = new ModBaker.Baked();
      if (up) {
        side(baked, 0, 2, 1, 1, 2, 1, 0, 2, 0);
      } else {
        side(baked, 0, 2, 0, 1, 2, 0, 0, 2, 1);
      }
      ModelCells cells = ModelCells.split(baked);
      assertEquals("behind the side", Set.of(at(0, up ? 1 : 2, 0)), cells.outside().keySet());
      assertTrue(cells.own().quads.isEmpty());
    }
  }

  @Test
  public void aSideOnTheBorderOfTheBlockBelongsToTheBlock() {
    ModBaker.Baked baked = new ModBaker.Baked();
    side(baked, 0, 1, 1, 1, 1, 1, 0, 1, 0);
    side(baked, 0, 1, 0, 1, 1, 0, 0, 1, 1); // seen from below
    side(baked, 0, 1.5, 1, 1, 1.5, 1, 0, 1.5, 0); // so that it is split at all
    ModelCells cells = ModelCells.split(baked);
    assertEquals(2, cells.own().quads.size());
    assertEquals(1, cells.outside().get(at(0, 1, 0)).quads.size());
  }

  /** The bounds of a turned square are in the cells at the corners, but the square is not. */
  @Test
  public void aTurnedSideIsOnlyInTheCellsThatItReaches() {
    Quad flat = new Quad(new Vector3(-0.2, 0.5, 1.2), new Vector3(1.2, 0.5, 1.2), new Vector3(-0.2, 0.5, -0.2),
      new Vector4(0, 1, 0, 1));
    ModBaker.Baked baked = new ModBaker.Baked();
    baked.add(new Quad(flat, Transform.NONE.rotateY(Math.PI / 4)), TEXTURE, Tint.NONE);
    ModelCells cells = ModelCells.split(baked);
    assertEquals(Set.of(at(1, 0, 0), at(-1, 0, 0), at(0, 0, 1), at(0, 0, -1)), cells.outside().keySet());
    assertEquals(1, cells.own().quads.size());
  }

  /** Together, the parts have the same area as the quad if each is cut at the border of its cell. */
  @Test
  public void aLargeBoxIsInAllCellsAroundTheBlock() {
    ModBaker.Baked baked = new ModBaker.Baked();
    box(baked, -0.5, -0.5, -0.5, 1.5, 1.5, 1.5);
    ModelCells cells = ModelCells.split(baked);
    assertEquals(26, cells.outside().size());
    assertTrue("nothing is left in the cell", cells.own().quads.isEmpty());
    assertEquals(3, cells.outside().get(at(1, 1, 1)).quads.size());
    assertEquals(2, cells.outside().get(at(1, 1, 0)).quads.size());
    assertEquals(1, cells.outside().get(at(1, 0, 0)).quads.size());
  }

  @Test
  public void aTextureIsRepeatedWhereItEnds() {
    BitmapImage image = new BitmapImage(4, 4);
    for (int i = 0; i < 16; i++) {
      image.setPixel(i % 4, i / 4, 0xFF000000 | (i * 16 + 8) << 16);
    }
    Texture texture = new Texture(image);
    ModBaker.Baked baked = new ModBaker.Baked();
    // One and a half times the texture along x (backwards), and from half a texture before to its end along z.
    baked.add(new Quad(new Vector3(0, 0.5, 1), new Vector3(1, 0.5, 1), new Vector3(0, 0.5, 0),
      new Vector4(1.5, 0, -0.5, 1)), texture, Tint.NONE);
    ModelCells cells = ModelCells.split(baked);
    assertEquals(4, cells.own().quads.size());
    for (Quad quad : cells.own().quads) {
      for (double value : new double[] {quad.uv.x, quad.uv.x + quad.uv.y, quad.uv.z, quad.uv.z + quad.uv.w}) {
        assertTrue("" + value, value >= 0 && value <= 1);
      }
    }
    for (int x = 0; x < 12; x++) {
      for (int z = 0; z < 12; z++) {
        se.llbit.math.Ray ray = new se.llbit.math.Ray();
        ray.o.set((x + 0.5) / 12, 1, (z + 0.5) / 12);
        ray.d.set(0, -1, 0);
        assertTrue(cells.model().intersect(ray, null));
        double u = 1.5 - 1.5 * (x + 0.5) / 12;
        double v = -0.5 + 1.5 * (1 - (z + 0.5) / 12);
        float[] expected = texture.getColor(u - Math.floor(u), v - Math.floor(v));
        assertEquals(x + " " + z, expected[0], ray.color.x, 0);
      }
    }
  }

  @Test
  public void aTextureThatEndsATinyBitTooSoonIsNotCut() {
    ModBaker.Baked baked = new ModBaker.Baked();
    baked.add(new Quad(new Vector3(0, 0.5, 1), new Vector3(1, 0.5, 1), new Vector3(0, 0.5, 0),
      new Vector4(-0.0001, 1.0001, 0, 1)), TEXTURE, Tint.NONE);
    ModBaker.Baked own = ModelCells.split(baked).own();
    assertEquals(1, own.quads.size());
    assertEquals(0, own.quads.get(0).uv.x, 0);
    assertEquals(1, own.quads.get(0).uv.y, 0);
  }
}
