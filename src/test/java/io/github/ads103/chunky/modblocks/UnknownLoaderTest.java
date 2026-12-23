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

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** Models whose shape is made by the code of a mod are drawn with what is in their files. */
public class UnknownLoaderTest {
  private static final int RED = 0xFFFF0000;
  private static final int BLUE = 0xFF0000FF;
  private static final String FRAME = "\"elements\":[" + TestPack.box(0, 0, 0, 16, 16, 16, "#frame") + "]";

  @Rule
  public TestPack pack = new TestPack();

  @Before
  public void textures() throws IOException {
    pack.texture("red", 1, RED);
    pack.texture("blue", 1, BLUE);
    pack.texture("overlay", 2, RED, 0, 0, 0);
  }

  private static ModBaker.Baked bake(String name) {
    return ModBaker.bake("t:test", new ModBlockStates.ModelRef(ResourceLocation.parse("t:block/" + name), 0, 0, false, 1));
  }

  /** The color of the first pixel of each quad. */
  private static int[] colors(ModBaker.Baked baked) {
    return baked.textures.stream().mapToInt(texture -> texture.getBitmap().getPixel(0, 0)).toArray();
  }

  private static int[] all(int color, int count) {
    int[] colors = new int[count];
    Arrays.fill(colors, color);
    return colors;
  }

  @Test
  public void modelsInTheFileAreDrawn() throws IOException {
    pack.model("part", "{\"textures\":{\"all\":\"t:block/blue\"},\"elements\":[" + TestPack.box(0, 0, 0, 4, 4, 4, "#all") + "]}");
    pack.model("a", "{\"loader\":\"some_mod:some_loader\",\"textures\":{\"all\":\"t:block/red\"},\"things\":[{\"deep\":{"
      + "\"model\":\"t:block/part\"}},{\"parent\":\"t:block/part\",\"elements\":[" + TestPack.box(8, 8, 8, 9, 9, 9, "#all")
      + "]}],\"number\":3}");
    ModBaker.Baked baked = bake("a");
    assertEquals(12, baked.quads.size());
    assertTrue("something can be missing", baked.approximated);
    assertFalse(baked.placeholder);
    org.junit.Assert.assertArrayEquals(all(BLUE, 12), colors(baked));
  }

  @Test
  public void aPartCanHaveTheTextureOfTheWholeModel() throws IOException {
    pack.model("part", "{\"elements\":[" + TestPack.box(0, 0, 0, 4, 4, 4, "#all") + "]}");
    pack.model("a", "{\"loader\":\"some_mod:some_loader\",\"textures\":{\"all\":\"t:block/red\"},\"inner\":\"t:block/part\"}");
    org.junit.Assert.assertArrayEquals(all(RED, 6), colors(bake("a")));
    // A part without textures is a template that the code of the mod fills in.
    pack.model("b", "{\"loader\":\"some_mod:some_loader\",\"textures\":{\"other\":\"t:block/red\"},\"inner\":\"t:block/part\"}");
    assertTrue(bake("b").placeholder);
  }

  @Test
  public void onlyOneOfTheModelsForTheSamePlaceIsDrawn() throws IOException {
    pack.model("straight", "{\"textures\":{\"all\":\"t:block/red\"},\"elements\":[" + TestPack.box(0, 8, 0, 16, 16, 16, "#all") + "]}");
    pack.model("corner", "{\"textures\":{\"all\":\"t:block/blue\"},\"elements\":[" + TestPack.box(0, 8, 0, 8, 16, 8, "#all") + "]}");
    pack.model("layer", "{\"textures\":{\"all\":\"t:block/overlay\"},\"elements\":[" + TestPack.box(0, 8, 0, 16, 16, 16, "#all") + "]}");
    pack.model("a", "{\"loader\":\"some_mod:table\",\"models\":{\"straight\":\"t:block/straight\",\"corner\":\"t:block/corner\"}}");
    org.junit.Assert.assertArrayEquals(all(RED, 6), colors(bake("a")));
    pack.model("b", "{\"loader\":\"some_mod:table\",\"base\":\"t:block/corner\",\"overlay\":\"t:block/layer\"}");
    assertEquals("something that one can see through is a layer on the other model", 12, bake("b").quads.size());
  }

  @Test
  public void aModelThatContainsItselfIsNoProblem() throws IOException {
    pack.model("a", "{\"loader\":\"some_mod:x\",\"m\":[\"t:block/a\",\"t:block/b\"],\"textures\":{\"all\":\"t:block/red\"}," + TestPack.CUBE + "}");
    pack.model("b", "{\"loader\":\"some_mod:x\",\"m\":\"t:block/a\"}");
    assertEquals(6, bake("a").quads.size());
    assertEquals(6, bake("b").quads.size());
  }

