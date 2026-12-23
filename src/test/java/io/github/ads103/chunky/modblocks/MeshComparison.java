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

import se.llbit.chunky.model.Tint;
import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.chunky.resources.Texture;
import se.llbit.json.JsonArray;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonParser;
import se.llbit.json.JsonValue;
import se.llbit.math.Quad;
import se.llbit.math.Vector3;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;

/**
 * Compares models with what the game's own code makes of them (tools/game-oracle, MeshBake) by looking at both from
 * all sides: rays have to hit the same place, and there the same place of the same texture. The textures of
 * the models have to be rulers: red and green say where a pixel is, blue says which texture it is.
 */
final class MeshComparison {
  /** For textures that the mods don't have. */
  private static final int UNKNOWN = -1;

  /** Where a ray hit something first, and what is there. */
  private record Hit(double distance, int texture, int color, double u, double v) {
    boolean isLike(Hit other) {
      // A pixel of the ruler is 1/64.
      return other != null && Math.abs(distance - other.distance) < 0.004 && hasTexture(other, 0.025);
    }

    boolean hasTexture(Hit other, double tolerance) {
      for (int shift = 0; shift < 24; shift += 8) {
        if (Math.abs((color >> shift & 0xFF) - (other.color >> shift & 0xFF)) > 2) {
          return false;
        }
      }
      return texture == UNKNOWN
        || texture == other.texture && Math.abs(u - other.u) < tolerance && Math.abs(v - other.v) < tolerance;
    }
  }

  /** A model as the game draws it: corners with x, y, z, u, v, and a texture for each quad. */
  private static final class Reference {
    final List<double[][]> triangles = new ArrayList<>();
    final List<Integer> textures = new ArrayList<>();
    final List<Integer> colors = new ArrayList<>();
    double area = 0;

    Reference(JsonArray quads) {
      for (JsonValue value : quads) {
        double[][] corners = new double[4][5];
        for (int i = 0; i < 20; i++) {
          corners[i / 5][i % 5] = value.object().get("v").array().get(i / 5).array().get(i % 5).asDouble(0);
        }
        for (int[] order : new int[][] {{0, 1, 2}, {0, 2, 3}}) {
          double[][] triangle = {corners[order[0]], corners[order[1]], corners[order[2]]};
          double size = area(triangle);
          if (size > 1e-9) {
            triangles.add(triangle);
            textures.add(number(value.object().get("t").asString("")));
            // The game has the red part in the lowest byte.
            int abgr = (int) value.object().get("c").asLong(-1);
            colors.add((abgr & 0xFF) << 16 | abgr & 0xFF00 | abgr >> 16 & 0xFF);
            area += size;
          }
        }
      }
    }

    List<Hit> hits(double[] origin, double[] direction) {
      List<Hit> hits = new ArrayList<>();
      for (int i = 0; i < triangles.size(); i++) {
        double[][] t = triangles.get(i);
        double[] a = minus(t[1], t[0]);
        double[] b = minus(t[2], t[0]);
        double[] normal = cross(a, b);
        double toward = dot(normal, direction);
        if (toward >= -1e-9) {
          continue; // seen from behind
        }
        double distance = dot(normal, minus(t[0], origin)) / toward;
        double[] p = {origin[0] + direction[0] * distance - t[0][0], origin[1] + direction[1] * distance - t[0][1],
          origin[2] + direction[2] * distance - t[0][2]};
        double size = dot(normal, normal);
        double y = dot(cross(a, p), normal) / size;
        double x = dot(cross(p, b), normal) / size;
        if (distance > 0 && x >= 0 && y >= 0 && x + y <= 1) {
          hits.add(new Hit(distance, textures.get(i), colors.get(i), t[0][3] + (t[1][3] - t[0][3]) * x + (t[2][3] - t[0][3]) * y,
            t[0][4] + (t[1][4] - t[0][4]) * x + (t[2][4] - t[0][4]) * y));
        }
      }
      return hits;
    }
  }

  private MeshComparison() {
  }

