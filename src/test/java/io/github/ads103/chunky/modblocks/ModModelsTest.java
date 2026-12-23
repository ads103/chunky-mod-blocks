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

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import se.llbit.json.JsonObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ModModelsTest {
  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  private static byte[] bytes(String s) {
    return s.getBytes(StandardCharsets.UTF_8);
  }

  private static String text(byte[] b) {
    return new String(b, StandardCharsets.UTF_8);
  }

  // JSON that the game reads but Chunky's parser does not

  @Test
  public void cleanJsonNeedsNoCleaning() {
    assertNull(ModModels.stripCommentsAndBom(bytes("{\"a\":1}")));
    assertNull(ModModels.stripCommentsAndBom(bytes("{\"a\":1}\n\n")));
    // slashes and braces inside strings are not comments or the end of the value
    assertNull(ModModels.stripCommentsAndBom(bytes("{\"url\":\"http://x/*y*/ }{\"}")));
  }

  @Test
  public void aByteOrderMarkIsRemoved() {
    assertEquals("{\"a\":1}", text(ModModels.stripCommentsAndBom(bytes("\uFEFF{\"a\":1}"))));
  }

  @Test
  public void commentsAreRemoved() {
    String cleaned = text(ModModels.stripCommentsAndBom(bytes("{\"a\":1, // one\n \"b\":2 /* two */, \"c\":3}")));
    JsonObject o = ModModels.parse(bytes(cleaned), "test");
    assertEquals(1, o.get("a").asInt(0));
    assertEquals(2, o.get("b").asInt(0));
    assertEquals(3, o.get("c").asInt(0));
  }

  @Test
  public void whatFollowsTheFirstValueIsDropped() {
    // The game reads one value and stops, and some mods ship files with stray characters at the end.
    assertEquals("{\"a\":1}", text(ModModels.stripCommentsAndBom(bytes("{\"a\":1}\ns"))));
    assertEquals("{\"a\":1}", text(ModModels.stripCommentsAndBom(bytes("{\"a\":1}}"))));
    assertEquals("{\"a\":\"}{\",\"b\":[1,{\"c\":2}]}",
      text(ModModels.stripCommentsAndBom(bytes("{\"a\":\"}{\",\"b\":[1,{\"c\":2}]} extra"))));
  }

  @Test
  public void parseReadsWhatTheGameReads() {
    assertEquals(1, ModModels.parse(bytes("\uFEFF{\"a\":1}"), "bom").get("a").asInt(0));
    assertEquals(1, ModModels.parse(bytes("{\"a\":1}\nr"), "garbage").get("a").asInt(0));
    assertEquals(1, ModModels.parse(bytes("// header\n{\"a\":1}"), "comment").get("a").asInt(0));
  }

  @Test
  public void parseGivesNullForWhatIsNoModel() {
    assertNull(ModModels.parse(bytes("{\"a\":"), "truncated"));
    assertNull(ModModels.parse(bytes("[1,2]"), "array"));
    assertNull(ModModels.parse(bytes(""), "empty"));
  }

  // resolving models

  private void write(String path, String content) throws IOException {
    File file = new File(folder.getRoot(), path);
    file.getParentFile().mkdirs();
    Files.write(file.toPath(), bytes(content));
  }

  @Before
  public void configure() {
    ModAssets.configure(Collections.singletonList(folder.getRoot()), Collections.emptyList());
  }

  @After
  public void clean() {
    ModAssets.configure(Collections.emptyList(), Collections.emptyList());
  }

  private ModelData model(String name) {
    return ModModels.get(ResourceLocation.parse(name));
  }

  @Test
  public void aChildInheritsElementsAndOverridesTextures() throws IOException {
    write("assets/t/models/block/parent.json", "{\"textures\":{\"all\":\"t:block/a\",\"x\":\"t:block/x\"},"
      + "\"elements\":[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#all\"}}}]}");
    write("assets/t/models/block/child.json", "{\"parent\":\"t:block/parent\",\"textures\":{\"all\":\"t:block/b\"}}");
    ModelData child = model("t:block/child");
    assertNotNull(child);
    assertTrue(child.hasGeometry());
    assertEquals("t:block/b", child.resolveTexture("#all"));
    assertEquals("t:block/x", child.resolveTexture("#x"));
    assertEquals("t:block/a", model("t:block/parent").resolveTexture("#all"));
  }

  @Test
  public void textureVariablesFollowChainsAndWorkWithoutTheHash() throws IOException {
    write("assets/t/models/block/vars.json", "{\"textures\":{\"first\":\"#second\",\"second\":\"#third\","
      + "\"third\":\"t:block/real\",\"loop1\":\"#loop2\",\"loop2\":\"#loop1\"}}");
    ModelData m = model("t:block/vars");
    assertEquals("t:block/real", m.resolveTexture("#first"));
    // the game also takes the name of a variable without the # (its own heavy core model does)
    assertEquals("t:block/real", m.resolveTexture("first"));
    assertEquals("t:block/real", m.resolveTexture("third"));
    // a texture that is not a variable is a texture
    assertEquals("t:block/direct", m.resolveTexture("t:block/direct"));
    assertNull(m.resolveTexture("#unknown"));
    assertNull(m.resolveTexture("#loop1"));
  }

  @Test
  public void builtinParentsAndLoaderDefaultsAreNotModels() throws IOException {
    write("assets/t/models/block/entity.json", "{\"parent\":\"minecraft:builtin/entity\",\"textures\":{\"particle\":\"t:block/p\"}}");
    write("assets/t/models/block/generated.json", "{\"parent\":\"minecraft:builtin/generated\"}");
    write("assets/t/models/block/default_parent.json", "{\"parent\":\"neoforge:block/default\","
      + "\"elements\":[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#p\"}}}],\"textures\":{\"p\":\"t:block/p\"}}");
    assertTrue(model("t:block/entity").builtinEntity);
    assertFalse(model("t:block/generated").builtinEntity);
    assertTrue(model("t:block/default_parent").hasGeometry());
  }

  @Test
  public void missingAndCyclicModelsDoNotHang() throws IOException {
    write("assets/t/models/block/a.json", "{\"parent\":\"t:block/b\"}");
    write("assets/t/models/block/b.json", "{\"parent\":\"t:block/a\"}");
    assertNull(model("t:block/does_not_exist"));
    model("t:block/a"); // must return
  }

  @Test
  public void unsupportedLoadersAreRemembered() throws IOException {
    write("assets/t/models/block/obj.json", "{\"loader\":\"other:shape\",\"model\":\"t:models/x\"}");
    assertEquals("other:shape", model("t:block/obj").unsupportedLoader);
  }

  private static final String CUBE_ELEMENT = "{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#tex\"}}}";

  @Test
  public void aCompositeModelHasOnlyItsChildrenAndTheySeeOnlyTheirOwnTextures() throws IOException {
    // What NeoForge's CompositeModel does: each child is baked as a model of its own.
    write("assets/t/models/block/part.json", "{\"elements\":[" + CUBE_ELEMENT + "]}");
    write("assets/t/models/block/comp.json", "{\"loader\":\"neoforge:composite\","
      + "\"textures\":{\"tex\":\"t:block/root\",\"particle\":\"t:block/p\"},\"elements\":[" + CUBE_ELEMENT + "],"
      + "\"children\":{\"a\":{\"parent\":\"t:block/part\",\"textures\":{\"tex\":\"t:block/own\"}},"
      + "\"b\":{\"parent\":\"t:block/part\"}}}");
    ModelData comp = model("t:block/comp");
    assertTrue("the elements of the composite model itself are not used", comp.elements.isEmpty());
    assertEquals(2, comp.children.size());
    assertEquals("t:block/own", comp.children.get(0).model().resolveTexture("#tex"));
    assertNull("a child does not see the texture variables of the composite model",
      comp.children.get(1).model().resolveTexture("#tex"));
    assertEquals("t:block/p", comp.resolveTexture("#particle"));
    assertTrue(comp.hasGeometry());
  }

  @Test
  public void separateTransformsUseTheBaseModel() throws IOException {
    write("assets/t/models/block/sep.json", "{\"loader\":\"neoforge:separate_transforms\","
      + "\"textures\":{\"tex\":\"t:block/root\"},"
      + "\"base\":{\"textures\":{\"tex\":\"t:block/b\"},\"elements\":[" + CUBE_ELEMENT + "]},"
      + "\"perspectives\":{\"gui\":{\"elements\":[" + CUBE_ELEMENT + "]}}}");
    ModelData sep = model("t:block/sep");
    assertTrue(sep.elements.isEmpty());
    assertEquals(1, sep.children.size());
    assertEquals("t:block/b", sep.children.get(0).model().resolveTexture("#tex"));
  }

  @Test
  public void aModelThatInheritsACompositeModelIgnoresItsOwnElements() throws IOException {
    write("assets/t/models/block/part.json", "{\"textures\":{\"tex\":\"t:block/x\"},\"elements\":[" + CUBE_ELEMENT + "]}");
    write("assets/t/models/block/comp.json", "{\"loader\":\"neoforge:composite\",\"children\":{\"a\":{\"parent\":\"t:block/part\"}}}");
    write("assets/t/models/block/heir.json", "{\"parent\":\"t:block/comp\",\"textures\":{\"particle\":\"t:block/p\"},"
      + "\"elements\":[" + CUBE_ELEMENT + "]}");
    ModelData heir = model("t:block/heir");
    assertEquals(1, heir.children.size());
    assertTrue(heir.elements.isEmpty());
  }

  @Test
  public void aLoaderOfItsOwnReplacesTheLoaderOfTheParent() throws IOException {
    write("assets/t/models/block/part.json", "{\"textures\":{\"tex\":\"t:block/x\"},\"elements\":[" + CUBE_ELEMENT + "]}");
    write("assets/t/models/block/comp.json", "{\"loader\":\"neoforge:composite\",\"children\":{\"a\":{\"parent\":\"t:block/part\"}}}");
    write("assets/t/models/block/plain.json", "{\"parent\":\"t:block/comp\",\"loader\":\"neoforge:elements\","
      + "\"textures\":{\"tex\":\"t:block/y\"},\"elements\":[" + CUBE_ELEMENT + "]}");
    write("assets/t/models/block/nothing.json", "{\"parent\":\"t:block/comp\",\"loader\":\"neoforge:empty\"}");
    ModelData plain = model("t:block/plain");
    assertTrue(plain.children.isEmpty());
    assertEquals(1, plain.elements.size());
    ModelData nothing = model("t:block/nothing");
    assertTrue(nothing.children.isEmpty());
    assertTrue(nothing.empty);
    assertFalse(nothing.hasGeometry());
  }

  @Test
  public void modelsOfOtherNamespacesAreFound() throws IOException {
    write("assets/other/models/block/m.json", "{\"elements\":[]}");
    assertNotNull(model("other:block/m"));
    assertArrayEquals(new String[] {"other"}, ModAssets.namespaces().toArray(new String[0]));
  }
}
