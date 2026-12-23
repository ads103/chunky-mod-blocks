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
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.GZIPInputStream;

/**
 * Compares the quads that {@link ModBaker} makes with quads that the game made for the same models.
 *
 * <p>The game's quads come from a file with one JSON object per line (see
 * {@code tools/game-oracle}), made by running the game's own {@code FaceBakery}. A line has the model,
 * the rotation and uvlock of the block state, and for each face the four corners with position and
 * texture coordinates:
 * <pre>{"m":"ns:block/x","x":0,"y":90,"uvlock":true,"q":[{"d":"up","t":"ns:block/tex","tint":-1,
 * "v":[[x,y,z,u,V],...four corners]}]}</pre>
 * {@code V} counts downwards like in the game, Chunky counts upwards.
 */
public final class GameGolden {
  static final double TOLERANCE_POSITION = 1e-4;
  static final double TOLERANCE_UV = 2e-4;
  /** Faces smaller than this are not drawn by anybody (the sides of flat elements). */
  static final double MIN_AREA = 1e-6;

  private static final String[] SYMMETRIES = {"identity", "rotated 90", "rotated 180", "rotated 270",
    "mirrored in u", "mirrored in v", "transposed", "anti-transposed"};

  /** The result of a comparison. */
  public static final class Report {
    public int references;
    public int identical;
    /** References that the baker approximates with a cube, they have nothing to compare. */
    public int approximated;
    /** References of models with a loader that makes its geometry by code: the game can not be run for them here. */
    public int notComparable;
    /** Loader name -> number of references. */
    public final Map<String, Integer> loaders = new TreeMap<>();
    public int quads;
    public int countMismatches;
    public int geometryMismatches;
    public int uvMismatches;
    public int textureMismatches;
    /** Quads whose texture is not in the files. The game draws them magenta, the baker with another texture. */
    public int withoutTexture;
    /** What differed -> how often. */
    public final Map<String, Integer> kinds = new TreeMap<>();
    public final Map<String, String> examples = new HashMap<>();
    public final Map<String, Set<String>> models = new TreeMap<>();

    public int problems() {
      return countMismatches + geometryMismatches + uvMismatches + textureMismatches;
    }

    void note(String kind, String reference, String detail) {
      kinds.merge(kind, 1, Integer::sum);
      examples.putIfAbsent(kind, reference + " (" + detail + ")");
      models.computeIfAbsent(kind, k -> new TreeSet<>()).add(reference);
    }

    @Override
    public String toString() {
      StringBuilder sb = new StringBuilder();
      sb.append(String.format("model references: %d (identical to the game: %d, with a difference: %d, "
          + "approximated: %d, loader that can not be run here: %d)%n", references, identical,
        references - identical - approximated - notComparable, approximated, notComparable));
      for (Map.Entry<String, Integer> e : loaders.entrySet()) {
        sb.append(String.format("%8d  not comparable, loader %s%n", e.getValue(), e.getKey()));
      }
      sb.append(String.format("quads compared: %d, count mismatches: %d, geometry: %d, uv: %d, texture: %d%n",
        quads, countMismatches, geometryMismatches, uvMismatches, textureMismatches));
      sb.append(String.format("quads without a texture in the files, only their shape was compared: %d%n", withoutTexture));
      for (Map.Entry<String, Integer> e : kinds.entrySet()) {
        sb.append(String.format("%6d  %-50s e.g. %s [%d models]%n", e.getValue(), e.getKey(),
          examples.get(e.getKey()), models.get(e.getKey()).size()));
      }
      return sb.toString();
    }
  }

  private GameGolden() {
  }

