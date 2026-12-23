package net.minecraft.client.resources.model;

import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.resources.ResourceLocation;

/**
 * Stands in for the class of the game, which only works in a running game. The models compare their root with these
 * two, and none of the models here is one of them.
 */
public class ModelBakery {
  public static final ResourceLocation MISSING_MODEL_LOCATION = ResourceLocation.withDefaultNamespace("builtin/missing");
  public static final BlockModel GENERATION_MARKER = null;
  public static final BlockModel BLOCK_ENTITY_MARKER = null;
}
