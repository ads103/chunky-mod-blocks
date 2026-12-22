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
import org.junit.Test;
import se.llbit.chunky.PersistentSettings;
import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.json.Json;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ModContextTest {
  private final Scene scene = new Scene();
  private final ModContext context = new ModContext(() -> scene, Collections::emptyList);

  @After
  public void clean() {
    System.clearProperty(ModContext.PATHS_PROPERTY);
    PersistentSettings.settings.removeSetting(ModBlocksConfig.KEY);
  }

  @Test
  public void withoutAnySettingsTheModsAreDetected() {
    ModContext.Effective effective = context.preview(scene);
    assertEquals(ModContext.Origin.BUILT_IN, effective.origin);
    assertTrue(effective.config.autoDetect());
    assertTrue(effective.roots.isEmpty());
  }

  @Test
  public void theScenesOwnSettingsWin() {
    PersistentSettings.settings.set(ModBlocksConfig.KEY, new ModBlocksConfig(true, Collections.singletonList("/default")).toJson());
    context.saveToScene(scene, new ModBlocksConfig(false, Arrays.asList("/one", "/two")));
    ModContext.Effective effective = context.preview(scene);
    assertEquals(ModContext.Origin.SCENE, effective.origin);
    assertFalse(effective.config.autoDetect());
    assertEquals(Arrays.asList(new File("/one"), new File("/two")), effective.roots);
  }

  @Test
  public void theDefaultSettingsAreUsedForScenesWithoutSettings() {
    PersistentSettings.settings.set(ModBlocksConfig.KEY, new ModBlocksConfig(true, Collections.singletonList("/default")).toJson());
    ModContext.Effective effective = context.preview(scene);
    assertEquals(ModContext.Origin.DEFAULT_SETTINGS, effective.origin);
    assertEquals(Collections.singletonList(new File("/default")), effective.roots);
  }

  @Test
  public void settingsThatAreNotAnObjectAreIgnored() {
    scene.setAdditionalData(ModBlocksConfig.KEY, Json.of("nonsense"));
    PersistentSettings.settings.set(ModBlocksConfig.KEY, Json.of(3));
    assertEquals(ModContext.Origin.BUILT_IN, context.preview(scene).origin);
  }

  @Test
  public void pathsFromTheCommandLineAreAlwaysAdded() {
    System.setProperty(ModContext.PATHS_PROPERTY, "/x" + File.pathSeparator + " " + File.pathSeparator + "/y");
    context.saveToScene(scene, new ModBlocksConfig(false, Collections.singletonList("/one")));
    assertEquals(Arrays.asList(new File("/one"), new File("/x"), new File("/y")), context.preview(scene).roots);
    // and also without any settings
    scene.setAdditionalData(ModBlocksConfig.KEY, Json.of("none"));
    assertEquals(Arrays.asList(new File("/x"), new File("/y")), context.preview(scene).roots);
  }

  @Test
  public void aPathIsNotAddedTwice() {
    System.setProperty(ModContext.PATHS_PROPERTY, "/one");
    context.saveToScene(scene, new ModBlocksConfig(false, Collections.singletonList("/one")));
    assertEquals(Collections.singletonList(new File("/one")), context.preview(scene).roots);
  }

  @Test
  public void savingToTheSceneReplacesTheValueWithANewObject() {
    context.saveToScene(scene, ModBlocksConfig.defaults());
    Object first = scene.getAdditionalData(ModBlocksConfig.KEY);
    context.saveToScene(scene, ModBlocksConfig.defaults());
    // Chunky's scene copies share the object, the safe way to change it is to replace the value
    assertFalse(first == scene.getAdditionalData(ModBlocksConfig.KEY));
  }
}
