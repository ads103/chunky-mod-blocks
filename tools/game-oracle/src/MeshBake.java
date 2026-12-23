import com.google.common.collect.ImmutableMap;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.math.Transformation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.GameModelAccess;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.CompositeModel;
import net.neoforged.neoforge.client.model.ElementsModel;
import net.neoforged.neoforge.client.model.SeparateTransformsModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.GeometryLoaderManager;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.obj.ObjLoader;

import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Bakes block models with the model loaders of NeoForge themselves, for what {@link GameBake} can't do: models in
 * OBJ files, moved and turned models ("transform") and hidden parts ("visibility").
 *
 * usage: MeshBake <out.jsonl> <source>...      a source is a jar or a directory with an assets folder
 * Only models that use one of these are written. With -Dall=1 all models are.
 */
public class MeshBake {
  static class NamedSprite extends GameBake.StubSprite {
    ResourceLocation texture;
  }

  static final Map<ResourceLocation, NamedSprite> sprites = new HashMap<>();

  static final Function<Material, TextureAtlasSprite> SPRITES = material -> sprites.computeIfAbsent(material.texture(), name -> {
    try {
      NamedSprite sprite = (NamedSprite) GameBake.unsafe.allocateInstance(NamedSprite.class);
      sprite.texture = name;
      return sprite;
    } catch (InstantiationException e) {
      throw new RuntimeException(e);
    }
  });

  static final Map<String, Optional<BlockModel>> models = new HashMap<>();

  static BlockModel load(ResourceLocation id) {
    return models.computeIfAbsent(id.toString(), key -> {
      try {
        String json = id.getPath().startsWith("builtin/") ? "{}"
          : GameBake.read("assets/" + id.getNamespace() + "/models/" + id.getPath() + ".json");
        if (json == null) {
          return Optional.empty();
        }
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        removeRenderTypes(object);
        BlockModel model = GameModelAccess.EXTENDED.fromJson(object, BlockModel.class);
        model.name = key;
        return Optional.of(model);
      } catch (Throwable t) {
        GameBake.failed.add(key + ": " + t + (t.getCause() == null ? "" : ", " + t.getCause()));
        return Optional.empty();
      }
    }).orElse(null);
  }

  /** The list of these is only made when mods are loaded. */
  static void removeRenderTypes(JsonElement json) {
    if (json.isJsonObject()) {
      json.getAsJsonObject().remove("render_type");
      json.getAsJsonObject().entrySet().forEach(entry -> removeRenderTypes(entry.getValue()));
    }
  }

  static final Function<ResourceLocation, UnbakedModel> GETTER = id -> {
    BlockModel model = load(id);
    if (model == null) {
      throw new IllegalStateException("no model " + id);
    }
    return model;
  };

  /** True if something in the model, its parents or its parts is only known to the loaders of NeoForge. */
  static boolean needsLoader(JsonElement json, int depth) {
    if (json == null || !json.isJsonObject() || depth > 16) {
      return false;
    }
    JsonObject object = json.getAsJsonObject();
    if (object.has("transform") || object.has("visibility")
      || object.has("loader") && object.get("loader").toString().contains("obj")) {
      return true;
    }
    if (object.has("parent")) {
      ResourceLocation parent = GameBake.rl(object.get("parent").getAsString());
      try {
        String file = GameBake.read("assets/" + parent.getNamespace() + "/models/" + parent.getPath() + ".json");
        if (file != null && needsLoader(JsonParser.parseString(file), depth + 1)) {
          return true;
        }
      } catch (Exception e) {
        return false;
      }
    }
    if (object.has("children") && object.get("children").isJsonObject()) {
      for (Map.Entry<String, JsonElement> child : object.getAsJsonObject("children").entrySet()) {
        if (needsLoader(child.getValue(), depth + 1)) {
          return true;
        }
      }
    }
    return object.has("base") && needsLoader(object.get("base"), depth + 1);
  }

