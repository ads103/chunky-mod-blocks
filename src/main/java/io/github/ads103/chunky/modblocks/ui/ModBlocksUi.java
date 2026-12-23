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
package io.github.ads103.chunky.modblocks.ui;

import io.github.ads103.chunky.modblocks.ModContext;
import se.llbit.chunky.main.Chunky;
import se.llbit.chunky.ui.render.RenderControlsTab;
import se.llbit.chunky.ui.render.RenderControlsTabTransformer;

import java.util.ArrayList;
import java.util.List;

/** Adds the tab with the settings to the render controls. Kept apart so JavaFX is loaded lazily. */
public final class ModBlocksUi {
  private ModBlocksUi() {
  }

  public static void install(Chunky chunky, ModContext context) {
    RenderControlsTabTransformer previous = chunky.getRenderControlsTabTransformer();
    chunky.setRenderControlsTabTransformer(tabs -> {
      // Call the previous transformer first so other plugins keep working.
      List<RenderControlsTab> transformed = new ArrayList<>(previous.apply(tabs));
      MaterialsList materials = MaterialsList.find(transformed);
      if (materials != null) {
        materials.listen();
      }
      transformed.add(new ModBlocksTab(chunky, context));
      return transformed;
    });
  }
}
