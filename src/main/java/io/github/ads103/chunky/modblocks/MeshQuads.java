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
import se.llbit.chunky.resources.BitmapImage;
import se.llbit.chunky.resources.Texture;
import se.llbit.math.Quad;
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Turns triangles with textures into quads. A quad of Chunky is a rectangle with a texture that is parallel to its
 * sides, but 3D models have all kinds of shapes.
 *
 * <p>Triangles next to each other are one shape if they are in the same plane and the texture goes on from one to
 * the other. If the shape is a rectangle and the texture is parallel to it, it is a quad. Around all others goes a
 * rectangle with a texture that is made for it, which is transparent outside of the shape.
 */
final class MeshQuads {
  /** Pixels for the length of a block in the textures that are made here. */
  private static final int PIXELS = 128;
  private static final int MAX_PIXELS = 256;
  /** Two places are the same if they are closer than this, in blocks. For textures: in widths of the texture. */
  private static final double NEAR = 1e-3;
  /** How many of the longest sides of a shape are tried as a side of the rectangle. */
  private static final int SIDES = 6;

  /** @param v Counts from the bottom of the texture */
  private record Corner(double x, double y, double z, double u, double v) {
    double dot(double[] vector) {
      return x * vector[0] + y * vector[1] + z * vector[2];
    }
  }

  private record Side(Set<Corner> ends, Texture texture, Tint tint) {
  }

  private record Triangle(int number, Corner[] corners, double[] normal, double area, Texture texture, Tint tint) {
    Side side(int i) {
      return new Side(Set.of(corners[i], corners[(i + 1) % 3]), texture, tint);
    }
  }

  private record Shape(Plane plane, List<Triangle> triangles) {
    int number() {
      return triangles.stream().mapToInt(Triangle::number).min().orElse(0);
    }
  }

  private record Cut(Texture texture, int columns, int rows, List<Long> shape) {
  }

  private static final Map<Cut, Texture> cutTextures = new ConcurrentHashMap<>();

  private final List<Triangle> triangles = new ArrayList<>();

  static void reset() {
    cutTextures.clear();
  }

  /**
   * @param corners x, y and z in blocks, u and v from 0 to 1, v counts from the top like in the game. One sees the
   *                front if they go around counterclockwise. A shape that isn't flat is folded along the line from
   *                the first to the third.
   */
  void add(Texture texture, Tint tint, double[]... corners) {
    Corner[] points = new Corner[corners.length];
    for (int i = 0; i < corners.length; i++) {
      double[] c = corners[i];
      points[i] = new Corner(c[0] + 0.0, c[1] + 0.0, c[2] + 0.0, c[3] + 0.0, 1 - c[4] + 0.0);
    }
    for (int i = 1; i + 1 < points.length; i++) {
      double[] normal = cross(difference(points[i], points[0]), difference(points[i + 1], points[0]));
      double length = Math.sqrt(dot(normal, normal));
      if (length > 1e-9) {
        triangles.add(new Triangle(triangles.size(), new Corner[] {points[0], points[i], points[i + 1]},
          scaled(normal, 1 / length), length / 2, texture, tint));
      }
    }
  }

  /** @return True if the sides are at right angles. Chunky can't show a texture on others. */
  static boolean isRectangle(Quad quad) {
    double cos = quad.xv.dot(quad.yv);
    return cos * cos < 1e-8 * quad.xv.lengthSquared() * quad.yv.lengthSquared();
  }

  /** Add a quad that is not a rectangle. */
  void add(Texture texture, Tint tint, Quad quad) {
    double[][] corners = new double[4][];
    for (int i = 0; i < 4; i++) {
      // around the quad: 0 0, 1 0, 1 1, 0 1
      int x = i == 1 || i == 2 ? 1 : 0;
      int y = i / 2;
      corners[i] = new double[] {quad.o.x + quad.xv.x * x + quad.yv.x * y, quad.o.y + quad.xv.y * x + quad.yv.y * y,
        quad.o.z + quad.xv.z * x + quad.yv.z * y, quad.uv.x + quad.uv.y * x, 1 - quad.uv.z - quad.uv.w * y};
    }
    add(texture, tint, corners);
  }

  /** Add the quads for all triangles to a model. */
  void addTo(ModBaker.Baked baked) {
    Map<Side, List<Triangle>> bySide = new HashMap<>();
    for (Triangle triangle : triangles) {
      for (int i = 0; i < 3; i++) {
        bySide.computeIfAbsent(triangle.side(i), side -> new ArrayList<>(2)).add(triangle);
      }
    }
    // The position of a plane is known best from its largest triangle.
    List<Triangle> largestFirst = new ArrayList<>(triangles);
    largestFirst.sort(Comparator.comparingDouble(Triangle::area).reversed());
    boolean[] used = new boolean[triangles.size()];
    List<Shape> shapes = new ArrayList<>();
    for (Triangle triangle : largestFirst) {
      if (!used[triangle.number]) {
        shapes.add(shapeAround(triangle, bySide, used));
      }
    }
    shapes.sort(Comparator.comparingInt(Shape::number));
    for (Shape shape : shapes) {
      addShape(baked, shape);
    }
  }