  @Test
  public void aCubeHasTheTextureThatSaysBestWhatItIs() throws IOException {
    pack.model("particle", "{\"loader\":\"some_mod:x\",\"textures\":{\"a\":\"t:block/red\",\"particle\":\"t:block/blue\"}}");
    pack.model("opaque", "{\"loader\":\"some_mod:x\",\"textures\":{\"a\":\"t:block/overlay\",\"b\":\"t:block/blue\"}}");
    pack.model("named", "{\"loader\":\"some_mod:x\",\"paint\":{\"with\":\"t:block/blue\"}}");
    pack.texture("machine/fine_pump_side", 1, BLUE);
    pack.model("fine_pump", "{\"loader\":\"some_mod:x\"}");
    for (String name : new String[] {"particle", "opaque", "named", "fine_pump"}) {
      ModBaker.Baked baked = bake(name);
      org.junit.Assert.assertArrayEquals(name, all(BLUE, 6), colors(baked));
      assertTrue(name, baked.placeholder && baked.fullOpaqueCube);
    }
    pack.model("something_else", "{\"loader\":\"some_mod:x\"}");
    assertSame(ModTextures.MISSING, bake("something_else").textures.get(0));
  }

  @Test
  public void aPartThatIsNotKnownDoesNotHideTheOthers() throws IOException {
    pack.model("core", "{\"textures\":{\"all\":\"t:block/red\"},\"elements\":[" + TestPack.box(4, 4, 4, 12, 12, 12, "#all") + "]}");
    pack.model("cable", "{\"loader\":\"some_mod:cable\"}");
    ModelCells cells = ModBaker.combine(Arrays.asList(bake("cable"), bake("core")), ModBaker.InnerSides.DRAWN);
    assertEquals(6, cells.own().quads.size());
    assertTrue(cells.own().approximated);
    assertEquals(6, ModBaker.combine(Arrays.asList(bake("cable")), ModBaker.InnerSides.DRAWN).own().quads.size());
  }

  @Test
  public void aTextureWithoutFileIsReplacedByTheOneForParticles() throws IOException {
    pack.model("a", "{\"textures\":{\"frame\":\"t:block/made_by_code\",\"particle\":\"t:block/blue\"}," + FRAME + "}");
    org.junit.Assert.assertArrayEquals(all(BLUE, 6), colors(bake("a")));
    pack.model("b", "{\"textures\":{\"frame\":\"t:block/made_by_code\"}," + FRAME + "}");
    assertSame(ModTextures.MISSING, bake("b").textures.get(0));
  }

  @Test
  public void aLayerWithoutTextureIsLeftOut() throws IOException {
    String layer = "," + TestPack.box(0, 0, 0, 16, 16, 16, "#all");
    pack.model("glow", "{\"textures\":{\"frame\":\"t:block/made_by_code\",\"all\":\"t:block/overlay\"},"
      + FRAME.substring(0, FRAME.length() - 1) + layer + "]}");
    ModBaker.Baked baked = bake("glow");
    org.junit.Assert.assertArrayEquals(all(RED, 6), colors(baked));
    assertTrue(baked.approximated);
    assertFalse("one can see through the holes", baked.fullOpaqueCube);
  }

  @Test
  public void aCubeIsSolidIfAllOfItsSidesAre() throws IOException {
    String halves = TestPack.box(0, 0, 0, 16, 16, 8, "#all") + "," + TestPack.box(0, 0, 8, 16, 16, 16, "#all");
    pack.model("halves", "{\"textures\":{\"all\":\"t:block/red\"},\"elements\":[" + halves + "]}");
    assertFalse("the sides are not covered by one surface", bake("halves").fullOpaqueCube);
    String shell = TestPack.box(0, 0, 0, 16, 16, 16, "#all").replace(",\"east\"", ",\"none\"") + ","
      + TestPack.box(15, 0, 0, 16, 16, 16, "#all");
    pack.model("shell", "{\"textures\":{\"all\":\"t:block/red\"},\"elements\":[" + shell + "]}");
    assertTrue(bake("shell").fullOpaqueCube);
    pack.model("open", "{\"textures\":{\"all\":\"t:block/red\"},\"elements\":["
      + shell.replace("15,0,0],\"to\":[16", "15,0,0],\"to\":[15.9") + "]}");
    assertFalse(bake("open").fullOpaqueCube);
  }

  @Test
  public void theInnerSidesOfGlassAreHidden() throws IOException {
    pack.texture("tinted", 1, 0x80FF0000);
    pack.model("tinted", "{\"textures\":{\"all\":\"t:block/tinted\"}," + TestPack.CUBE + "}");
    pack.model("holes", "{\"textures\":{\"all\":\"t:block/overlay\"}," + TestPack.CUBE + "}");
    assertEquals(6, looks("tinted", ModBaker.InnerSides.HIDDEN_IF_TRANSLUCENT));
    assertEquals("leaves", 0, looks("tinted", ModBaker.InnerSides.DRAWN));
    assertEquals(0, looks("holes", ModBaker.InnerSides.HIDDEN_IF_TRANSLUCENT));
    assertEquals("tagged as glass", 6, looks("holes", ModBaker.InnerSides.HIDDEN));
    assertNotSame(ModBaker.combine(Arrays.asList(bake("holes")), ModBaker.InnerSides.HIDDEN),
      ModBaker.combine(Arrays.asList(bake("holes")), ModBaker.InnerSides.DRAWN));
  }

  /** @return The number of sides that depend on the blocks next to it */
  private static int looks(String name, ModBaker.InnerSides innerSides) {
    return ModBaker.combine(Arrays.asList(bake(name)), innerSides).contextTextures().size();
  }
}
