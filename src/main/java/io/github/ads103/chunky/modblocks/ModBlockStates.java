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

import se.llbit.json.JsonMember;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Block state files (<code>assets/&lt;namespace&gt;/blockstates/&lt;block&gt;.json</code>): they
 * say which model (and rotation) is used for which state of a block.
 */
public final class ModBlockStates {
  private static final Map<ResourceLocation, Optional<Definition>> cache = new ConcurrentHashMap<>();

  private ModBlockStates() {
  }

  public static void reset() {
    cache.clear();
  }

  /**
   * @param block Name of the block, for example {@code ae2:controller}
   * @return The block state definition of the block or null if the block has none
   */
  public static Definition get(ResourceLocation block) {
    Optional<Definition> cached = cache.get(block);
    if (cached == null) {
      Definition definition = null;
      byte[] data = ModAssets.read(block.assetPath("blockstates", ".json"));
      if (data != null) {
        JsonObject json = ModModels.parse(data, "block state " + block);
        if (json != null) {
          definition = parse(json);
        }
      }
      cached = Optional.ofNullable(definition);
      cache.putIfAbsent(block, cached);
    }
    return cached.orElse(null);
  }

  /** A model with the rotation the block state asks for. */
  public static final class ModelRef {
    public final ResourceLocation model;
    /** Rotation around the x axis in degrees (0, 90, 180 or 270). */
    public final int x;
    /** Rotation around the y axis in degrees (0, 90, 180 or 270). */
    public final int y;
    public final boolean uvlock;
    public final int weight;

    public ModelRef(ResourceLocation model, int x, int y, boolean uvlock, int weight) {
      this.model = model;
      this.x = x;
      this.y = y;
      this.uvlock = uvlock;
      this.weight = weight;
    }

    @Override
    public String toString() {
      return model + (x != 0 ? " x" + x : "") + (y != 0 ? " y" + y : "") + (uvlock ? " uvlock" : "");
    }
  }

  private static final class Variant {
    final Map<String, String> conditions;
    final List<ModelRef> options;

    Variant(Map<String, String> conditions, List<ModelRef> options) {
      this.conditions = conditions;
      this.options = options;
    }
  }

  private static final class Part {
    final JsonObject when;
    final List<ModelRef> options;

    Part(JsonObject when, List<ModelRef> options) {
      this.when = when;
      this.options = options;
    }
  }

  /** What a block state file defines. */
  public static final class Definition {
    private final List<Variant> variants = new ArrayList<>();
    private final List<Part> parts = new ArrayList<>();
    private AthenaModel athena = null;

    /** @return The model that is used instead of the others, or null */
    AthenaModel athena() {
      return athena;
    }

    /**
     * Select the models for a block state.
     *
     * @param properties Properties of the block state, for example {@code facing -> north}
     * @return The models to draw (one for a block state with variants, any number for multipart)
     */
    public List<ModelRef> select(Map<String, String> properties) {
      if (!variants.isEmpty()) {
        for (Variant variant : variants) {
          if (matches(variant.conditions, properties)) {
            return Collections.singletonList(pick(variant.options));
          }
        }
        // The state has properties the file does not know (the mod changed since the world was
        // saved). The game would use the default state, which is the first variant.
        return Collections.singletonList(pick(variants.get(0).options));
      }
      List<ModelRef> selected = new ArrayList<>();
      for (Part part : parts) {
        if (part.when == null || matches(part.when, properties)) {
          selected.add(pick(part.options));
        }
      }
      return selected;
    }

    public boolean isEmpty() {
      return variants.isEmpty() && parts.isEmpty() && athena == null;
    }
  }

  /** The game picks randomly between weighted models, Chunky has one model per block state. */
  private static ModelRef pick(List<ModelRef> options) {
    ModelRef best = options.get(0);
    for (ModelRef option : options) {
      if (option.weight > best.weight) {
        best = option;
      }
    }
    return best;
  }