  private static Shape shapeAround(Triangle first, Map<Side, List<Triangle>> bySide, boolean[] used) {
    Shape shape = new Shape(new Plane(first), new ArrayList<>());
    Deque<Triangle> found = new ArrayDeque<>();
    found.add(first);
    used[first.number] = true;
    while (!found.isEmpty()) {
      Triangle triangle = found.remove();
      shape.triangles.add(triangle);
      for (int i = 0; i < 3; i++) {
        for (Triangle next : bySide.get(triangle.side(i))) {
          if (!used[next.number] && shape.plane.contains(next)) {
            used[next.number] = true;
            found.add(next);
          }
        }
      }
    }
    return shape;
  }

  /** The plane of a triangle, with positions in blocks from its first corner, and how the texture is on it. */
  private static final class Plane {
    final Corner origin;
    final double[] normal;
    final double[] x;
    final double[] y;
    /** How much u and v grow along x and y. */
    final double ux;
    final double uy;
    final double vx;
    final double vy;

    Plane(Triangle triangle) {
      Corner[] c = triangle.corners;
      origin = c[0];
      normal = triangle.normal;
      double[] side = difference(c[1], c[0]);
      x = scaled(side, 1 / Math.sqrt(dot(side, side)));
      y = cross(normal, x);
      double x1 = x(c[1]);
      double x2 = x(c[2]);
      double y2 = y(c[2]);
      ux = (c[1].u - origin.u) / x1;
      uy = (c[2].u - origin.u - ux * x2) / y2;
      vx = (c[1].v - origin.v) / x1;
      vy = (c[2].v - origin.v - vx * x2) / y2;
    }

    double x(Corner corner) {
      return corner.dot(x) - origin.dot(x);
    }

    double y(Corner corner) {
      return corner.dot(y) - origin.dot(y);
    }

    double u(double x, double y) {
      return origin.u + ux * x + uy * y;
    }

    double v(double x, double y) {
      return origin.v + vx * x + vy * y;
    }

    double[] point(double x, double y) {
      return new double[] {origin.x + this.x[0] * x + this.y[0] * y, origin.y + this.x[1] * x + this.y[1] * y,
        origin.z + this.x[2] * x + this.y[2] * y};
    }

    /** @return True if the triangle is in this plane, looks in the same direction and has the same texture there */
    boolean contains(Triangle triangle) {
      if (dot(triangle.normal, normal) < 0.99) {
        return false;
      }
      for (Corner corner : triangle.corners) {
        double px = x(corner);
        double py = y(corner);
        if (Math.abs(corner.dot(normal) - origin.dot(normal)) > NEAR
          || Math.abs(u(px, py) - corner.u) > NEAR || Math.abs(v(px, py) - corner.v) > NEAR) {
          return false;
        }
      }
      return true;
    }
  }

  /** A rectangle around a shape. Its first side goes in the direction (cos, sin) on the plane. */
  private static final class Rectangle {
    final Plane plane;
    final double cos;
    final double sin;
    double x0 = Double.POSITIVE_INFINITY;
    double x1 = Double.NEGATIVE_INFINITY;
    double y0 = Double.POSITIVE_INFINITY;
    double y1 = Double.NEGATIVE_INFINITY;

    Rectangle(Shape shape, double directionX, double directionY) {
      plane = shape.plane;
      double length = Math.hypot(directionX, directionY);
      cos = directionX / length;
      sin = directionY / length;
      for (Triangle triangle : shape.triangles) {
        for (Corner corner : triangle.corners) {
          double x = along(corner);
          double y = across(corner);
          x0 = Math.min(x0, x);
          x1 = Math.max(x1, x);
          y0 = Math.min(y0, y);
          y1 = Math.max(y1, y);
        }
      }
    }

    double along(Corner corner) {
      return plane.x(corner) * cos + plane.y(corner) * sin;
    }

    double across(Corner corner) {
      return plane.y(corner) * cos - plane.x(corner) * sin;
    }

    double width() {
      return x1 - x0;
    }

    double height() {
      return y1 - y0;
    }

    /** @param x From 0 to 1 along the first side */
    double u(double x, double y) {
      double along = x0 + width() * x;
      double across = y0 + height() * y;
      return plane.u(along * cos - across * sin, along * sin + across * cos);
    }

