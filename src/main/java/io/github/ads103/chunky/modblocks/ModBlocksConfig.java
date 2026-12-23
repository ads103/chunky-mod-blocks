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

import se.llbit.json.Json;
import se.llbit.json.JsonArray;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Where the plugin looks for mods, and how it draws them. This is stored as JSON in two places: with the scene (as
 * additional data of the scene, so it is saved in the scene file) and in the settings of Chunky as
 * the default for scenes that have no setting of their own.
 *
 * <pre>
 * "modBlocks": { "autoDetect": true, "paths": ["/home/me/mods", "/home/me/extra/mod.jar"], "light": true }
 * </pre>
 */
public final class ModBlocksConfig {
  /** Name of the entry in the additional data of a scene and in the Chunky settings. */
  public static final String KEY = "modBlocks";

  private final boolean autoDetect;
  private final List<String> paths;
  private final boolean light;

  public ModBlocksConfig(boolean autoDetect, List<String> paths) {
    this(autoDetect, paths, true);
  }

  public ModBlocksConfig(boolean autoDetect, List<String> paths, boolean light) {
    this.autoDetect = autoDetect;
    this.paths = Collections.unmodifiableList(new ArrayList<>(paths));
    this.light = light;
  }

  /** Find mods next to the world and use no other mods. */
  public static ModBlocksConfig defaults() {
    return new ModBlocksConfig(true, Collections.emptyList());
  }

  /**
   * Read a configuration. Values that are missing or malformed are ignored: a scene file written by
   * hand or by another version must not stop the scene from loading.
   *
   * @return The configuration or null if the value is not a configuration at all
   */
  public static ModBlocksConfig fromJson(JsonValue value) {
    if (value == null || !value.isObject()) {
      return null;
    }
    JsonObject object = value.object();
    boolean autoDetect = object.get("autoDetect").asBoolean(true);
    List<String> paths = new ArrayList<>();
    JsonValue array = object.get("paths");
    if (array.isArray()) {
      for (JsonValue path : array.array()) {
        String string = path.stringValue("");
        if (!string.trim().isEmpty() && !paths.contains(string)) {
          paths.add(string);
        }
      }
    }
    return new ModBlocksConfig(autoDetect, paths, object.get("light").asBoolean(true));
  }

  public JsonObject toJson() {
    JsonObject object = new JsonObject();
    object.add("autoDetect", Json.of(autoDetect));
    JsonArray array = new JsonArray();
    for (String path : paths) {
      array.add(path);
    }
    object.add("paths", array);
    object.add("light", Json.of(light));
    return object;
  }

  /** @return True if mods are looked for next to the world (in the folder of the game). */
  public boolean autoDetect() {
    return autoDetect;
  }

  /** @return Mod jars, directories of mod jars and resource-pack-like directories. */
  public List<String> paths() {
    return paths;
  }

  /** @return True if blocks give off as much light as they do in the world. */
  public boolean light() {
    return light;
  }

  public ModBlocksConfig withAutoDetect(boolean autoDetect) {
    return new ModBlocksConfig(autoDetect, paths, light);
  }

  public ModBlocksConfig withPaths(List<String> paths) {
    return new ModBlocksConfig(autoDetect, paths, light);
  }

  public ModBlocksConfig withLight(boolean light) {
    return new ModBlocksConfig(autoDetect, paths, light);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ModBlocksConfig)) {
      return false;
    }
    ModBlocksConfig other = (ModBlocksConfig) o;
    return autoDetect == other.autoDetect && light == other.light && paths.equals(other.paths);
  }

  @Override
  public int hashCode() {
    return Objects.hash(autoDetect, paths, light);
  }

  @Override
  public String toString() {
    return "ModBlocksConfig{autoDetect=" + autoDetect + ", paths=" + paths + ", light=" + light + "}";
  }
}
