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

import se.llbit.json.JsonArray;
import se.llbit.json.JsonMember;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonParser;
import se.llbit.json.JsonValue;
import se.llbit.log.Log;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads block models from model JSON files (<code>assets/&lt;namespace&gt;/models/...</code>) of
 * mods and resource packs, including their parents.
 *
 * <p>The model loaders of NeoForge are supported: those that combine other models (composite, separate
 * transforms, empty) and the one for OBJ files. The shape of models with other loaders is made by the code of a
 * mod. Of those, what is in their files is loaded: normal elements, and other models that they contain or name.
 */
public final class ModModels {
  private static final int MAX_PARENT_DEPTH = 16;

  private static final Set<String> ELEMENT_LOADERS = new HashSet<>(Arrays.asList(
    "", "minecraft:elements", "neoforge:elements", "forge:elements"));
  private static final Set<String> COMPOSITE_LOADERS = new HashSet<>(Arrays.asList(
    "neoforge:composite", "forge:composite"));
  private static final Set<String> SEPARATE_TRANSFORM_LOADERS = new HashSet<>(Arrays.asList(
    "neoforge:separate_transforms", "forge:separate_transforms"));
  private static final Set<String> EMPTY_LOADERS = new HashSet<>(Arrays.asList(
    "neoforge:empty", "forge:empty"));
  private static final Set<String> OBJ_LOADERS = new HashSet<>(Arrays.asList(
    "neoforge:obj", "forge:obj", "porting_lib:obj"));

  /** What a model file has for other purposes than its shape. */
  private static final Set<String> NOT_PARTS = new HashSet<>(Arrays.asList(
    "loader", "parent", "textures", "elements", "display", "groups", "overrides", "transform", "visibility"));

  private static final Map<ResourceLocation, Optional<ModelData>> models = new ConcurrentHashMap<>();
  private static final Set<String> warned = ConcurrentHashMap.newKeySet();
  /** The models that are being loaded by this thread, to find loops. */
  private static final ThreadLocal<Set<ResourceLocation>> resolving = ThreadLocal.withInitial(HashSet::new);

  private ModModels() {
  }

  public static void reset() {
    models.clear();
    warned.clear();
  }

  /**
   * @param location Model name, for example {@code ae2:block/controller/controller_block_online}
   * @return The model with its parents applied, or null if there is no such model
   */
  public static ModelData get(ResourceLocation location) {
    return resolve(location, 0);
  }

  /**
   * Only the resolved models are cached, not the JSON they were made from: a modpack has more
   * models than fit in memory as JSON trees.
   */
  private static ModelData resolve(ResourceLocation location, int depth) {
    Optional<ModelData> cached = models.get(location);
    if (cached != null) {
      return cached.orElse(null);
    }
    if (depth > MAX_PARENT_DEPTH) {
      warnOnce("Model " + location + " has too many parents (or its parents form a loop)");
      return null;
    }
    if (!resolving.get().add(location)) {
      return null; // it contains itself
    }
    ModelData model = null;
    try {
      byte[] data = ModAssets.read(location.assetPath("models", ".json"));
      if (data != null) {
        JsonObject object = parse(data, location.toString());
        if (object != null) {
          model = fromJson(location, object, depth);
        }
      }
    } finally {
      resolving.get().remove(location);
    }
    models.putIfAbsent(location, Optional.ofNullable(model));
    return model;
  }

  static JsonObject parse(byte[] data, String description) {
    try {
      return parseObject(data, description);
    } catch (IOException | JsonParser.SyntaxError | RuntimeException e) {
      // The game's reader skips a byte order mark and ignores whatever follows the first JSON
      // value, Chunky's parser does neither. Comments are not accepted by the game, but a file
      // with comments is clearly meant to be read, so they are dropped too. Try again without those.
      byte[] cleaned = stripCommentsAndBom(data);
      if (cleaned != null) {
        try {
          return parseObject(cleaned, description);
        } catch (IOException | JsonParser.SyntaxError | RuntimeException ignored) {
          // report the original error below
        }
      }
      warnOnce("Could not parse " + description + ": " + e.getMessage());
    }
    return null;
  }

  private static JsonObject parseObject(byte[] data, String description)
      throws IOException, JsonParser.SyntaxError {
    try (JsonParser parser = new JsonParser(new ByteArrayInputStream(data))) {
      JsonValue value = parser.parse();
      if (value.isObject()) {
        return value.object();
      }
      warnOnce("Ignoring " + description + ": not a JSON object");
      return null;
    }
  }

