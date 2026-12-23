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
import se.llbit.chunky.resources.Texture;
import se.llbit.math.Quad;
import se.llbit.math.Transform;
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The quads of a block, sorted by the cell of the world that they are in.
 *
 * <p>A ray only looks at the block of the cell that it is in, so Chunky can't draw what a model has
 * outside of the cell of its block. The game can, and the models of mods use that a lot (the back of a
 * chair, the eaves of a roof). {@link Overhang} puts these parts into the cells that they reach into.
 */
final class ModelCells {
  /** A cell, relative to the cell of the block. */
  record Offset(int x, int y, int z) implements Comparable<Offset> {
    private static final Comparator<Offset> ORDER =
      Comparator.comparingInt(Offset::y).thenComparingInt(Offset::x).thenComparingInt(Offset::z);

    @Override
    public int compareTo(Offset other) {
      return ORDER.compare(this, other);
    }
  }

  /**
   * Faces that are outside of the block by less than this are moved onto the side of the block. Mods draw
   * a second layer (glowing lights, a cloth on a table) by making it a tiny bit larger than the block, for
   * example by 0.01 or 0.1 pixels. That is there to be drawn on top of the block, nobody can see the gap.
   * What sticks out less than this at the edge of a face is cut off.
   */
  static final double NEAR = 0.01;

  /** Distance below which a coordinate is on the border of a cell. */
  private static final double ON_BORDER = 1e-6;

  private final ModBaker.Baked own;
  private final Map<Offset, ModBaker.Baked> outside;
  private final ModBlock.Model model;
  private final List<ContextTexture> contextTextures;

  private ModelCells(ModBaker.Baked own, Map<Offset, ModBaker.Baked> outside) {
    this.own = own;
    this.outside = Collections.unmodifiableMap(outside);
    this.model = new ModBlock.Model(own);
    Set<ContextTexture> found = new LinkedHashSet<>();
    collectContextTextures(own, found);
    this.outside.values().forEach(part -> collectContextTextures(part, found));
    this.contextTextures = found.isEmpty() ? Collections.emptyList() : new ArrayList<>(found);
  }

  private static void collectContextTextures(ModBaker.Baked quads, Set<ContextTexture> found) {
    for (Texture texture : quads.textures) {
      if (texture instanceof ContextTexture) {
        found.add((ContextTexture) texture);
      }
    }
  }

  /** @return What is in the cell of the block, in the order in which the game draws it */
  ModBaker.Baked own() {
    return own;
  }

  /** @return What is in other cells, in the coordinates of that cell */
  Map<Offset, ModBaker.Baked> outside() {
    return outside;
  }

  /** @return The model for the cell of the block */
  ModBlock.Model model() {
    return model;
  }

  /** @return The textures that depend on the surroundings of the block, always in the same order */
  List<ContextTexture> contextTextures() {
    return contextTextures;
  }

  /**
   * @param looks What each of the {@link #contextTextures()} shows
   * @return The same quads with these textures
   */
  ModelCells withLooks(int[] looks) {
    if (looks.length != contextTextures.size()) {
      return this; // the mod has another model for the block now
    }
    Map<Texture, Texture> textures = new IdentityHashMap<>();
    for (int i = 0; i < looks.length; i++) {
      textures.put(contextTextures.get(i), contextTextures.get(i).texture(looks[i]));
    }
    Map<Offset, ModBaker.Baked> outside = new TreeMap<>();
    this.outside.forEach((offset, part) -> outside.put(offset, replaceTextures(part, textures)));
    return new ModelCells(replaceTextures(own, textures), outside);
  }

  private static ModBaker.Baked replaceTextures(ModBaker.Baked quads, Map<Texture, Texture> textures) {
    ModBaker.Baked result = new ModBaker.Baked();
    result.fullOpaqueCube = quads.fullOpaqueCube;
    result.approximated = quads.approximated;
    for (int i = 0; i < quads.quads.size(); i++) {
      Texture texture = quads.textures.get(i);
      if (texture instanceof ContextTexture) {
        texture = textures.get(texture);
      }
      if (texture != null) {
        result.add(quads.quads.get(i), texture, quads.tints.get(i));
      }
    }
    return result;
  }

  private record Moved(double distance, Quad quad, Texture texture, Tint tint) {
  }