  /** Open a dump, gzip compressed if the name ends with {@code .gz}. */
  public static BufferedReader open(File file) throws IOException {
    InputStream in = Files.newInputStream(file.toPath());
    if (file.getName().endsWith(".gz")) {
      in = new GZIPInputStream(in, 1 << 16);
    }
    return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16);
  }

  /**
   * Compare every line of a dump with what the baker makes.
   *
   * @param resetEvery Forget the baker's caches after this many lines (0 = never), for dumps that are
   *                   too big to keep everything
   */
  public static Report compare(BufferedReader dump, int resetEvery) throws IOException {
    Report report = new Report();
    String line;
    while ((line = dump.readLine()) != null) {
      if (line.isEmpty()) {
        continue;
      }
      if (resetEvery > 0 && report.references > 0 && report.references % resetEvery == 0) {
        ModBaker.reset();
        ModTextures.reset();
        ModModels.reset();
      }
      JsonObject o;
      try (JsonParser parser = new JsonParser(new ByteArrayInputStream(line.getBytes(StandardCharsets.UTF_8)))) {
        o = parser.parse().object();
      } catch (JsonParser.SyntaxError e) {
        throw new IOException("bad line in the dump: " + e.getMessage());
      }
      compareReference(o, report);
    }
    return report;
  }

  private static void compareReference(JsonObject o, Report report) {
    String model = o.get("m").stringValue("");
    int x = o.get("x").intValue(0);
    int y = o.get("y").intValue(0);
    boolean uvlock = o.get("uvlock").boolValue(false);
    String reference = model + (x != 0 ? " x" + x : "") + (y != 0 ? " y" + y : "") + (uvlock ? " uvlock" : "");
    report.references++;

    String loader = o.get("loader").stringValue("");
    if (!loader.isEmpty()) {
      // The geometry of this model is made by code of a mod (or of NeoForge) that this program does not run.
      report.notComparable++;
      report.loaders.merge(loader, 1, Integer::sum);
      return;
    }

    // The game also bakes faces without area (the sides of flat elements), nobody can see them.
    List<JsonObject> game = new ArrayList<>();
    for (JsonValue quad : o.get("q").array()) {
      if (area(quad.object().get("v").array()) > MIN_AREA) {
        game.add(quad.object());
      }
    }

    ModBaker.Baked baked = ModBaker.bake("golden:block",
      new ModBlockStates.ModelRef(ResourceLocation.parse(model), x, y, uvlock, 1));
    if (baked.approximated) {
      report.approximated++;
      return;
    }
    if (baked.quads.size() != game.size()) {
      report.countMismatches++;
      // A model that the game's own pipeline does not draw (it has no elements, a loader of a mod
      // makes its geometry) but that this plugin draws from the elements it can find.
      report.note(game.isEmpty() ? "COUNT: the game's pipeline draws nothing" : "COUNT", reference,
        "game=" + game.size() + " ours=" + baked.quads.size());
      return;
    }
    boolean problem = false;
    for (int i = 0; i < game.size(); i++) {
      report.quads++;
      problem |= compareQuad(game.get(i), baked, i, reference, report);
    }
    if (!problem) {
      report.identical++;
    }
  }

  private static boolean compareQuad(JsonObject gameQuad, ModBaker.Baked baked, int i, String reference,
      Report report) {
    String direction = gameQuad.get("d").stringValue("");
    String texture = gameQuad.get("t").stringValue("");
    double[][] corner = new double[4][5];
    JsonArray v = gameQuad.get("v").array();
    for (int c = 0; c < 4; c++) {
      JsonArray vc = v.get(c).array();
      for (int k = 0; k < 5; k++) {
        corner[c][k] = vc.get(k).doubleValue(0);
      }
    }
    Quad q = baked.quads.get(i);
    double xl = q.xv.lengthSquared();
    double yl = q.yv.lengthSquared();
    double positionError = 0;
    double[][] ours = new double[4][2];
    for (int c = 0; c < 4; c++) {
      Vector3 d = new Vector3(corner[c][0] - q.o.x, corner[c][1] - q.o.y, corner[c][2] - q.o.z);
      positionError = Math.max(positionError, Math.abs(d.dot(q.n)));
      double s = d.dot(q.xv) / xl;
      double t = d.dot(q.yv) / yl;
      positionError = Math.max(positionError, Math.min(Math.abs(s), Math.abs(s - 1)) * Math.sqrt(xl));
      positionError = Math.max(positionError, Math.min(Math.abs(t), Math.abs(t - 1)) * Math.sqrt(yl));
      ours[c][0] = q.uv.x + s * q.uv.y;
      ours[c][1] = 1 - (q.uv.z + t * q.uv.w); // as V, which counts downwards like in the game
    }
    boolean problem = false;
    if (positionError > TOLERANCE_POSITION) {
      report.geometryMismatches++;
      report.note("GEOMETRY " + direction, reference, String.format("quad %d is off by %.4f", i, positionError));
      return true;
    }
    double uvError = 0;
    for (int c = 0; c < 4; c++) {
      uvError = Math.max(uvError, Math.abs(corner[c][3] - ours[c][0]));
      uvError = Math.max(uvError, Math.abs(corner[c][4] - ours[c][1]));
    }
    if (uvError > TOLERANCE_UV) {
      if (Integer.getInteger("verbose", 0) > report.uvMismatches) {
        StringBuilder sb = new StringBuilder("UV difference in " + reference + ", quad " + i + " (" + direction + ")\n");
        for (int c = 0; c < 4; c++) {
          sb.append(String.format("   corner %d at (%.3f, %.3f, %.3f): game uv (%.4f, %.4f)  ours (%.4f, %.4f)%n", c,
            corner[c][0], corner[c][1], corner[c][2], corner[c][3], corner[c][4], ours[c][0], ours[c][1]));
        }
        System.out.print(sb);
      }
      report.uvMismatches++;
      report.note("UV " + direction + ": " + diagnose(corner, ours), reference, "quad " + i + ", texture " + texture);
      problem = true;
    }
    Texture expected = ModTextures.get(ResourceLocation.parse(texture));
    if (expected == ModTextures.MISSING) {
      report.withoutTexture++;
    } else if (baked.textures.get(i).getBitmap() != expected.getBitmap()) {
      // (A texture that goes on in other blocks has the image for a block that stands alone.)
      report.textureMismatches++;
      report.note("TEXTURE", reference, "quad " + i + " should use " + texture);
      problem = true;
    }
    return problem;
  }

  private static double area(JsonArray v) {
    double[] p0 = point(v, 0);
    double[] p1 = point(v, 1);
    double[] p3 = point(v, 3);
    double ax = p1[0] - p0[0], ay = p1[1] - p0[1], az = p1[2] - p0[2];
    double bx = p3[0] - p0[0], by = p3[1] - p0[1], bz = p3[2] - p0[2];
    double cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
    return Math.sqrt(cx * cx + cy * cy + cz * cz);
  }

  private static double[] point(JsonArray v, int i) {
    JsonArray c = v.get(i).array();
    return new double[] {c.get(0).doubleValue(0), c.get(1).doubleValue(0), c.get(2).doubleValue(0)};
  }

  /** Which symmetry of the texture square turns our coordinates into the game's. */
  private static String diagnose(double[][] game, double[][] ours) {
    for (int s = 1; s < 8; s++) {
      boolean all = true;
      for (int c = 0; c < 4 && all; c++) {
        double du = ours[c][0] - 0.5;
        double dv = ours[c][1] - 0.5;
        double u;
        double w;
        switch (s) {
          case 1: u = -dv; w = du; break;
          case 2: u = -du; w = -dv; break;
          case 3: u = dv; w = -du; break;
          case 4: u = -du; w = dv; break;
          case 5: u = du; w = -dv; break;
          case 6: u = dv; w = du; break;
          default: u = -dv; w = -du; break;
        }
        all = Math.abs(0.5 + u - game[c][3]) <= TOLERANCE_UV && Math.abs(0.5 + w - game[c][4]) <= TOLERANCE_UV;
      }
      if (all) {
        return "the game's is " + SYMMETRIES[s] + " compared with ours";
      }
    }
    return "other difference";
  }

  /**
   * Command line: {@code GameGolden <dump(.gz)> [--pack <resource pack or jar>]... [--root <mod folder,
   * jar or directory>]...}. Exits with 1 if anything differs.
   */
  public static void main(String[] args) throws IOException {
    File dump = new File(args[0]);
    List<File> packs = new ArrayList<>();
    List<File> roots = new ArrayList<>();
    for (int i = 1; i + 1 < args.length; i += 2) {
      (args[i].equals("--pack") ? packs : roots).add(new File(args[i + 1]));
    }
    ModAssets.configure(roots, packs);
    int resetEvery = Integer.getInteger("resetEvery", 1500);
    try (BufferedReader reader = open(dump)) {
      Report report = compare(reader, resetEvery);
      System.out.print(report);
      System.exit(report.problems() == 0 ? 0 : 1);
    }
  }
}
