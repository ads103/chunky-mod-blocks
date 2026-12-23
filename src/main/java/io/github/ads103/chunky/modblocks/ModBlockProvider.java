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

import se.llbit.chunky.block.Block;
import se.llbit.chunky.block.BlockProvider;
import se.llbit.chunky.entity.Entity;
import se.llbit.log.Log;
import se.llbit.math.Vector3;
import se.llbit.nbt.CompoundTag;
import se.llbit.nbt.Tag;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Provides the blocks of mods, drawn with the block state files and models of the mod.
 *
 * <p>Blocks of the {@code minecraft} namespace are left to the other providers, and so are blocks
 * of namespaces that no mod source provides (those are drawn as unknown blocks).
 */
public class ModBlockProvider implements BlockProvider {
  private final ModContext context;
  private final boolean includeMinecraft;
  private final Placements placements = new Placements(this);

  public ModBlockProvider(ModContext context) {
    this(context, false);
  }

  /**
   * @param context          Decides which mods are used. May be null if {@link ModAssets} is
   *                         configured by hand.
   * @param includeMinecraft Also draw the blocks of the game with their models, instead of leaving
   *                         them to the other providers. This is for testing the model loading
   *                         against the blocks that Chunky has built in.
   */
  public ModBlockProvider(ModContext context, boolean includeMinecraft) {
    this.context = context;
    this.includeMinecraft = includeMinecraft;
  }

  @Override
  public Block getBlockByTag(String name, Tag tag) {
    int colon = name.indexOf(':');
    if (colon <= 0) {
      return null;
    }
    if (Overhang.hasParts(tag)) {
      return forScene(placements.overhang().combine(tag));
    }
    String namespace = name.substring(0, colon);
    if (namespace.equals(ResourceLocation.DEFAULT_NAMESPACE) && !includeMinecraft) {
      // Most blocks are these, so leave them to the other providers before doing anything else.
      return null;
    }
    if (context != null) {
      context.sync();
    }
    if (!namespace.equals(ResourceLocation.DEFAULT_NAMESPACE) && !ModAssets.hasNamespace(namespace)) {
      if (context != null) {
        context.noteUnknownNamespace(namespace);
      }
      return null;
    }

    ModBlockStates.Definition definition = ModBlockStates.get(ResourceLocation.parse(name));
    if (definition == null || definition.isEmpty()) {
      return null;
    }

    Map<String, String> properties = WorldBlock.properties(tag);
    // The game leaves this to the code of each block. Leaves have this property, and all their sides are drawn.
    ModBaker.InnerSides innerSides = ModAssets.isGlass(name) ? ModBaker.InnerSides.HIDDEN
      : properties.containsKey("persistent") ? ModBaker.InnerSides.DRAWN : ModBaker.InnerSides.HIDDEN_IF_TRANSLUCENT;
    List<ModBaker.Baked> models = bake(name, definition, properties);
    boolean isSign = models.size() == 1 && models.get(0).sign != null;
    CompoundTag text = isSign ? SignText.read(tag) : null;
    int[] looks = Looks.read(tag);
    ModelCells cells;
    if (text != null) {
      cells = ModelCells.split(SignText.addTo(models.get(0), text));
    } else if (looks != null && models.size() == 1 && models.get(0).fluid != null) {
      cells = ModelCells.split(models.get(0).fluid.bake(looks[0]));
    } else {
      cells = ModBaker.combine(models, innerSides);
      if (looks != null) {
        cells = ModBaker.withLooks(cells, looks);
      }
    }
    if (cells.own().approximated) {
      ModModels.warnOnce("Block " + name + " is only approximated by a cube");
      if (context != null) {
        context.noteApproximated(name);
      }
    }

    StringBuilder description = new StringBuilder();
    for (Map.Entry<String, String> property : properties.entrySet()) {
      if (description.length() > 0) {
        description.append(", ");
      }
      description.append(property.getKey()).append("=").append(property.getValue());
    }
    // Every block state gets its own block because blocks can be changed afterwards (waterlogging).
    LightLevels.Guess light = context == null ? null : context.lightOf(stateName(name, properties));
    ModBlock block = new ModBlock(name, cells, description.toString(), tag, new Placement(light));
    if (light != null) {
      block.setLightLevel(light.level());
    }
    if (isSign && text == null) {
      block.setSign();
    }
    return forScene(block);
  }

  private static List<ModBaker.Baked> bake(String name, ModBlockStates.Definition definition,
      Map<String, String> properties) {
    if (definition.athena() != null) {
      return Collections.singletonList(definition.athena().bake(properties));
    }
    List<ModBlockStates.ModelRef> models = definition.select(properties);
    List<ModBaker.Baked> baked = new ArrayList<>(models.size());
    for (ModBlockStates.ModelRef model : models) {
      try {
        baked.add(ModBaker.bake(name, model));
      } catch (RuntimeException e) {
        Log.warn("Could not load model " + model.model + " of block " + name, e);
      }
    }
    // A model that is just a cube can also be there only for the particles, the game does not draw it then.
    if (baked.stream().allMatch(model -> model.placeholder || model.fullOpaqueCube)) {
      ModBaker.Baked shape = baked.isEmpty() ? null : ModBaker.bakeByCode(name, properties, baked.get(0));
      if (shape != null) {
        return Collections.singletonList(shape);
      }
    }
    baked.forEach(model -> ModBaker.logProblem(name, model));
    return baked;
  }

  /** Name of a block state like the game writes it, but with the properties in alphabetical order. */
  static String stateName(String name, Map<String, String> properties) {
    if (properties.isEmpty()) {
      return name;
    }
    StringBuilder state = new StringBuilder(name);
    char separator = '[';
    for (Map.Entry<String, String> property : new TreeMap<>(properties).entrySet()) {
      state.append(separator).append(property.getKey()).append('=').append(property.getValue());
      separator = ',';
    }
    return state.append(']').toString();
  }

  /** Follows one block state while the chunks of a scene are loaded. */
  private final class Placement implements ModBlock.PlacementListener {
    private LightLevels.Guess light;
    private boolean first = true;

    Placement(LightLevels.Guess light) {
      this.light = light;
    }

    @Override
    public Collection<Entity> onPlaced(ModBlock block, Vector3 position) {
      if (light != null) {
        boolean sure = light.look(position);
        block.setLightLevel(light.level());
        if (sure) {
          light = null;
        }
      }
      boolean unfinished = !block.cells().outside().isEmpty() || !block.cells().contextTextures().isEmpty();
      if (unfinished) {
        placements.add(block, position);
      } else if (light == null) {
        block.stopListening();
      }
      if (!first) {
        return Collections.emptyList();
      }
      first = false;
      forScene(block);
      return unfinished ? Collections.singletonList(placements.trigger(position)) : Collections.emptyList();
    }
  }

  /** Blocks are also made for the map. Those of the scene get material settings. */
  private Block forScene(Block block) {
    if (block instanceof ModBlock && context != null && context.isLoadingScene()) {
      ModMaterials.register(block);
    }
    return block;
  }

  @Override
  public Collection<String> getSupportedBlocks() {
    // The blocks of mods are not known in advance.
    return Collections.emptyList();
  }
}
