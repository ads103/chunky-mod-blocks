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

import se.llbit.math.Quad;

import java.util.Arrays;
import java.util.Comparator;

/**
 * Boxes around the quads of a model, and boxes around those, so that a ray has to look at only a few of the quads.
 * 3D models can have more than a thousand.
 */
final class QuadBoxes {
  /** With fewer quads it is faster to look at all of them. */
  static final int MIN_QUADS = 64;
  /** A box with this many quads or less is not divided any more. */
  private static final int LEAF = 4;
  /** Makes the boxes a bit larger, because of rounding errors. */
  private static final double MARGIN = 1e-6;

  /** The numbers of the quads, in the order of the boxes. */
  final int[] quads;
  /** The part of these that is in each box. It is empty if there are other boxes in it, which follow it directly. */
  private final int[] first;
  private final int[] last;
  /** Which box is the next one that is not in this one. */
  private final int[] next;
  /** The smallest x, y and z of each box, and the largest. */
  private final double[] bounds;
  private int size = 0;

  QuadBoxes(Quad[] model) {
    int most = model.length * 2 - 1;
    first = new int[most];
    last = new int[most];
    next = new int[most];
    bounds = new double[most * 6];
    double[][] boxes = new double[model.length][];
    Integer[] order = new Integer[model.length];
    for (int i = 0; i < model.length; i++) {
      double[][] box = ModBaker.bounds(model[i]);
      boxes[i] = new double[] {box[0][0], box[0][1], box[0][2], box[1][0], box[1][1], box[1][2]};
      order[i] = i;
    }
    add(boxes, order, 0, order.length);
    quads = Arrays.stream(order).mapToInt(Integer::intValue).toArray();
  }

  private void add(double[][] boxes, Integer[] order, int from, int to) {
    int box = size++;
    double[] around = boxes[order[from]].clone();
    // The box is cut in half where the centers of the quads are the farthest apart.
    double[] low = new double[3];
    double[] high = new double[3];
    Arrays.fill(low, Double.POSITIVE_INFINITY);
    Arrays.fill(high, Double.NEGATIVE_INFINITY);
    for (int i = from; i < to; i++) {
      double[] other = boxes[order[i]];
      for (int axis = 0; axis < 3; axis++) {
        around[axis] = Math.min(around[axis], other[axis]);
        around[axis + 3] = Math.max(around[axis + 3], other[axis + 3]);
        low[axis] = Math.min(low[axis], other[axis] + other[axis + 3]);
        high[axis] = Math.max(high[axis], other[axis] + other[axis + 3]);
      }
    }
    for (int axis = 0; axis < 3; axis++) {
      bounds[box * 6 + axis] = around[axis] - MARGIN;
      bounds[box * 6 + axis + 3] = around[axis + 3] + MARGIN;
    }
    if (to - from <= LEAF) {
      first[box] = from;
      last[box] = to;
    } else {
      int longest = 0;
      for (int axis = 1; axis < 3; axis++) {
        longest = high[axis] - low[axis] > high[longest] - low[longest] ? axis : longest;
      }
      int axis = longest;
      Arrays.sort(order, from, to, Comparator.comparingDouble(quad -> boxes[quad][axis] + boxes[quad][axis + 3]));
      add(boxes, order, from, (from + to) >>> 1);
      add(boxes, order, (from + to) >>> 1, to);
    }
    next[box] = size;
  }

  int size() {
    return size;
  }

  /** @return Where the quads of a box begin in {@link #quads} */
  int first(int box) {
    return first[box];
  }

  /** @return Where they end */
  int last(int box) {
    return last[box];
  }

  /** @return The next box if the ray does not go through this one */
  int next(int box) {
    return next[box];
  }

  /**
   * @param x  Where the ray begins
   * @param ix 1 divided by the direction of the ray
   * @param end The part of the ray after this distance does not count
   */
  boolean isHit(int box, double x, double y, double z, double ix, double iy, double iz, double end) {
    int i = box * 6;
    double begin = -MARGIN;
    // If the ray is parallel to an axis some of this can be not a number. All comparisons are false then.
    double a = (bounds[i] - x) * ix;
    double b = (bounds[i + 3] - x) * ix;
    double near = a < b ? a : b;
    double far = a < b ? b : a;
    begin = near > begin ? near : begin;
    end = far < end ? far : end;
    a = (bounds[i + 1] - y) * iy;
    b = (bounds[i + 4] - y) * iy;
    near = a < b ? a : b;
    far = a < b ? b : a;
    begin = near > begin ? near : begin;
    end = far < end ? far : end;
    a = (bounds[i + 2] - z) * iz;
    b = (bounds[i + 5] - z) * iz;
    near = a < b ? a : b;
    far = a < b ? b : a;
    begin = near > begin ? near : begin;
    end = far < end ? far : end;
    return !(begin > end);
  }
}