  /**
   * Remove a byte order mark, {@code //} and {@code /* *}{@code /} comments (outside of strings) and
   * everything after the first complete JSON object or array.
   *
   * @return The cleaned data or null if there was nothing to remove
   */
  static byte[] stripCommentsAndBom(byte[] data) {
    String text = new String(data, java.nio.charset.StandardCharsets.UTF_8);
    StringBuilder out = new StringBuilder(text.length());
    boolean changed = false;
    int i = 0;
    if (text.startsWith("\uFEFF")) {
      i = 1;
      changed = true;
    }
    boolean inString = false;
    int depth = 0;
    for (; i < text.length(); i++) {
      char c = text.charAt(i);
      if (inString) {
        out.append(c);
        if (c == '\\' && i + 1 < text.length()) {
          out.append(text.charAt(++i));
        } else if (c == '"') {
          inString = false;
        }
      } else if (c == '{' || c == '[') {
        depth++;
        out.append(c);
      } else if (c == '}' || c == ']') {
        out.append(c);
        if (--depth == 0) {
          // The game's reader stops after the first value (some files have stray characters here).
          if (!text.substring(i + 1).trim().isEmpty()) {
            changed = true;
          }
          break;
        }
      } else if (c == '"') {
        inString = true;
        out.append(c);
      } else if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '/') {
        changed = true;
        while (i < text.length() && text.charAt(i) != '\n') {
          i++;
        }
        out.append('\n');
      } else if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '*') {
        changed = true;
        int end = text.indexOf("*/", i + 2);
        i = end < 0 ? text.length() : end + 1;
        out.append(' ');
      } else {
        out.append(c);
      }
    }
    return changed ? out.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8) : null;
  }

  static ModelData fromJson(ResourceLocation location, JsonObject object, int depth) {
    ModelData data = new ModelData(location);
    JsonValue loaderName = object.get("loader").isUnknown() ? object.get("porting_lib:loader") : object.get("loader");
    String loader = loaderName.isObject() ? loaderName.object().get("id").asString("") : loaderName.asString("");

    String parent = object.get("parent").asString("");
    if (!parent.isEmpty()) {
      ResourceLocation parentLocation = ResourceLocation.parse(parent);
      if (parentLocation.path.startsWith("builtin/")) {
        data.builtinEntity = parentLocation.path.equals("builtin/entity");
      } else if (isLoaderDefault(parentLocation)) {
        // NeoForge registers these in code. They only define how items are held.
      } else {
        ModelData parentData = resolve(parentLocation, depth + 1);
        if (parentData == null) {
          warnOnce("Model " + location + ": parent " + parentLocation + " not found");
        } else {
          inherit(data, parentData);
        }
      }
    }

    if (!loader.isEmpty()) {
      // A loader of its own replaces what the parent's loader makes.
      data.children.clear();
      data.mesh = null;
      data.customGeometry = false;
      data.empty = false;
      data.unsupportedLoader = null;
      data.otherTextures.clear();
    }

    JsonValue textures = object.get("textures");
    if (textures.isObject()) {
      for (JsonMember texture : textures.object()) {
        String name = texture.value.isObject()
          ? texture.value.object().get("sprite").asString("")
          : texture.value.asString("");
        if (!name.isEmpty()) {
          data.textures.put(texture.name, name);
        }
      }
    }

    JsonValue elements = object.get("elements");
    if (elements.isArray()) {
      // The elements of a model replace the elements of its parent.
      data.elements.clear();
      for (JsonValue element : elements.array()) {
        if (element.isObject()) {
          ModelData.Element parsed = parseElement(element.object(), location);
          if (parsed != null) {
            data.elements.add(parsed);
          }
        }
      }
    }

    if (!object.get("transform").isUnknown()) {
      data.transform = Matrix.fromJson(object.get("transform"));
    }
    for (JsonMember part : object.get("visibility").object()) {
      data.visibility.put(part.name, part.value.asBoolean(true));
    }

    String renderType = object.get("render_type").asString("");
    if (!renderType.isEmpty()) {
      data.renderType = renderType;
    }

    // The loaders that combine models. NeoForge draws only what they combine: the elements of the
    // model itself and of its parents are not used, and each child is a model of its own that only
    // sees its own texture variables (the textures of the composite model are for its particle).
    if (OBJ_LOADERS.contains(loader) || isMesh(object.get("model"))) {
      data.customGeometry = true;
      data.mesh = readMesh(object, OBJ_LOADERS.contains(loader));
    } else if (COMPOSITE_LOADERS.contains(loader)) {
      data.customGeometry = true;
      JsonValue children = object.get("children");
      if (children.isObject()) {
        for (JsonMember child : children.object()) {
          ModelData childData = fromJsonOrLocation(location, child.value, depth + 1);
          if (childData != null) {
            data.children.add(new ModelData.Part(child.name, childData));
          }
        }
      }
    } else if (SEPARATE_TRANSFORM_LOADERS.contains(loader)) {
      // The base model is used for blocks, the other models are for items.
      data.customGeometry = true;
      ModelData base = fromJsonOrLocation(location, object.get("base"), depth + 1);
      if (base != null) {
        data.children.add(new ModelData.Part("base", base));
      }
    } else if (EMPTY_LOADERS.contains(loader)) {
      data.customGeometry = true;
      data.empty = true;
    } else if (loader.equals("fusion:model")) {
      // Normal elements. What is special is that textures can go on in the blocks next to this one.
      readConnections(data, object.get("connections"));
    }
    if (!isKnown(loader)) {
      data.unsupportedLoader = loader;
      findParts(data, object, depth, true);
    }
    if (data.customGeometry) {
      data.elements.clear();
    }
    return data;
  }

  private static boolean isKnown(String loader) {
    return ELEMENT_LOADERS.contains(loader) || OBJ_LOADERS.contains(loader) || COMPOSITE_LOADERS.contains(loader)
      || SEPARATE_TRANSFORM_LOADERS.contains(loader) || EMPTY_LOADERS.contains(loader) || loader.equals("fusion:model");
  }

  /** @return True if this is the name of an OBJ file. All loaders for these that are known have it as "model". */
  private static boolean isMesh(JsonValue name) {
    return name.asString("").toLowerCase().endsWith(".obj") && ModAssets.read(ObjModel.path(name.asString(""))) != null;
  }

  /** @param isSpecified True if the format says what is meant if the file does not tell how v counts */
  private static ModelData.Mesh readMesh(JsonObject object, boolean isSpecified) {
    String name = object.get("model").asString("");
    ObjModel model = name.isEmpty() ? null : ObjModel.get(name, object.get("mtl_override").asString(""));
    if (model == null) {
      warnOnce("OBJ model " + name + " not found");
      return null;
    }
    return new ModelData.Mesh(model, object.get("flip_v").asBoolean(!isSpecified));
  }

  private static void readConnections(ModelData data, JsonValue connections) {
    if (connections.isArray() || !connections.object().get("type").isUnknown()) {
      data.connections.put("default", ConnectionRule.fromFusion(connections));
      return;
    }
    for (JsonMember entry : connections.object()) {
      String reference = entry.value.asString("");
      if (reference.isEmpty()) {
        data.connections.put(entry.name, ConnectionRule.fromFusion(entry.value));
      } else {
        data.connections.put(entry.name, reference.startsWith("#") ? reference.substring(1) : reference);
      }
    }
  }

  /**
   * Find what can be drawn in the file of a loader that is not known. The shape of such a model is made by
   * the code of a mod, but most of them make it from normal models and textures that are in the file or
   * that it names.
   */
  private static void findParts(ModelData data, JsonValue value, int depth, boolean top) {
    if (value.isArray()) {
      for (JsonValue entry : value.array()) {
        findParts(data, entry, depth, false);
      }
    } else if (value.isObject()) {
      JsonObject object = value.object();
      if (!top && (object.get("elements").isArray() || !object.get("parent").isUnknown()
        || !object.get("loader").isUnknown())) {
        data.children.add(new ModelData.Part("", fromJson(data.location, object, depth + 1)));
        return;
      }
      for (JsonMember member : object) {
        if (!top || !NOT_PARTS.contains(member.name)) {
          findParts(data, member.value, depth, false);
        }
      }
    } else if (!value.asString("").isEmpty()) {
      ResourceLocation name = ResourceLocation.parse(value.asString(""));
      if (name.equals(data.location)) {
        return;
      }
      if (ModAssets.read(name.assetPath("models", ".json")) != null) {
        ModelData part = resolve(name, depth + 1);
        if (part != null) {
          data.children.add(new ModelData.Part("", part));
        }
      } else if (ModAssets.read(name.assetPath("textures", ".png")) != null) {
        data.otherTextures.add(name);
      }
    }
  }

  /** The parent models that NeoForge (and Forge before it) provides without a file. */
  private static boolean isLoaderDefault(ResourceLocation location) {
    return (location.namespace.equals("neoforge") || location.namespace.equals("forge"))
      && (location.path.equals("block/default") || location.path.equals("item/default"));
  }

  private static ModelData fromJsonOrLocation(ResourceLocation context, JsonValue value, int depth) {
    if (value.isObject()) {
      return fromJson(context, value.object(), depth);
    }
    String name = value.asString("");
    if (!name.isEmpty()) {
      return resolve(ResourceLocation.parse(name), depth);
    }
    return null;
  }

  private static void inherit(ModelData data, ModelData parent) {
    data.textures.putAll(parent.textures);
    data.elements.addAll(parent.elements);
    data.children.addAll(parent.children);
    data.mesh = parent.mesh;
    data.transform = parent.transform;
    data.visibility.putAll(parent.visibility);
    data.connections.putAll(parent.connections);
    data.renderType = parent.renderType;
    data.empty = parent.empty;
    data.customGeometry = parent.customGeometry;
    data.builtinEntity = parent.builtinEntity;
    data.unsupportedLoader = parent.unsupportedLoader;
    data.otherTextures.addAll(parent.otherTextures);
  }

  private static ModelData.Element parseElement(JsonObject object, ResourceLocation model) {
    double[] from = readVector(object.get("from"));
    double[] to = readVector(object.get("to"));
    if (from == null || to == null) {
      warnOnce("Model " + model + " has an element without from/to");
      return null;
    }
    ModelData.Element element = new ModelData.Element();
    System.arraycopy(from, 0, element.from, 0, 3);
    System.arraycopy(to, 0, element.to, 0, 3);

    JsonValue rotation = object.get("rotation");
    if (rotation.isObject()) {
      double[] origin = readVector(rotation.object().get("origin"));
      String axis = rotation.object().get("axis").asString("y");
      double angle = rotation.object().get("angle").asDouble(0);
      boolean rescale = rotation.object().get("rescale").asBoolean(false);
      if (origin == null) {
        origin = new double[] {8, 8, 8};
      }
      if (angle != 0 && !axis.isEmpty()) {
        element.rotation = new ModelData.Rotation(origin, Character.toLowerCase(axis.charAt(0)),
          angle, rescale);
      }
    }

    JsonValue faces = object.get("faces");
    if (faces.isObject()) {
      for (JsonMember member : faces.object()) {
        ModelData.Direction direction = ModelData.Direction.byKey(member.name);
        if (direction != null && member.value.isObject()) {
          element.faces[direction.ordinal()] = parseFace(member.value.object());
        }
      }
    }
    return element;
  }

  private static ModelData.Face parseFace(JsonObject object) {
    ModelData.Face face = new ModelData.Face();
    face.texture = object.get("texture").asString("");
    JsonValue uv = object.get("uv");
    if (uv.isArray() && uv.array().size() >= 4) {
      JsonArray array = uv.array();
      face.uv = new double[] {
        array.get(0).asDouble(0), array.get(1).asDouble(0),
        array.get(2).asDouble(16), array.get(3).asDouble(16)};
    }
    int rotation = Math.floorMod(object.get("rotation").asInt(0), 360);
    face.rotation = rotation - rotation % 90;
    face.tintIndex = object.get("tintindex").asInt(-1);
    String connections = object.get("connections").asString("");
    if (!connections.isEmpty()) {
      face.connections = connections;
    }

    JsonValue extra = object.get("neoforge_data");
    if (!extra.isObject()) {
      extra = object.get("forge_data");
    }
    if (extra.isObject()) {
      face.blockLight = Math.max(0, Math.min(15, extra.object().get("block_light").asInt(0)));
      JsonValue color = extra.object().get("color");
      if (color.isUnknown()) {
        // no color
      } else if (color.asString("").isEmpty()) {
        face.color = (int) color.asLong(0xFFFFFFFFL);
      } else {
        try {
          String text = color.asString("");
          face.color = (int) Long.parseLong(text.startsWith("0x") ? text.substring(2) : text, 16);
        } catch (NumberFormatException e) {
          // keep the default color
        }
      }
    }
    return face;
  }

  private static double[] readVector(JsonValue value) {
    if (!value.isArray() || value.array().size() < 3) {
      return null;
    }
    JsonArray array = value.array();
    return new double[] {array.get(0).asDouble(0), array.get(1).asDouble(0), array.get(2).asDouble(0)};
  }

  static void warnOnce(String message) {
    if (warned.add(message)) {
      Log.warn(message);
    }
  }
}