  /** @return The number that a ruler texture has in its blue channel */
  static int number(String texture) {
    if (ModAssets.read(ResourceLocation.parse(texture).assetPath("textures", ".png")) == null) {
      return UNKNOWN;
    }
    CRC32 crc = new CRC32();
    crc.update(texture.getBytes(StandardCharsets.UTF_8));
    return (int) (crc.getValue() & 0xFF);
  }

  private static int color(Tint tint) {
    int rgb = 0;
    for (int i = 0; i < 3; i++) {
      double value = tint.type == Tint.TintType.CONSTANT ? Math.pow(tint.tint[i], 1 / Scene.DEFAULT_GAMMA) : 1;
      rgb = rgb << 8 | (int) Math.round(value * 255);
    }
    return rgb;
  }

  private static Hit first(ModBaker.Baked model, double[] origin, double[] direction) {
    Hit best = null;
    for (int i = 0; i < model.quads.size(); i++) {
      Quad quad = model.quads.get(i);
      double[] normal = array(quad.n);
      double toward = dot(normal, direction);
      if (toward >= -1e-9) {
        continue;
      }
      double distance = dot(normal, minus(array(quad.o), origin)) / toward;
      double[] p = {origin[0] + direction[0] * distance - quad.o.x, origin[1] + direction[1] * distance - quad.o.y,
        origin[2] + direction[2] * distance - quad.o.z};
      // Like Quad.intersect of Chunky, which is only right for rectangles.
      double x = dot(p, array(quad.xv)) / dot(array(quad.xv), array(quad.xv));
      double y = dot(p, array(quad.yv)) / dot(array(quad.yv), array(quad.yv));
      if (distance <= 0 || x < 0 || y < 0 || x > 1 || y > 1 || best != null && best.distance <= distance) {
        continue;
      }
      Texture texture = model.textures.get(i);
      double u = Math.max(0, Math.min(1, quad.uv.x + x * quad.uv.y));
      double v = Math.max(0, Math.min(1, quad.uv.z + y * quad.uv.w));
      int column = Math.min(texture.getWidth() - 1, (int) (u * texture.getWidth()));
      int row = Math.min(texture.getHeight() - 1, (int) ((1 - v) * texture.getHeight()));
      int argb = texture.getBitmap().getPixel(column, row);
      if (argb >>> 24 != 0) {
        best = new Hit(distance, argb & 0xFF, color(model.tints.get(i)), ((argb >> 16 & 0xFF) / 4 + 0.5) / 64,
          ((argb >> 8 & 0xFF) / 4 + 0.5) / 64);
      }
    }
    return best;
  }

  /** @return True if this is what the game shows. If the ray is next to an edge, both sides of it are right. */
  private static boolean isRight(Reference reference, Hit hit, double[] origin, double[] direction, Random random) {
    for (int attempt = 0; attempt < 24; attempt++) {
      double[] from = origin.clone();
      for (int axis = 0; axis < 3 && attempt > 0; axis++) {
        from[axis] += (random.nextDouble() - 0.5) / 40;
      }
      List<Hit> hits = reference.hits(from, direction);
      double nearest = hits.stream().mapToDouble(Hit::distance).min().orElse(Double.POSITIVE_INFINITY);
      if (hits.isEmpty() && hit == null) {
        return true;
      }
      for (Hit expected : hits) {
        // Of two surfaces at the same place any can be on top.
        if (expected.distance < nearest + 0.002 && (attempt == 0 ? expected.isLike(hit) : isLikeNearEdge(expected, hit))) {
          return true;
        }
      }
    }
    return false;
  }

  private static boolean isLikeNearEdge(Hit expected, Hit hit) {
    return hit != null && Math.abs(expected.distance - hit.distance) < 0.05 && expected.hasTexture(hit, 0.08);
  }

