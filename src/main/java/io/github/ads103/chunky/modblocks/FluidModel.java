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
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;

/**
 * The shape of the fluids of mods, which the game makes with code. Next to the same fluid there is no side, and
 * below it the fluid fills the whole block. Unlike in the game the surface of a fluid that flows is not a slope, it
 * has steps.
 */
final class FluidModel {
  private FluidModel() {
  }

  /**
   * @param block The name of the block
   * @param name  The texture that is in the model of the block, for its particles
   * @param level 0 for a source, 1 to 7 for how far it flowed, 8 and more for a fluid that falls
   * @return null if there is no texture
   */
  static ModBaker.Baked bake(ResourceLocation block, ResourceLocation name, int level) {
    Tint tint = Tint.NONE;
    if (name.namespace.equals(ResourceLocation.DEFAULT_NAMESPACE)) {
      // Many mods have just the model of water here. Maybe there is a texture with the name of the block.
      ResourceLocation own = ModAssets.findTexture(block);
      if (own != null && own.path.matches(".*(still|source|fluid|liquid).*")) {
        name = own;
      } else if (name.path.contains("water")) {
        tint = Tint.BIOME_WATER;
      }
    }
    Texture still = ModTextures.get(name);
    if (still == ModTextures.MISSING) {
      return null;
    }
    Texture side = still;
    double part = 1;
    for (String flowing : new String[] {name.path.replace("still", "flow"), name.path.replace("still", "flowing"),
        name.path.replace("source", "flowing")}) {
      ResourceLocation location = new ResourceLocation(name.namespace, flowing);
      if (!location.equals(name) && ModAssets.read(location.assetPath("textures", ".png")) != null) {
        // The texture for the sides is twice as large, so that it can be turned on the surface.
        side = ModTextures.get(location);
        part = side.getWidth() >= still.getWidth() * 2 ? 0.5 : 1;
        break;
      }
    }

    ModBaker.Baked baked = new ModBaker.Baked();
    double height = (level > 0 && level < 8 ? 8 - level : 8) / 9.0;
    add(baked, still, tint, ContextTexture.FluidFace.SURFACE, new Quad(new Vector3(0, height, 1), new Vector3(1, height, 1),
      new Vector3(0, height, 0), new Vector4(0, 1, 0, 1)));
    add(baked, still, tint, ContextTexture.FluidFace.SURFACE, new Quad(new Vector3(0, height, 0), new Vector3(1, height, 0),
      new Vector3(0, height, 1), new Vector4(0, 1, 1, 0)));
    add(baked, still, tint, ContextTexture.FluidFace.BOTTOM, new Quad(new Vector3(0, 0, 0), new Vector3(1, 0, 0),
      new Vector3(0, 0, 1), new Vector4(0, 1, 0, 1)));
    double[][] corners = {{0, 1, 1, 1}, {1, 1, 1, 0}, {1, 0, 0, 0}, {0, 0, 0, 1}};
    for (double[] c : corners) {
      for (int i = 0; i < 2; i++) {
        double y0 = i == 0 ? 0 : height;
        double y1 = i == 0 ? height : 1;
        add(baked, side, tint, i == 0 ? ContextTexture.FluidFace.SIDE : ContextTexture.FluidFace.SIDE_BELOW_FLUID,
          new Quad(new Vector3(c[0], y0, c[1]), new Vector3(c[2], y0, c[3]), new Vector3(c[0], y1, c[1]),
            new Vector4(0, part, 1 - part + y0 * part, 1 - part + y1 * part)));
      }
    }
    return baked;
  }

  private static void add(ModBaker.Baked baked, Texture texture, Tint tint, ContextTexture.FluidFace face, Quad quad) {
    baked.add(ModBaker.shared(quad), ContextTexture.fluid(texture, face, quad), tint);
  }
}
