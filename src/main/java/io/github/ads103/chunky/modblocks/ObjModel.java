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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A 3D model in an OBJ file with the materials in its MTL file, the format that all programs for 3D models can
 * write. This reads the same parts of it as NeoForge does.
 */
final class ObjModel {
  /**
   * @param texture   A texture or a variable like {@code #side}, null if the file has none
   * @param color     The texture is multiplied by this (ARGB)
   * @param tintIndex Index of the tint that the game gives to the block, or -1
   */
  record Material(String texture, int color, int tintIndex) {
  }

  /**
   * @param corners Three or four corners: x, y and z in blocks, the position in the texture like it is in the file
   * @param group   The part of the model that it is in
   * @param object  The part of the group that it is in, null if it is in none
   */
  record Face(double[][] corners, Material material, String group, String object) {
  }

  /** What is used if the file has no positions in the texture. */
  private static final double[][] WHOLE_TEXTURE = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};

  private static final Map<String, Optional<ObjModel>> cache = new ConcurrentHashMap<>();

  final List<Face> faces = new ArrayList<>();

  private ObjModel() {
  }

  static void reset() {
    cache.clear();
  }

  /** @return The path of an OBJ file like models name it, for example {@code mod:models/block/wheel.obj} */
  static String path(String name) {
    ResourceLocation location = ResourceLocation.parse(name);
    return "assets/" + location.namespace + "/" + location.path;
  }

  /**
   * @param name      For example {@code mod:models/block/wheel.obj}
   * @param materials The MTL file to use instead of the one that the OBJ file names, or empty
   * @return null if there is no such file
   */
  static ObjModel get(String name, String materials) {
    return cache.computeIfAbsent(name + "|" + materials, key -> {
      byte[] data = ModAssets.read(path(name));
      return data == null ? Optional.empty() : Optional.of(parse(name, data, materials));
    }).orElse(null);
  }

  private static ObjModel parse(String name, byte[] data, String materialFile) {
    ObjModel model = new ObjModel();
    List<double[]> positions = new ArrayList<>();
    List<double[]> texturePositions = new ArrayList<>();
    Map<String, Material> materials = materialFile.isEmpty() ? Map.of() : readMaterials(name, materialFile);
    Material material = null;
    String group = null;
    String object = null;
    // The file can have groups of objects or objects with groups. What comes first is around the other.
    boolean objectsHaveGroups = false;

    for (String[] line : lines(data)) {
      String rest = String.join(" ", Arrays.copyOfRange(line, 1, line.length));
      String word = line.length > 1 ? line[1] : "";
      switch (line[0]) {
        case "mtllib" -> materials = materialFile.isEmpty() ? readMaterials(name, rest) : materials;
        case "usemtl" -> material = materials.get(rest);
        case "v" -> {
          double w = number(line, 4, 1);
          positions.add(new double[] {number(line, 1, 0) / w, number(line, 2, 0) / w, number(line, 3, 0) / w});
        }
        case "vt" -> texturePositions.add(new double[] {number(line, 1, 0), number(line, 2, 0)});
        case "g" -> {
          if (objectsHaveGroups) {
            object = word;
          } else {
            group = word;
            object = null;
          }
        }
        case "o" -> {
          if (objectsHaveGroups || group == null) {
            objectsHaveGroups = true;
            group = word;
            object = null;
          } else {
            object = word;
          }
        }
        case "f" -> {
          if (group == null) {
            group = "";
          }
          // The game draws the first four corners. It draws nothing without a material.
          double[][] corners = new double[Math.min(4, line.length - 1)][];
          for (int i = 0; i < corners.length; i++) {
            String[] indices = line[i + 1].split("/");
            double[] position = entry(positions, indices, 0);
            double[] texture = texturePositions.isEmpty() ? null : entry(texturePositions, indices, 1);
            texture = texture == null ? WHOLE_TEXTURE[i] : texture;
            corners[i] = position == null ? null
              : new double[] {position[0], position[1], position[2], texture[0], texture[1]};
          }
          if (corners.length >= 3 && !Arrays.asList(corners).contains(null) && material != null) {
            model.faces.add(new Face(corners, material, group, object));
          }
        }
        default -> {
        }
      }
    }
    if (model.faces.isEmpty()) {
      ModModels.warnOnce("Model " + name + " has no faces with a material");
    }
    return model;
  }

  private static Map<String, Material> readMaterials(String model, String file) {
    if (!file.contains(":")) {
      file = model.substring(0, Math.max(model.lastIndexOf('/'), model.indexOf(':')) + 1) + file;
    }
    Map<String, Material> materials = new HashMap<>();
    byte[] data = ModAssets.read(path(file));
    if (data == null) {
      ModModels.warnOnce("Model " + model + ": materials " + file + " not found");
      return materials;
    }
    String name = null;
    for (String[] line : lines(data)) {
      if (line[0].equals("newmtl")) {
        name = String.join(" ", Arrays.copyOfRange(line, 1, line.length));
        materials.put(name, new Material(null, 0xFFFFFFFF, -1));
      }
      Material material = materials.get(name);
      if (material == null || line.length < 2) {
        continue;
      }
      switch (line[0]) {
        case "map_Kd" -> material = new Material(texture(line[line.length - 1]), material.color, material.tintIndex);
        case "Kd" -> material = new Material(material.texture, color(line), material.tintIndex);
        case "forge_TintIndex", "neoforge_TintIndex" ->
          material = new Material(material.texture, material.color, (int) number(line, 1, -1));
        default -> {
        }
      }
      materials.put(name, material);
    }
    return materials;
  }

  /** Programs for 3D models write the path of a file here, for example C:\pack\assets\mod\textures\block\a.png */
  private static String texture(String name) {
    String path = name.replace('\\', '/');
    int assets = path.lastIndexOf("assets/");
    int textures = path.indexOf("/textures/", assets);
    if (assets < 0 || textures < 0) {
      return name;
    }
    int extension = path.endsWith(".png") ? path.length() - 4 : path.length();
    return path.substring(assets + 7, textures) + ":" + path.substring(textures + 10, extension);
  }

  private static int color(String[] line) {
    int color = 0xFF;
    for (int i = 1; i <= 3; i++) {
      color = color << 8 | (int) (Math.max(0, Math.min(1, number(line, i, 1))) * 255);
    }
    return color;
  }

  /** @return What an index in a face stands for. It counts from 1, or backwards from the last one. */
  private static double[] entry(List<double[]> entries, String[] indices, int place) {
    int index = place < indices.length ? (int) number(indices, place, 0) : 0;
    index = index < 0 ? entries.size() + index : index - 1;
    return index >= 0 && index < entries.size() ? entries.get(index) : null;
  }

  private static double number(String[] line, int index, double otherwise) {
    try {
      return index < line.length ? Double.parseDouble(line[index]) : otherwise;
    } catch (NumberFormatException e) {
      return otherwise;
    }
  }

  /** @return The words of each line that has some. A line that ends with a backslash goes on in the next one. */
  private static List<String[]> lines(byte[] data) {
    List<String[]> lines = new ArrayList<>();
    String text = new String(data, StandardCharsets.UTF_8).replaceAll("\\\\\r?\n", " ");
    for (String line : text.split("[\r\n]+")) {
      String trimmed = line.trim();
      if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
        lines.add(trimmed.split("[\t ]+"));
      }
    }
    return lines;
  }
}