    double v(double x, double y) {
      double along = x0 + width() * x;
      double across = y0 + height() * y;
      return plane.v(along * cos - across * sin, along * sin + across * cos);
    }

    double[] point(double x, double y) {
      double along = x0 + width() * x;
      double across = y0 + height() * y;
      return plane.point(along * cos - across * sin, along * sin + across * cos);
    }

    /** @return True if u only changes along the first side and v only along the second */
    boolean isParallelToTexture() {
      return Math.abs(u(0, 1) - u(0, 0)) < NEAR && Math.abs(v(1, 0) - v(0, 0)) < NEAR;
    }

    /** Small is good, and so is a rectangle that does not go to places where the shape is not. */
    double cost(double[][] bounds) {
      double cost = width() * height();
      for (int axis = 0; axis < 3; axis++) {
        for (int corner = 0; corner < 4; corner++) {
          double position = point(corner & 1, corner >> 1)[axis];
          cost += Math.max(0, Math.max(bounds[0][axis] - position, position - bounds[1][axis]));
        }
      }
      return cost;
    }
  }

  private static void addShape(ModBaker.Baked baked, Shape shape) {
    Triangle first = shape.triangles.get(0);
    double area = shape.triangles.stream().mapToDouble(Triangle::area).sum();
    double[][] bounds = bounds(shape);
    Rectangle best = null;
    double bestCost = Double.POSITIVE_INFINITY;
    boolean isRectangle = false;
    for (double[] direction : directions(shape)) {
      Rectangle rectangle = new Rectangle(shape, direction[0], direction[1]);
      double size = rectangle.width() * rectangle.height();
      if (rectangle.isParallelToTexture() && size - area < NEAR * size) {
        best = rectangle;
        isRectangle = true;
        break;
      }
      double cost = rectangle.cost(bounds);
      if (cost < bestCost * (1 - 1e-6)) {
        best = rectangle;
        bestCost = cost;
      }
    }
    if (best == null || best.width() < 1e-6 || best.height() < 1e-6) {
      return;
    }
    Vector4 area4 = isRectangle ? new Vector4(best.u(0, 0), best.u(1, 0), best.v(0, 0), best.v(0, 1)) : new Vector4(0, 1, 0, 1);
    Quad quad = new Quad(vector(best.point(0, 0)), vector(best.point(1, 0)), vector(best.point(0, 1)), area4);
    baked.add(ModBaker.shared(quad), isRectangle ? first.texture : cut(shape, best), first.tint);
  }

  /** The directions that a side of the rectangle around a shape can have. The best ones for the texture are first. */
  private static List<double[]> directions(Shape shape) {
    Plane plane = shape.plane;
    List<double[]> directions = new ArrayList<>();
    directions.add(new double[] {plane.ux, plane.uy});
    directions.add(new double[] {plane.vy, -plane.vx});
    for (int axis = 0; axis < 3; axis++) {
      directions.add(new double[] {plane.x[axis], plane.y[axis]});
    }
    List<double[]> sides = new ArrayList<>();
    for (Triangle triangle : shape.triangles) {
      for (int i = 0; i < 3; i++) {
        Corner a = triangle.corners[i];
        Corner b = triangle.corners[(i + 1) % 3];
        sides.add(new double[] {plane.x(b) - plane.x(a), plane.y(b) - plane.y(a)});
      }
    }
    sides.sort(Comparator.comparingDouble(side -> -Math.hypot(side[0], side[1])));
    directions.addAll(sides.subList(0, Math.min(SIDES, sides.size())));
    // For a texture with a single color all directions are good.
    directions.removeIf(direction -> Math.hypot(direction[0], direction[1]) < 1e-6);
    return directions;
  }

  private static double[][] bounds(Shape shape) {
    double[][] bounds = {{1e9, 1e9, 1e9}, {-1e9, -1e9, -1e9}};
    for (Triangle triangle : shape.triangles) {
      for (Corner corner : triangle.corners) {
        double[] position = {corner.x, corner.y, corner.z};
        for (int axis = 0; axis < 3; axis++) {
          bounds[0][axis] = Math.min(bounds[0][axis], position[axis]);
          bounds[1][axis] = Math.max(bounds[1][axis], position[axis]);
        }
      }
    }
    return bounds;
  }