  static String bake(String modelId, int x, int y, boolean uvlock) {
    BlockModel model = load(GameBake.rl(modelId));
    if (model == null) {
      return null;
    }
    BlockModelRotation rotation = BlockModelRotation.by(x, y);
    ModelState state = new ModelState() {
      @Override
      public Transformation getRotation() {
        return rotation.getRotation();
      }

      @Override
      public boolean isUvLocked() {
        return uvlock;
      }
    };
    ModelBaker baker = (ModelBaker) Proxy.newProxyInstance(MeshBake.class.getClassLoader(), new Class<?>[] {ModelBaker.class},
      (proxy, method, arguments) -> {
        if (method.getName().equals("getModel")) {
          return GETTER.apply((ResourceLocation) arguments[0]);
        }
        throw new UnsupportedOperationException(method.toString());
      });
    List<BakedQuad> quads = new ArrayList<>();
    try {
      model.resolveParents(GETTER);
      BakedModel baked = model.bake(baker, model, SPRITES, state, true);
      List<Direction> sides = new ArrayList<>(Arrays.asList(Direction.values()));
      sides.add(null);
      for (Direction side : sides) {
        quads.addAll(baked.getQuads(null, side, RandomSource.create(0), ModelData.EMPTY, null));
      }
    } catch (Throwable t) {
      GameBake.failed.add(modelId + ": " + t + (t.getCause() == null ? "" : ", " + t.getCause()));
      return null;
    }
    StringBuilder out = new StringBuilder();
    out.append("{\"m\":\"").append(modelId).append("\",\"x\":").append(x).append(",\"y\":").append(y)
      .append(",\"uvlock\":").append(uvlock).append(",\"q\":[");
    String separator = "";
    for (BakedQuad quad : quads) {
      int[] v = quad.getVertices();
      out.append(separator).append("{\"t\":\"").append(((NamedSprite) quad.getSprite()).texture)
        .append("\",\"tint\":").append(quad.getTintIndex()).append(",\"c\":").append(v[3] & 0xFFFFFFFFL).append(",\"v\":[");
      separator = ",";
      for (int i = 0; i < 4; i++) {
        out.append(i == 0 ? "[" : ",[");
        for (int entry : new int[] {0, 1, 2, 4, 5}) {
          out.append(entry == 0 ? "" : ",").append(GameBake.fmt(Float.intBitsToFloat(v[i * 8 + entry])));
        }
        out.append(']');
      }
      out.append("]}");
    }
    return out.append("]}").toString();
  }

  public static void main(String[] args) throws Exception {
    Field unsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
    unsafe.setAccessible(true);
    GameBake.unsafe = (sun.misc.Unsafe) unsafe.get(null);
    for (int i = 1; i < args.length; i++) {
      GameBake.addSource(args[i]);
    }
    Minecraft.files = (ResourceManager) Proxy.newProxyInstance(MeshBake.class.getClassLoader(), new Class<?>[] {ResourceManager.class},
      (proxy, method, arguments) -> {
        if (!method.getName().equals("getResource")) {
          throw new UnsupportedOperationException(method.toString());
        }
        ResourceLocation name = (ResourceLocation) arguments[0];
        String text = GameBake.read("assets/" + name.getNamespace() + "/" + name.getPath());
        return text == null ? Optional.empty()
          : Optional.of(new Resource(null, () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))));
      });
    // The one of NeoForge needs a graphics library for its texture.
    IGeometryLoader<ElementsModel> nothing = (json, context) -> new ElementsModel(List.of());
    ImmutableMap.Builder<ResourceLocation, IGeometryLoader<?>> loaders = ImmutableMap.builder();
    for (String namespace : new String[] {"neoforge", "forge"}) {
      loaders.put(ResourceLocation.fromNamespaceAndPath(namespace, "obj"), ObjLoader.INSTANCE);
      loaders.put(ResourceLocation.fromNamespaceAndPath(namespace, "composite"), CompositeModel.Loader.INSTANCE);
      loaders.put(ResourceLocation.fromNamespaceAndPath(namespace, "elements"), ElementsModel.Loader.INSTANCE);
      loaders.put(ResourceLocation.fromNamespaceAndPath(namespace, "empty"), nothing);
      loaders.put(ResourceLocation.fromNamespaceAndPath(namespace, "separate_transforms"), SeparateTransformsModel.Loader.INSTANCE);
    }
    Field known = GeometryLoaderManager.class.getDeclaredField("LOADERS");
    known.setAccessible(true);
    known.set(null, loaders.build());

    Set<String> references = new TreeSet<>();
    for (String path : new ArrayList<>(GameBake.index.keySet())) {
      if (!path.contains("/blockstates/")) {
        continue;
      }
      try {
        JsonObject root = JsonParser.parseString(GameBake.read(path)).getAsJsonObject();
        if (root.has("variants")) {
          root.getAsJsonObject("variants").entrySet().forEach(entry -> GameBake.refs(entry.getValue(), references));
        }
        if (root.has("multipart")) {
          root.getAsJsonArray("multipart").forEach(part -> GameBake.refs(part.getAsJsonObject().get("apply"), references));
        }
      } catch (Throwable t) {
        GameBake.failed.add(path + ": " + t);
      }
    }

    int written = 0;
    int skipped = 0;
    Map<String, Boolean> needed = new HashMap<>();
    try (BufferedWriter out = Files.newBufferedWriter(Path.of(args[0]), StandardCharsets.UTF_8)) {
      for (String reference : references) {
        String[] p = reference.split("\\|");
        boolean use = Boolean.getBoolean("all") || "1".equals(System.getProperty("all")) || needed.computeIfAbsent(p[0], name -> {
          JsonObject parent = new JsonObject();
          parent.addProperty("parent", name);
          return needsLoader(parent, 0);
        });
        if (use) {
          String line = bake(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Boolean.parseBoolean(p[3]));
          if (line == null) {
            skipped++;
          } else {
            out.write(line);
            out.write('\n');
            written++;
          }
        }
      }
    }
    System.err.println("baked " + written + " model references, skipped " + skipped);
    GameBake.failed.forEach(failure -> System.err.println("FAILED " + failure));
  }
}