  static Definition parse(JsonObject json) {
    Definition definition = new Definition();
    JsonValue variants = json.get("variants");
    if (variants.isObject()) {
      for (JsonMember member : variants.object()) {
        List<ModelRef> options = parseModels(member.value);
        if (!options.isEmpty()) {
          definition.variants.add(new Variant(parseConditions(member.name), options));
        }
      }
    }
    JsonValue multipart = json.get("multipart");
    if (multipart.isArray()) {
      for (JsonValue value : multipart.array()) {
        if (!value.isObject()) {
          continue;
        }
        List<ModelRef> options = parseModels(value.object().get("apply"));
        if (!options.isEmpty()) {
          JsonValue when = value.object().get("when");
          definition.parts.add(new Part(when.isObject() ? when.object() : null, options));
        }
      }
    }
    definition.athena = AthenaModel.parse(json);
    return definition;
  }

  private static List<ModelRef> parseModels(JsonValue value) {
    List<ModelRef> models = new ArrayList<>();
    if (value.isArray()) {
      for (JsonValue element : value.array()) {
        ModelRef model = parseModel(element);
        if (model != null) {
          models.add(model);
        }
      }
    } else {
      ModelRef model = parseModel(value);
      if (model != null) {
        models.add(model);
      }
    }
    return models;
  }

  private static ModelRef parseModel(JsonValue value) {
    if (!value.isObject()) {
      return null;
    }
    JsonObject object = value.object();
    String model = object.get("model").asString("");
    if (model.isEmpty()) {
      return null;
    }
    return new ModelRef(ResourceLocation.parse(model),
      Math.floorMod(object.get("x").asInt(0), 360),
      Math.floorMod(object.get("y").asInt(0), 360),
      object.get("uvlock").asBoolean(false),
      object.get("weight").asInt(1));
  }

  /** Parse the key of a variant: {@code facing=north,half=top}, or "" for any state. */
  static Map<String, String> parseConditions(String key) {
    Map<String, String> conditions = new LinkedHashMap<>();
    if (key.isEmpty() || key.equals("normal")) {
      return conditions;
    }
    for (String pair : key.split(",")) {
      int equals = pair.indexOf('=');
      if (equals > 0) {
        conditions.put(pair.substring(0, equals).trim(), pair.substring(equals + 1).trim());
      }
    }
    return conditions;
  }

  static boolean matches(Map<String, String> conditions, Map<String, String> properties) {
    for (Map.Entry<String, String> condition : conditions.entrySet()) {
      if (!condition.getValue().equals(properties.get(condition.getKey()))) {
        return false;
      }
    }
    return true;
  }

  /**
   * Check a {@code when} clause of a multipart block state: either {@code {"OR": [...]}},
   * {@code {"AND": [...]}} or a list of properties that must all match. A property can accept
   * more than one value ({@code "north|east"}) and can be negated ({@code "!north"}).
   */
  static boolean matches(JsonObject when, Map<String, String> properties) {
    if (when.size() == 1) {
      JsonMember only = when.get(0);
      if (only.name.equals("OR") && only.value.isArray()) {
        for (JsonValue condition : only.value.array()) {
          if (condition.isObject() && matches(condition.object(), properties)) {
            return true;
          }
        }
        return false;
      }
      if (only.name.equals("AND") && only.value.isArray()) {
        for (JsonValue condition : only.value.array()) {
          if (!condition.isObject() || !matches(condition.object(), properties)) {
            return false;
          }
        }
        return true;
      }
    }
    for (JsonMember condition : when) {
      String actual = properties.get(condition.name);
      if (actual == null) {
        return false;
      }
      String expected = condition.value.asString("");
      if (expected.isEmpty()) {
        // booleans and numbers
        expected = condition.value.toCompactString();
      }
      boolean negated = expected.startsWith("!");
      if (negated) {
        expected = expected.substring(1);
      }
      boolean found = false;
      for (String option : expected.split("\\|")) {
        if (option.equals(actual)) {
          found = true;
          break;
        }
      }
      if (found == negated) {
        return false;
      }
    }
    return true;
  }
}
