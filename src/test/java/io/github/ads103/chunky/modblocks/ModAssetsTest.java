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
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ModAssetsTest {
  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  @After
  public void clean() {
    ModAssets.configure(Collections.emptyList(), Collections.emptyList());
  }

  private static byte[] bytes(String s) {
    return s.getBytes(StandardCharsets.UTF_8);
  }

  private File jar(String name, String... pathAndContent) throws IOException {
    File file = new File(folder.getRoot(), name);
    try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
      for (int i = 0; i < pathAndContent.length; i += 2) {
        zip.putNextEntry(new ZipEntry(pathAndContent[i]));
        zip.write(bytes(pathAndContent[i + 1]));
        zip.closeEntry();
      }
    }
    return file;
  }

  private File dir(String name, String... pathAndContent) throws IOException {
    File root = new File(folder.getRoot(), name);
    for (int i = 0; i < pathAndContent.length; i += 2) {
      File file = new File(root, pathAndContent[i]);
      file.getParentFile().mkdirs();
      Files.write(file.toPath(), bytes(pathAndContent[i + 1]));
    }
    root.mkdirs();
    return root;
  }

  private static String read(String path) {
    byte[] data = ModAssets.read(path);
    return data == null ? null : new String(data, StandardCharsets.UTF_8);
  }

  @Test
  public void pathsThatLeaveTheAssetsAreRefused() {
    assertTrue(ModAssets.isSafe("assets/ae2/models/block/x.json"));
    assertFalse(ModAssets.isSafe(""));
    assertFalse(ModAssets.isSafe("/etc/passwd"));
    assertFalse(ModAssets.isSafe("../x"));
    assertFalse(ModAssets.isSafe(".."));
    assertFalse(ModAssets.isSafe("assets/../../x"));
    assertFalse(ModAssets.isSafe("assets/x/.."));
    assertFalse(ModAssets.isSafe("assets\\x"));
    assertFalse(ModAssets.isSafe("assets/x\0y"));
    ModAssets.configure(Collections.emptyList(), Collections.emptyList());
    assertNull(ModAssets.read("assets/../../etc/passwd"));
  }

  @Test
  public void readsFromJarsAndDirectories() throws IOException {
    File mods = folder.newFolder("mods");
    File jar = new File(mods, "a.jar");
    try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(jar))) {
      zip.putNextEntry(new ZipEntry("assets/fromjar/models/block/m.json"));
      zip.write(bytes("jar"));
      zip.closeEntry();
    }
    File pack = dir("kubejs", "assets/fromdir/models/block/m.json", "dir");
    // a folder of jars, and a directory that is a pack
    ModAssets.configure(Arrays.asList(mods, pack), Collections.emptyList());
    assertEquals("jar", read("assets/fromjar/models/block/m.json"));
    assertEquals("dir", read("assets/fromdir/models/block/m.json"));
    assertNull(read("assets/fromdir/models/block/missing.json"));
    assertNull(read("assets/nobody/models/block/m.json"));
    assertTrue(ModAssets.hasNamespace("fromjar"));
    assertTrue(ModAssets.hasNamespace("fromdir"));
    assertFalse(ModAssets.hasNamespace("nobody"));
    assertEquals(2, ModAssets.sourceCount());
  }

  @Test
  public void theSourceWithMostFilesOfANamespaceWins() throws IOException {
    File small = jar("small.jar", "assets/ns/models/block/m.json", "small");
    File big = jar("big.jar", "assets/ns/models/block/m.json", "big", "assets/ns/models/block/n.json", "n",
      "assets/ns/textures/block/t.png", "t");
    ModAssets.configure(Arrays.asList(small, big), Collections.emptyList());
    assertEquals("big", read("assets/ns/models/block/m.json"));
    // the other source is still used for what only it has
    ModAssets.configure(Arrays.asList(big, small), Collections.emptyList());
    assertEquals("big", read("assets/ns/models/block/m.json"));
  }

  @Test
  public void reconfiguringForgetsTheOldSources() throws IOException {
    File a = jar("a.jar", "assets/aaa/x.json", "a");
    File b = jar("b.jar", "assets/bbb/x.json", "b");
    ModAssets.configure(Collections.singletonList(a), Collections.emptyList());
    assertEquals("a", read("assets/aaa/x.json"));
    ModAssets.configure(Collections.singletonList(b), Collections.emptyList());
    assertNull(read("assets/aaa/x.json"));
    assertEquals("b", read("assets/bbb/x.json"));
    assertArrayEquals(new String[] {"bbb"}, ModAssets.namespaces().toArray(new String[0]));
  }

  @Test
  public void aSourceThatIsNotThereOrNotAZipIsSkipped() throws IOException {
    File text = new File(folder.getRoot(), "notes.jar");
    Files.write(text.toPath(), bytes("this is not a zip"));
    File good = jar("good.jar", "assets/ns/x.json", "ok");
    ModAssets.configure(Arrays.asList(new File(folder.getRoot(), "missing"), text, good), Collections.emptyList());
    assertEquals("ok", read("assets/ns/x.json"));
  }

  @Test
  public void modsAreFoundNextToTheSavesFolder() throws IOException {
    File game = folder.newFolder("game");
    File world = new File(game, "saves/World");
    world.mkdirs();
    File mods = new File(game, "mods");
    mods.mkdirs();
    dir("game/kubejs", "assets/k/x.json", "k");
    dir("game/dynamic-resource-pack-cache/b_pack", "assets/b/x.json", "b");
    dir("game/dynamic-resource-pack-cache/a_pack", "assets/a/x.json", "a");
    new File(game, "dynamic-resource-pack-cache/no_assets").mkdirs();
    List<File> roots = ModAssets.detectRoots(world);
    assertEquals(Arrays.asList(mods, new File(game, "kubejs"),
      new File(game, "dynamic-resource-pack-cache/a_pack"), new File(game, "dynamic-resource-pack-cache/b_pack")), roots);
  }

  @Test
  public void aWorldOutsideOfASavesFolderHasNoMods() throws IOException {
    File world = folder.newFolder("somewhere", "World");
    assertTrue(ModAssets.detectRoots(world).isEmpty());
  }

  @Test
  public void kubeJsWithoutAssetsIsNotASource() throws IOException {
    File game = folder.newFolder("game2");
    new File(game, "saves/World").mkdirs();
    new File(game, "kubejs/server_scripts").mkdirs();
    assertTrue(ModAssets.detectRoots(new File(game, "saves/World")).isEmpty());
  }
}
