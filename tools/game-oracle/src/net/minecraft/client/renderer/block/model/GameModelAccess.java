package net.minecraft.client.renderer.block.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.math.Transformation;
import net.minecraft.util.GsonHelper;
import net.neoforged.neoforge.client.model.ExtendedBlockModelDeserializer;
import net.neoforged.neoforge.common.util.TransformationHelper;

import java.io.StringReader;

/** Lives in the game's package to use the package-private deserializer constructors (the access transformers of NeoForge are not applied in this harness). */
public class GameModelAccess {
  public static final Gson GSON = gson(new BlockModel.Deserializer());
  /** With what NeoForge adds to the format: loaders, transforms and visibility. */
  public static final Gson EXTENDED = gson(new ExtendedBlockModelDeserializer());

  private static Gson gson(BlockModel.Deserializer models) {
    return new GsonBuilder()
    .registerTypeAdapter(BlockModel.class, models)
    .registerTypeAdapter(Transformation.class, new TransformationHelper.Deserializer())
    .registerTypeAdapter(BlockElement.class, new BlockElement.Deserializer())
    .registerTypeAdapter(BlockElementFace.class, new BlockElementFace.Deserializer())
    .registerTypeAdapter(BlockFaceUV.class, new BlockFaceUV.Deserializer())
    .registerTypeAdapter(ItemTransform.class, new ItemTransform.Deserializer())
    .registerTypeAdapter(ItemTransforms.class, new ItemTransforms.Deserializer())
    .registerTypeAdapter(ItemOverride.class, new ItemOverride.Deserializer())
    .create();
  }

  public static BlockModel parse(String json) {
    return GsonHelper.fromJson(GSON, new StringReader(json), BlockModel.class);
  }
}