  /**
   * @param line A line of the output of MeshBake
   * @return How many of the rays saw something else than in the game (0 to 1), or -1 if the model has no faces
   */
  static double difference(String line, int rays) throws IOException {
    JsonObject json;
    try (JsonParser parser = new JsonParser(new ByteArrayInputStream(line.getBytes(StandardCharsets.UTF_8)))) {
      json = parser.parse().object();
    } catch (JsonParser.SyntaxError e) {
      throw new IOException(e);
    }
    Reference reference = new Reference(json.get("q").array());
    ModBaker.Baked model = ModBaker.bake("test:block", new ModBlockStates.ModelRef(ResourceLocation.parse(name(json)),
      json.get("x").asInt(0), json.get("y").asInt(0), json.get("uvlock").asBoolean(false), 1));
    if (reference.triangles.isEmpty()) {
      return model.quads.isEmpty() || model.placeholder ? -1 : 1;
    }
    Random random = new Random(1);
    int wrong = 0;
    for (int ray = 0; ray < rays; ray++) {
      // Look at a random place of the surface from a random direction in front of it.
      double place = random.nextDouble() * reference.area;
      int index = 0;
      while (index + 1 < reference.triangles.size() && (place -= area(reference.triangles.get(index))) > 0) {
        index++;
      }
      double[][] t = reference.triangles.get(index);
      double x = random.nextDouble();
      double y = random.nextDouble();
      if (x + y > 1) {
        x = 1 - x;
        y = 1 - y;
      }
      double[] direction = {random.nextGaussian(), random.nextGaussian(), random.nextGaussian()};
      double sign = dot(direction, cross(minus(t[1], t[0]), minus(t[2], t[0]))) > 0 ? -1 : 1;
      double length = Math.sqrt(dot(direction, direction)) * sign;
      double[] origin = new double[3];
      for (int axis = 0; axis < 3; axis++) {
        direction[axis] /= length;
        origin[axis] = t[0][axis] + (t[1][axis] - t[0][axis]) * x + (t[2][axis] - t[0][axis]) * y - direction[axis] * 6;
      }
      wrong += isRight(reference, first(model, origin, direction), origin, direction, random) ? 0 : 1;
    }
    return wrong / (double) rays;
  }

  private static String name(JsonObject json) {
    return json.get("m").asString("");
  }

  /** usage: MeshComparison <folder with the assets> <output of MeshBake>    Prints the models that are not the same. */
  public static void main(String[] args) throws IOException {
    ModAssets.configure(Collections.singletonList(new File(args[0])), Collections.emptyList());
    List<String> lines = new ArrayList<>();
    try (InputStream in = new FileInputStream(args[1]);
         BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      reader.lines().forEach(lines::add);
    }
    int rays = args.length > 2 ? Integer.parseInt(args[2]) : 400;
    List<String> results = lines.parallelStream().map(line -> {
      String name = line.substring(0, line.indexOf(",\"q\""));
      try {
        double difference = difference(line, rays);
        return difference < 0 ? "empty " + name : String.format("%.4f %s", difference, name);
      } catch (IOException | RuntimeException e) {
        return "failed " + name + " " + e;
      }
    }).sorted(Collections.reverseOrder()).toList();
    results.stream().filter(result -> !result.startsWith("0.00") && !result.startsWith("empty")).forEach(System.out::println);
    long same = results.stream().filter(result -> result.startsWith("0.00")).count();
    System.out.println(results.size() + " models, " + same + " with less than 1 % different rays, "
      + results.stream().filter(result -> result.startsWith("0.0000")).count() + " without any, "
      + results.stream().filter(result -> result.startsWith("empty")).count() + " empty");
  }

  private static double[] array(Vector3 v) {
    return new double[] {v.x, v.y, v.z};
  }

  private static double[] minus(double[] a, double[] b) {
    return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
  }

  private static double[] cross(double[] a, double[] b) {
    return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
  }

  private static double dot(double[] a, double[] b) {
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
  }

  private static double area(double[][] triangle) {
    double[] normal = cross(minus(triangle[1], triangle[0]), minus(triangle[2], triangle[0]));
    return Math.sqrt(dot(normal, normal)) / 2;
  }
}
