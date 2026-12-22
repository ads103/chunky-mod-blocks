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

import io.github.ads103.chunky.modblocks.ui.ModBlocksUi;
import se.llbit.chunky.Plugin;
import se.llbit.chunky.main.Chunky;
import se.llbit.log.Log;

/**
 * Draws the blocks of mods (NeoForge or Forge) with the block states, models and textures from the
 * mod jars, instead of as unknown blocks.
 */
public class ModBlocksPlugin implements Plugin {
  @Override
  public void attach(Chunky chunky) {
    ModContext context = new ModContext(chunky);
    // Blocks of the game are not handled by this provider, so it does not matter that the provider
    // that is registered last is asked first.
    chunky.registerBlockProvider(new ModBlockProvider(context));

    try {
      ModBlocksUi.install(chunky, context);
    } catch (LinkageError e) {
      // Chunky was started without JavaFX (headless). The settings still work from the scene file.
      Log.info("Mod blocks: no user interface available, using the scene and Chunky settings only");
    }
  }
}
