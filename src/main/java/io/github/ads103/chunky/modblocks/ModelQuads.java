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

import se.llbit.chunky.block.AbstractModelBlock;
import se.llbit.chunky.block.Block;
import se.llbit.chunky.model.AABBModel;
import se.llbit.chunky.model.BlockModel;
import se.llbit.chunky.model.QuadModel;
import se.llbit.chunky.model.Tint;
import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.chunky.resources.Texture;
import se.llbit.math.AABB;
import se.llbit.math.Quad;
import se.llbit.math.Ray;
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;

/**
 * Turns the blocks that Chunky has built in into quads, so that they can share a cell with a part of a mod
 * block.
 */
final class ModelQuads {
  private ModelQuads() {
  }

  /**
   * @return The quads of the block in the order in which they are drawn (the last one is on top), or null
   * if the block does more than to draw a model
   */
  static ModBaker.Baked of(Block block) {
    if (!(block instanceof AbstractModelBlock) || !inheritsIntersect(block, AbstractModelBlock.class)) {
      return null;
    }
    BlockModel model = ((AbstractModelBlock) block).getModel();
    if (model instanceof QuadModel && inheritsIntersect(model, QuadModel.class)) {
      return of((QuadModel) model);
    }
    if (model instanceof AABBModel && inheritsIntersect(model, AABBModel.class)) {
      return of((AABBModel) model);
    }
    return null;
  }

  private static boolean inheritsIntersect(Object object, Class<?> from) {
    try {
      return object.getClass().getMethod("intersect", Ray.class, Scene.class).getDeclaringClass() == from;
    } catch (NoSuchMethodException e) {
      return false;
    }
  }

  private static ModBaker.Baked of(QuadModel model) {
    ModBaker.Baked result = new ModBaker.Baked();
    Quad[] quads = model.getQuads();
    Texture[] textures = model.getTextures();
    Tint[] tints = model.getTints();
    // The first of two quads in the same place is the one that Chunky draws.
    for (int i = quads.length - 1; i >= 0; i--) {
      result.add(quads[i], textures[i], tints == null || tints[i] == null ? Tint.NONE : tints[i]);
    }
    return result;
  }

  private static ModBaker.Baked of(AABBModel model) {
    ModBaker.Baked result = new ModBaker.Baked();
    AABB[] boxes = model.getBoxes();
    Texture[][] textures = model.getTextures();
    Tint[][] tints = model.getTints();
    AABBModel.UVMapping[][] mappings = model.getUVMapping();
    for (int i = boxes.length - 1; i >= 0; i--) {
      for (int face = 0; face < 6; face++) {
        if (textures[i][face] == null) {
          continue;
        }
        Tint tint = tints == null || tints[i] == null ? null : tints[i][face];
        AABBModel.UVMapping mapping = mappings == null || mappings[i] == null ? null : mappings[i][face];
        Quad quad = face(boxes[i], face, mapping == null ? AABBModel.UVMapping.NONE : mapping);
        if (quad != null) {
          result.add(quad, textures[i][face], tint == null ? Tint.NONE : tint);
        }
      }
    }
    return result;
  }

  /** One side of a box, in the order of the textures: north, east, south, west, top, bottom. */
  private static Quad face(AABB b, int face, AABBModel.UVMapping mapping) {
    // The corner with the lowest u and v, the ends of the edges on which only u and only v grow, and
    // the texture coordinates of the corner and the ends (the same as in AABB.intersect).
    Vector3 corner;
    Vector3 uEnd;
    Vector3 vEnd;
    double u0;
    double u1;
    double v0;
    double v1;
    switch (face) {
      case 0: // north
        corner = new Vector3(b.xmax, b.ymin, b.zmin);
        uEnd = new Vector3(b.xmin, b.ymin, b.zmin);
        vEnd = new Vector3(b.xmax, b.ymax, b.zmin);
        u0 = 1 - b.xmax;
        u1 = 1 - b.xmin;
        v0 = b.ymin;
        v1 = b.ymax;
        break;
      case 1: // east
        corner = new Vector3(b.xmax, b.ymin, b.zmax);
        uEnd = new Vector3(b.xmax, b.ymin, b.zmin);
        vEnd = new Vector3(b.xmax, b.ymax, b.zmax);
        u0 = 1 - b.zmax;
        u1 = 1 - b.zmin;
        v0 = b.ymin;
        v1 = b.ymax;
        break;
      case 2: // south
        corner = new Vector3(b.xmin, b.ymin, b.zmax);
        uEnd = new Vector3(b.xmax, b.ymin, b.zmax);
        vEnd = new Vector3(b.xmin, b.ymax, b.zmax);
        u0 = b.xmin;
        u1 = b.xmax;
        v0 = b.ymin;
        v1 = b.ymax;
        break;
      case 3: // west
        corner = new Vector3(b.xmin, b.ymin, b.zmin);
        uEnd = new Vector3(b.xmin, b.ymin, b.zmax);
        vEnd = new Vector3(b.xmin, b.ymax, b.zmin);
        u0 = b.zmin;
        u1 = b.zmax;
        v0 = b.ymin;
        v1 = b.ymax;
        break;
      case 4: // top
        corner = new Vector3(b.xmin, b.ymax, b.zmax);
        uEnd = new Vector3(b.xmax, b.ymax, b.zmax);
        vEnd = new Vector3(b.xmin, b.ymax, b.zmin);
        u0 = b.xmin;
        u1 = b.xmax;
        v0 = 1 - b.zmax;
        v1 = 1 - b.zmin;
        break;
      default: // bottom
        corner = new Vector3(b.xmin, b.ymin, b.zmin);
        uEnd = new Vector3(b.xmax, b.ymin, b.zmin);
        vEnd = new Vector3(b.xmin, b.ymin, b.zmax);
        u0 = b.xmin;
        u1 = b.xmax;
        v0 = b.zmin;
        v1 = b.zmax;
        break;
    }

    // Like AABBModel.intersectFace. A quarter turn swaps the edges on which u and v grow.
    switch (mapping) {
      case ROTATE_90:
        return quad(corner, vEnd, uEnd, 1 - v0, 1 - v1, u0, u1, true);
      case ROTATE_180:
        return quad(corner, uEnd, vEnd, 1 - u0, 1 - u1, 1 - v0, 1 - v1, false);
      case ROTATE_270:
        return quad(corner, vEnd, uEnd, v0, v1, 1 - u0, 1 - u1, true);
      case FLIP_U:
        return quad(corner, uEnd, vEnd, 1 - u0, 1 - u1, v0, v1, false);
      case FLIP_V:
        return quad(corner, uEnd, vEnd, u0, u1, 1 - v0, 1 - v1, false);
      default:
        return quad(corner, uEnd, vEnd, u0, u1, v0, v1, false);
    }
  }

  /** @param swapped True if the edges are the other way around, then the quad would face inwards */
  private static Quad quad(Vector3 corner, Vector3 xEnd, Vector3 yEnd, double u0, double u1, double v0,
      double v1, boolean swapped) {
    Vector3 x = new Vector3();
    Vector3 y = new Vector3();
    x.sub(xEnd, corner);
    y.sub(yEnd, corner);
    if (x.lengthSquared() < 1e-12 || y.lengthSquared() < 1e-12) {
      return null; // a flat box
    }
    if (!swapped) {
      return new Quad(corner, xEnd, yEnd, new Vector4(u0, u1, v0, v1));
    }
    // Start at the other end of the x axis and walk back.
    Vector3 opposite = new Vector3(xEnd);
    opposite.add(y);
    return new Quad(xEnd, corner, opposite, new Vector4(u1, u0, v0, v1));
  }
}
