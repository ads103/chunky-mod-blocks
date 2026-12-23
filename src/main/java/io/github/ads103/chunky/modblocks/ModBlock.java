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
import se.llbit.chunky.entity.Entity;
import se.llbit.chunky.model.QuadModel;
import se.llbit.chunky.model.Tint;
import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.chunky.resources.Texture;
import se.llbit.math.Quad;
import se.llbit.math.Ray;
import se.llbit.math.Vector3;
import se.llbit.nbt.CompoundTag;
import se.llbit.nbt.Tag;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;

/**
 * A block of a mod that is drawn with the models of its block state file.
 */
public class ModBlock extends AbstractModelBlock {
  /** Is told where the blocks of a scene are while Chunky loads them. */
  interface PlacementListener {
    /**
     * Called each time Chunky puts the block into the scene, until {@link ModBlock#stopListening()}.
     *
     * @param position Position in the world
     * @return Entities to add to the scene
     */
    Collection<Entity> onPlaced(ModBlock block, Vector3 position);
  }

  private final String description;
  private final boolean approximated;
  private final ModelCells cells;
  private final Tag tag;
  private PlacementListener listener;
  private boolean isSign = false;

  /**
   * @param tag      The tag of the block in the world. May be null if the block is not placed.
   * @param listener May be null
   */
  ModBlock(String name, ModelCells cells, String description, Tag tag, PlacementListener listener) {
    super(name, cells.own().textures.isEmpty() ? ModTextures.MISSING : cells.own().textures.get(0));
    this.description = description;
    this.approximated = cells.own().approximated;
    this.cells = cells;
    this.tag = tag;
    this.listener = listener;
    this.model = cells.model();
    if (cells.own().fullOpaqueCube) {
      // The block fills its cell and light can not pass through it. Chunky uses this to not
      // render blocks that are completely enclosed.
      opaque = true;
      solid = true;
    }
    if (cells.own().quads.isEmpty()) {
      // Nothing is drawn (for example a multipart block without any matching part).
      invisible = true;
    }
  }

  @Override
  public String description() {
    return description;
  }

  /**
   * @return True if the block could not be drawn with its model and a cube is drawn instead (the
   * model needs code of the mod, or the model could not be found).
   */
  public boolean isApproximated() {
    return approximated;
  }

  /** @return The model of the block, including what is outside of its cell. */
  ModelCells cells() {
    return cells;
  }

  /** @return The tag that this block was made from */
  Tag tag() {
    return tag;
  }

  // Chunky has no event for a block that is put into the scene, but it asks each block for entities. The
  // block itself stays in the scene as it is.

  @Override
  public boolean hasEntities() {
    return listener != null;
  }

  @Override
  public Collection<Entity> createEntities(Vector3 position) {
    return listener == null ? Collections.emptyList() : listener.onPlaced(this, position);
  }

  @Override
  public boolean isReplacedByEntities() {
    return false;
  }

  /** This is a sign without a text. If there is a text in the world, the block gets another tag with the text. */
  void setSign() {
    isSign = true;
  }

  @Override
  public boolean isModifiedByBlockEntity() {
    return isSign;
  }

  @Override
  public Tag getNewTagWithBlockEntity(Tag blockTag, CompoundTag entityTag) {
    CompoundTag text = SignText.of(entityTag);
    return text == null ? null : SignText.withText(blockTag, text);
  }

  /** @return True if this is the other block with a text */
  boolean isSignWithText(ModBlock other) {
    return other.isSign && name.equals(other.name) && SignText.read(tag) != null;
  }

  /** @param level Light that the block gives off in the game, from 0 to 15 */
  void setLightLevel(int level) {
    // Like the light sources of the game that Chunky knows.
    emittance = level / 15f;
  }

  /** The listener has seen enough of this block. */
  void stopListening() {
    listener = null;
  }

  /**
   * The quads of a mod block. Unlike {@link QuadModel} this lets a quad that is in the same plane as
   * a quad before it (for example a layer of glowing lights on top of a block) win over it, like it
   * does in the game, where the models are drawn in the order of their elements.
   *
   * <p>The quads are stored in reverse order, so that the first one wins. Other renderers (the OpenCL
   * plugin) only read the quads and do not call {@link #intersect}. They keep the first of two quads at
   * the same distance, like Chunky's own {@link Quad#intersect}, and get the right one this way.
   */
  static final class Model extends QuadModel {
    /** Distance below which two surfaces are the same surface. */
    private static final double COPLANAR = 1e-9;

    private final Quad[] quads;
    private final Texture[] textures;
    private final Tint[] tints;

    Model(ModBaker.Baked baked) {
      this.quads = baked.quads.toArray(new Quad[0]);
      this.textures = baked.textures.toArray(new Texture[0]);
      this.tints = baked.tints.toArray(new Tint[0]);
      Collections.reverse(Arrays.asList(quads));
      Collections.reverse(Arrays.asList(textures));
      Collections.reverse(Arrays.asList(tints));
    }

    @Override
    public Quad[] getQuads() {
      return quads;
    }

    @Override
    public Texture[] getTextures() {
      return textures;
    }

    @Override
    public Tint[] getTints() {
      return tints;
    }

    @Override
    public boolean intersect(Ray ray, Scene scene) {
      boolean hit = false;
      double nearest = Double.POSITIVE_INFINITY;
      float[] color = null;
      Tint tint = Tint.NONE;

      for (int i = 0; i < quads.length; ++i) {
        Quad quad = quads[i];
        // Quad.intersect only accepts hits closer than ray.t. A quad in the same plane as an earlier one
        // must not win because of a rounding error, so it has to be closer by more than the tolerance.
        ray.t = nearest - COPLANAR;
        if (quad.intersect(ray)) {
          float[] c = textures[i].getColor(ray.u, ray.v);
          if (c[3] > Ray.EPSILON) {
            nearest = ray.tNext;
            tint = tints[i];
            color = c;
            if (quad.doubleSided) {
              ray.orientNormal(quad.n);
            } else {
              ray.setNormal(quad.n);
            }
            hit = true;
          }
        }
      }
      ray.t = nearest;

      if (hit) {
        double px = ray.o.x - Math.floor(ray.o.x + ray.d.x * Ray.OFFSET) + ray.d.x * nearest;
        double py = ray.o.y - Math.floor(ray.o.y + ray.d.y * Ray.OFFSET) + ray.d.y * nearest;
        double pz = ray.o.z - Math.floor(ray.o.z + ray.d.z * Ray.OFFSET) + ray.d.z * nearest;
        if (px < E0 || px > E1 || py < E0 || py > E1 || pz < E0 || pz > E1) {
          // Parts of the model outside of the block are not drawn.
          return false;
        }
        ray.color.set(color);
        tint.tint(ray.color, ray, scene);
        ray.distance += nearest;
        ray.o.scaleAdd(nearest, ray.d);
      }
      return hit;
    }
  }
}
