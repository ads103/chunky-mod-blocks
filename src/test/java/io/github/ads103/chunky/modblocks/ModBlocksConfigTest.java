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
import se.llbit.json.Json;
import se.llbit.json.JsonArray;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonString;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ModBlocksConfigTest {
  @Test
  public void defaultsDetectMods() {
    ModBlocksConfig defaults = ModBlocksConfig.defaults();
    assertTrue(defaults.autoDetect());
    assertTrue(defaults.paths().isEmpty());
  }

  @Test
  public void roundTrip() {
    ModBlocksConfig config = new ModBlocksConfig(false, Arrays.asList("/a/mods", "C:\\games\\mods"));
    ModBlocksConfig read = ModBlocksConfig.fromJson(config.toJson());
    assertEquals(config, read);
    assertEquals(config.hashCode(), read.hashCode());
    assertFalse(read.autoDetect());
    assertEquals(Arrays.asList("/a/mods", "C:\\games\\mods"), read.paths());
  }

  @Test
  public void somethingThatIsNotAnObjectIsNoSettings() {
    assertNull(ModBlocksConfig.fromJson(null));
    assertNull(ModBlocksConfig.fromJson(Json.of("text")));
    assertNull(ModBlocksConfig.fromJson(new JsonArray()));
  }

  @Test
  public void missingFieldsGetDefaults() {
    ModBlocksConfig config = ModBlocksConfig.fromJson(new JsonObject());
    assertTrue(config.autoDetect());
    assertTrue(config.paths().isEmpty());
    assertTrue(config.light());
  }

  @Test
  public void lightCanBeTurnedOff() {
    ModBlocksConfig config = ModBlocksConfig.defaults().withLight(false);
    assertFalse(config.withAutoDetect(false).withPaths(Collections.singletonList("/x")).light());
    assertEquals(config, ModBlocksConfig.fromJson(config.toJson()));
    assertNotEquals(config, ModBlocksConfig.defaults());
  }

  @Test
  public void badPathsAreLeftOut() {
    JsonObject json = new JsonObject();
    JsonArray paths = new JsonArray();
    paths.add("/mods");
    paths.add("  ");
    paths.add("");
    paths.add(Json.of(42));
    paths.add("/mods"); // twice
    paths.add(new JsonString("/other"));
    json.add("paths", paths);
    assertEquals(Arrays.asList("/mods", "/other"), ModBlocksConfig.fromJson(json).paths());
  }

  @Test
  public void changesMakeNewObjects() {
    ModBlocksConfig a = ModBlocksConfig.defaults();
    ModBlocksConfig b = a.withAutoDetect(false).withPaths(Collections.singletonList("/x"));
    assertTrue(a.autoDetect());
    assertTrue(a.paths().isEmpty());
    assertFalse(b.autoDetect());
    assertEquals(Collections.singletonList("/x"), b.paths());
    assertNotEquals(a, b);
  }

  @Test(expected = UnsupportedOperationException.class)
  public void pathsCanNotBeChanged() {
    ModBlocksConfig.defaults().paths().add("/x");
  }
}