  static ModelCells split(ModBaker.Baked model) {
    ModBaker.Baked all = repeatTextures(model);
    boolean inside = true;
    for (Quad quad : all.quads) {
      Box box = new Box(quad);
      for (int axis = 0; axis < 3 && inside; axis++) {
        inside = box.min[axis] >= -ON_BORDER && box.max[axis] <= 1 + ON_BORDER;
      }
    }
    if (inside) {
      return new ModelCells(all, Collections.emptyMap());
    }

    ModBaker.Baked own = new ModBaker.Baked();
    own.fullOpaqueCube = all.fullOpaqueCube;
    own.approximated = all.approximated;
    Map<Offset, ModBaker.Baked> outside = new TreeMap<>();
    List<Moved> moved = new ArrayList<>();
    for (int i = 0; i < all.quads.size(); i++) {
      Quad quad = all.quads.get(i);
      Texture texture = all.textures.get(i);
      Tint tint = all.tints.get(i);
      Box box = new Box(quad);

      double[] shift = new double[3];
      double distance = box.distanceIfNear(shift);
      if (distance > 0) {
        quad = translate(quad, shift[0], shift[1], shift[2]);
        box = new Box(quad);
      }

      double[] normal = {quad.n.x, quad.n.y, quad.n.z};
      int[][] range = new int[3][];
      for (int axis = 0; axis < 3; axis++) {
        range[axis] = cells(box.min[axis], box.max[axis], normal[axis]);
      }
      boolean single = range[0][0] == range[0][1] && range[1][0] == range[1][1] && range[2][0] == range[2][1];
      for (int y = range[1][0]; y <= range[1][1]; y++) {
        for (int x = range[0][0]; x <= range[0][1]; x++) {
          for (int z = range[2][0]; z <= range[2][1]; z++) {
            if (!single && !reachesInto(quad, x, y, z)) {
              // A quad that is not parallel to the cells is not in all cells that its bounds are in.
              continue;
            }
            if (x == 0 && y == 0 && z == 0) {
              if (distance > 0) {
                moved.add(new Moved(distance, quad, texture, tint));
              } else {
                own.add(quad, texture, tint);
              }
            } else {
              outside.computeIfAbsent(new Offset(x, y, z), offset -> new ModBaker.Baked())
                .add(translate(quad, -x, -y, -z), texture, tint);
            }
          }
        }
      }
    }
    // What was in front of the side of the block has to be drawn on top of what is on it.
    moved.sort(Comparator.comparingDouble(Moved::distance));
    for (Moved quad : moved) {
      own.add(quad.quad, quad.texture, quad.tint);
    }
    return new ModelCells(own, outside);
  }

  /**
   * Cut the quads that have more than their texture on them where the texture ends, so that it is repeated.
   * The game would show the texture that happens to be next to it in the texture atlas. Chunky can't look up
   * a pixel outside of a texture, rendering fails with an exception for some of them.
   */
  private static ModBaker.Baked repeatTextures(ModBaker.Baked model) {
    ModBaker.Baked result = null;
    for (int i = 0; i < model.quads.size(); i++) {
      Quad quad = model.quads.get(i);
      double u0 = quad.uv.x;
      double u1 = quad.uv.x + quad.uv.y;
      double v0 = quad.uv.z;
      double v1 = quad.uv.z + quad.uv.w;
      boolean whole = Math.min(Math.min(u0, u1), Math.min(v0, v1)) >= 0
        && Math.max(Math.max(u0, u1), Math.max(v0, v1)) <= 1;
      if (whole) {
        if (result != null) {
          result.add(quad, model.textures.get(i), model.tints.get(i));
        }
        continue;
      }
      if (result == null) {
        result = new ModBaker.Baked();
        result.fullOpaqueCube = model.fullOpaqueCube;
        result.approximated = model.approximated;
        for (int j = 0; j < i; j++) {
          result.add(model.quads.get(j), model.textures.get(j), model.tints.get(j));
        }
      }
      double[] us = cuts(u0, u1);
      double[] vs = cuts(v0, v1);
      for (int u = 0; u + 1 < us.length; u++) {
        for (int v = 0; v + 1 < vs.length; v++) {
          double[] pu = repeat(u0 + (u1 - u0) * us[u], u0 + (u1 - u0) * us[u + 1]);
          double[] pv = repeat(v0 + (v1 - v0) * vs[v], v0 + (v1 - v0) * vs[v + 1]);
          Quad piece = new Quad(point(quad, us[u], vs[v]), point(quad, us[u + 1], vs[v]), point(quad, us[u], vs[v + 1]),
            new Vector4(pu[0], pu[1], pv[0], pv[1]));
          result.add(ModBaker.shared(piece), model.textures.get(i), model.tints.get(i));
        }
      }
    }
    return result == null ? model : result;
  }

  private static Vector3 point(Quad quad, double x, double y) {
    Vector3 point = new Vector3(quad.o);
    point.scaleAdd(x, quad.xv);
    point.scaleAdd(y, quad.yv);
    return point;
  }

  /** Where the edge of a quad crosses the end of its texture: positions from 0 to 1, with both ends. */
  private static double[] cuts(double from, double to) {
    List<Double> cuts = new ArrayList<>();
    cuts.add(0.0);
    double min = Math.min(from, to);
    double max = Math.max(from, to);
    for (int border = (int) Math.ceil(min); border <= max; border++) {
      // A pixel is 1/16 or less. What is thinner than a part of a pixel is not worth a quad.
      if (border - min > 1e-3 && max - border > 1e-3) {
        cuts.add((border - from) / (to - from));
      }
    }
    cuts.add(1.0);
    Collections.sort(cuts);
    return cuts.stream().mapToDouble(Double::doubleValue).toArray();
  }

