package net.minecraft.client.renderer.block.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.util.GsonHelper;

import java.io.StringReader;

/** Lives in the game's package to use the package-private deserializer constructors (the access transformers of NeoForge are not applied in this harness). */
public class GameModelAccess {
  public static final Gson GSON = new GsonBuilder()
    .registerTypeAdapter(BlockModel.class, new BlockModel.Deserializer())
    .registerTypeAdapter(BlockElement.class, new BlockElement.Deserializer())
    .registerTypeAdapter(BlockElementFace.class, new BlockElementFace.Deserializer())
    .registerTypeAdapter(BlockFaceUV.class, new BlockFaceUV.Deserializer())
    .registerTypeAdapter(ItemTransform.class, new ItemTransform.Deserializer())
    .registerTypeAdapter(ItemTransforms.class, new ItemTransforms.Deserializer())
    .registerTypeAdapter(ItemOverride.class, new ItemOverride.Deserializer())
    .create();

  public static BlockModel parse(String json) {
    return GsonHelper.fromJson(GSON, new StringReader(json), BlockModel.class);
  }
}