  /** Make the texture for a rectangle around a shape. */
  private static Texture cut(Shape shape, Rectangle rectangle) {
    Texture texture = shape.triangles.get(0).texture;
    BitmapImage from = texture.getBitmap();
    double[] u = {rectangle.u(0, 0), rectangle.u(1, 0) - rectangle.u(0, 0), rectangle.u(0, 1) - rectangle.u(0, 0)};
    double[] v = {rectangle.v(0, 0), rectangle.v(1, 0) - rectangle.v(0, 0), rectangle.v(0, 1) - rectangle.v(0, 0)};
    int columns = pixels(rectangle.width(), Math.hypot(u[1] * from.width, v[1] * from.height));
    int rows = pixels(rectangle.height(), Math.hypot(u[2] * from.width, v[2] * from.height));

    // The corners of the triangles, in pixels from the bottom left corner
    double[][] corners = new double[shape.triangles.size()][6];
    // The part of the texture that is on the shape
    double[] uRange = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
    double[] vRange = uRange.clone();
    List<Long> key = new ArrayList<>();
    Collections.addAll(key, rounded(u[0]), rounded(u[1]), rounded(u[2]), rounded(v[0]), rounded(v[1]), rounded(v[2]));
    for (int i = 0; i < corners.length; i++) {
      for (int corner = 0; corner < 3; corner++) {
        Corner c = shape.triangles.get(i).corners[corner];
        corners[i][corner * 2] = (rectangle.along(c) - rectangle.x0) / rectangle.width() * columns;
        corners[i][corner * 2 + 1] = (rectangle.across(c) - rectangle.y0) / rectangle.height() * rows;
        include(uRange, c.u);
        include(vRange, 1 - c.v);
        key.add(Math.round(corners[i][corner * 2] * 100));
        key.add(Math.round(corners[i][corner * 2 + 1] * 100));
      }
    }
    return cutTextures.computeIfAbsent(new Cut(texture, columns, rows, key), k -> {
      BitmapImage image = new BitmapImage(columns, rows);
      for (double[] triangle : corners) {
        int left = (int) Math.max(0, Math.min(triangle[0], Math.min(triangle[2], triangle[4])));
        int right = (int) Math.min(columns - 1, Math.max(triangle[0], Math.max(triangle[2], triangle[4])));
        int bottom = (int) Math.max(0, Math.min(triangle[1], Math.min(triangle[3], triangle[5])));
        int top = (int) Math.min(rows - 1, Math.max(triangle[1], Math.max(triangle[3], triangle[5])));
        for (int y = bottom; y <= top; y++) {
          for (int x = left; x <= right; x++) {
            if (touches(triangle, x + 0.5, y + 0.5)) {
              double px = (x + 0.5) / columns;
              double py = (y + 0.5) / rows;
              int column = pixel(u[0] + u[1] * px + u[2] * py, uRange, from.width);
              int row = pixel(1 - v[0] - v[1] * px - v[2] * py, vRange, from.height);
              image.setPixel(x, rows - 1 - y, from.getPixel(column, row));
            }
          }
        }
      }
      return new Texture(image);
    });
  }

  private static void include(double[] range, double value) {
    range[0] = Math.min(range[0], value);
    range[1] = Math.max(range[1], value);
  }

  /** @param range Pixels at the edge of the shape are a bit outside of it, they must not get what is next to it */
  private static int pixel(double position, double[] range, int size) {
    double inside = Math.max(range[0] + 1e-6, Math.min(range[1] - 1e-6, position));
    return Math.floorMod((int) Math.floor(inside * size), size);
  }

  /** @return True if a part of the pixel is in the triangle. If only its center would count, there were gaps. */
  private static boolean touches(double[] triangle, double x, double y) {
    for (int i = 0; i < 3; i++) {
      double ax = triangle[i * 2];
      double ay = triangle[i * 2 + 1];
      double dx = triangle[(i * 2 + 2) % 6] - ax;
      double dy = triangle[(i * 2 + 3) % 6] - ay;
      if (dx * (y - ay) - dy * (x - ax) + (Math.abs(dx) + Math.abs(dy)) * 0.5 < 1e-3) {
        return false;
      }
    }
    return true;
  }

  private static int pixels(double length, double pixelsOfTexture) {
    return (int) Math.max(1, Math.min(MAX_PIXELS, Math.ceil(Math.max(length * PIXELS, pixelsOfTexture * 2) - NEAR)));
  }

  private static long rounded(double value) {
    return Math.round(value * 1e5);
  }

  /** What is on the border of the block shall be exactly there. */
  private static Vector3 vector(double[] point) {
    for (int axis = 0; axis < 3; axis++) {
      if (Math.abs(point[axis] - Math.rint(point[axis])) < 1e-5) {
        point[axis] = Math.rint(point[axis]);
      }
    }
    return new Vector3(point[0], point[1], point[2]);
  }

  private static double[] difference(Corner a, Corner b) {
    return new double[] {a.x - b.x, a.y - b.y, a.z - b.z};
  }

  private static double[] scaled(double[] a, double factor) {
    return new double[] {a[0] * factor, a[1] * factor, a[2] * factor};
  }

  private static double[] cross(double[] a, double[] b) {
    return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
  }

  private static double dot(double[] a, double[] b) {
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
  }
}