  /** Move a part of a texture coordinate that is between two whole numbers to between 0 and 1. */
  private static double[] repeat(double from, double to) {
    double whole = Math.floor((from + to) / 2);
    return new double[] {Math.max(0, Math.min(1, from - whole)), Math.max(0, Math.min(1, to - whole))};
  }

  private static Quad translate(Quad quad, double x, double y, double z) {
    return ModBaker.shared(new Quad(quad, Transform.NONE.translate(x, y, z)));
  }

  /** The first and the last cell that a quad with these bounds is in, along one axis. */
  private static int[] cells(double min, double max, double normal) {
    int first;
    int last;
    if (max - min < ON_BORDER) {
      double position = (min + max) / 2;
      long border = Math.round(position);
      if (Math.abs(position - border) >= ON_BORDER) {
        first = (int) Math.floor(position);
      } else if (border == 0 || border == 1) {
        first = 0;
      } else {
        // Between two other cells. It must be in only one of them, or a ray would hit it twice.
        first = (int) (normal > 0 ? border - 1 : border);
      }
      last = first;
    } else {
      first = (int) Math.floor(min + NEAR);
      last = (int) Math.ceil(max - NEAR) - 1;
      if (first > last) {
        first = (int) Math.floor((min + max) / 2);
        last = first;
      }
    }
    return new int[] {first, last};
  }

  /** Cut off everything outside of the cell and see if something is left. */
  private static boolean reachesInto(Quad quad, int x, int y, int z) {
    double[] cell = {x, y, z};
    List<double[]> polygon = new ArrayList<>(8);
    Collections.addAll(polygon, corners(quad));
    for (int axis = 0; axis < 3; axis++) {
      polygon = cut(polygon, axis, cell[axis] - ON_BORDER, 1);
      polygon = cut(polygon, axis, cell[axis] + 1 + ON_BORDER, -1);
    }
    for (int axis = 0; axis < 3; axis++) {
      double min = Double.POSITIVE_INFINITY;
      double max = Double.NEGATIVE_INFINITY;
      for (double[] corner : polygon) {
        min = Math.min(min, corner[axis]);
        max = Math.max(max, corner[axis]);
      }
      if (max - min > NEAR) {
        return true;
      }
    }
    return false;
  }

  /** Keep the part of a polygon on one side of a plane. */
  private static List<double[]> cut(List<double[]> polygon, int axis, double position, int side) {
    List<double[]> result = new ArrayList<>(polygon.size() + 1);
    for (int i = 0; i < polygon.size(); i++) {
      double[] a = polygon.get(i);
      double[] b = polygon.get((i + 1) % polygon.size());
      double da = (a[axis] - position) * side;
      double db = (b[axis] - position) * side;
      if (da >= 0) {
        result.add(a);
      }
      if ((da > 0 && db < 0) || (da < 0 && db > 0)) {
        double t = da / (da - db);
        result.add(new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t});
      }
    }
    return result;
  }

  private static double[][] corners(Quad quad) {
    return new double[][] {
      {quad.o.x, quad.o.y, quad.o.z},
      {quad.o.x + quad.xv.x, quad.o.y + quad.xv.y, quad.o.z + quad.xv.z},
      {quad.o.x + quad.xv.x + quad.yv.x, quad.o.y + quad.xv.y + quad.yv.y, quad.o.z + quad.xv.z + quad.yv.z},
      {quad.o.x + quad.yv.x, quad.o.y + quad.yv.y, quad.o.z + quad.yv.z},
    };
  }

  /** The bounds of a quad. */
  private static final class Box {
    final double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
    final double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};

    Box(Quad quad) {
      for (double[] corner : corners(quad)) {
        for (int axis = 0; axis < 3; axis++) {
          min[axis] = Math.min(min[axis], corner[axis]);
          max[axis] = Math.max(max[axis], corner[axis]);
        }
      }
    }

    /**
     * If the quad is parallel to a side of the block and just outside of it, tell how to move it onto it.
     *
     * @param shift Gets the movement
     * @return The distance or 0 if the quad stays where it is
     */
    double distanceIfNear(double[] shift) {
      for (int axis = 0; axis < 3; axis++) {
        if (max[axis] - min[axis] >= ON_BORDER) {
          continue;
        }
        double distance = Math.max(-min[axis], max[axis] - 1);
        int b = (axis + 1) % 3;
        int c = (axis + 2) % 3;
        if (distance > ON_BORDER && distance <= NEAR
          && min[b] < 1 && max[b] > 0 && min[c] < 1 && max[c] > 0) {
          shift[axis] = min[axis] < 0 ? distance : -distance;
          return distance;
        }
      }
      return 0;
    }
  }
}
