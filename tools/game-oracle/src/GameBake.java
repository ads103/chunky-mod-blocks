import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.math.Transformation;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Bakes block state models with the REAL game code (FaceBakery of the NeoForge 21.1.268 client) and
 * writes the resulting quads, so that they can be compared with the output of the Mod Blocks baker.
 *
 * usage: GameBake <out.jsonl> <source>...      a source is a jar or a directory with an assets folder
 * With -Dpart=0/3 only the first third of the models is baked, to do this with several processes.
 */
public class GameBake {
  /** Sprite that maps texture coordinates to themselves (in 1/16 of the sprite) and does not shrink. */
  static class StubSprite extends TextureAtlasSprite {
    StubSprite() {
      super(null, null, 0, 0, 0, 0);
    }

    @Override
    public float getU(float u) {
      return u;
    }

    @Override
    public float getV(float v) {
      return v;
    }

    @Override
    public float uvShrinkRatio() {
      return 0;
    }
  }

  static sun.misc.Unsafe unsafe;
  static final Map<String, Object> index = new HashMap<>(); // path -> ZipFile or File

  static boolean isUsed(String file) {
    return file.startsWith("assets/") && (file.endsWith(".json") || file.endsWith(".obj") || file.endsWith(".mtl"));
  }

  /**
   * Mods can contain other mods as jars, for the game these are mods like the others. Here they come after those that
   * are installed themselves, and before the last source, which is the game.
   *
   * @param args The sources, after the name of the output
   */
  static void addSources(String[] args) throws IOException {
    List<File> nested = new ArrayList<>();
    for (int i = 1; i < args.length - 1; i++) {
      addSource(new File(args[i]), nested);
    }
    for (int i = 0; i < nested.size(); i++) {
      addSource(nested.get(i), nested);
    }
    addSource(new File(args[args.length - 1]), new ArrayList<>());
  }

  /** @param nested Gets the jars that are in this one */
  private static void addSource(File f, List<File> nested) throws IOException {
    if (f.isDirectory()) {
      Path root = f.toPath();
      try (var walk = Files.walk(root)) {
        walk.filter(Files::isRegularFile).forEach(p -> {
          String rel = root.relativize(p).toString().replace(File.separatorChar, '/');
          if (isUsed(rel)) {
            index.putIfAbsent(rel, p.toFile());
          }
        });
      }
    } else {
      try {
        ZipFile zip = new ZipFile(f);
        var entries = zip.entries();
        while (entries.hasMoreElements()) {
          ZipEntry e = entries.nextElement();
          String n = e.getName();
          if (isUsed(n)) {
            index.putIfAbsent(n, zip);
          } else if (n.endsWith(".jar")) {
            File copy = File.createTempFile("game-oracle", ".jar");
            copy.deleteOnExit();
            try (InputStream in = zip.getInputStream(e)) {
              Files.copy(in, copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            nested.add(copy);
          }
        }
      } catch (IOException e) {
        System.err.println("skipping " + f + ": " + e);
      }
    }
  }

  static String read(String path) throws IOException {
    Object src = index.get(path);
    if (src == null) {
      return null;
    }
    byte[] data;
    if (src instanceof File) {
      data = Files.readAllBytes(((File) src).toPath());
    } else {
      ZipFile zip = (ZipFile) src;
      try (InputStream in = zip.getInputStream(zip.getEntry(path))) {
        data = in.readAllBytes();
      }
    }
    String s = new String(data, StandardCharsets.UTF_8);
    if (!s.isEmpty() && s.charAt(0) == '\uFEFF') {
      s = s.substring(1);
    }
    return s;
  }

  static final Map<String, BlockModel> models = new HashMap<>();
  /** The JSON of the models as written, to find the model loader (the game's own deserializer for loaders needs the mod loader). */
  static final Map<String, JsonObject> raw = new HashMap<>();
  static final Set<String> failed = new TreeSet<>();
  static final BlockModel EMPTY = net.minecraft.client.renderer.block.model.GameModelAccess.parse("{}");

  static BlockModel loadModel(ResourceLocation id) {
    String key = id.toString();
    if (models.containsKey(key)) {
      return models.get(key);
    }
    BlockModel model = null;
    if (id.getPath().startsWith("builtin/")) {
      model = net.minecraft.client.renderer.block.model.GameModelAccess.parse("{}");
    } else {
      try {
        String json = read("assets/" + id.getNamespace() + "/models/" + id.getPath() + ".json");
        if (json != null) {
          model = net.minecraft.client.renderer.block.model.GameModelAccess.parse(json);
          try {
            raw.put(key, JsonParser.parseString(json).getAsJsonObject());
          } catch (Throwable t) {
            // the model itself parsed, only the loader information is missing
          }
        }
      } catch (Throwable t) {
        failed.add(key + ": " + t);
      }
    }
    if (model != null) {
      model.name = key;
    }
    models.put(key, model);
    return model;
  }

  static final Function<ResourceLocation, UnbakedModel> GETTER = id -> {
    BlockModel m = loadModel(id);
    // The game would draw its missing-model cube for a block with a parent that it can not load
    // (missing, or its JSON is refused). Stand in with an empty model; broken() finds these later.
    return m != null ? m : EMPTY;
  };

  /** True if a parent of the model, or of its parents, could not be loaded (a stand-in was used). */
  static boolean broken(BlockModel model) {
    for (int depth = 0; model != null && depth < 32; depth++) {
      if (model.parent == EMPTY) {
        return true;
      }
      model = model.parent;
    }
    return false;
  }

  static ResourceLocation rl(String s) {
    return ResourceLocation.parse(s.contains(":") ? s : "minecraft:" + s);
  }

  static final FaceBakery BAKERY = new FaceBakery();
  static TextureAtlasSprite sprite;

  static String fmt(float f) {
    return Float.toString(f);
  }

  static final Set<String> ELEMENT_LOADERS = Set.of("", "minecraft:elements", "neoforge:elements", "forge:elements");
  static final Set<String> COMPOSITE_LOADERS = Set.of("neoforge:composite", "forge:composite");
  static final Set<String> SEPARATE_TRANSFORM_LOADERS = Set.of("neoforge:separate_transforms", "forge:separate_transforms");
  static final Set<String> EMPTY_LOADERS = Set.of("neoforge:empty", "forge:empty");

  /** The JSON of the model that has the loader that applies to this model: its own or the nearest parent's (NeoForge inherits the geometry of the parent). */
  static JsonObject loaderSource(ResourceLocation id) {
    for (int depth = 0; depth < 16; depth++) {
      loadModel(id);
      JsonObject o = raw.get(id.toString());
      if (o == null) {
        return null;
      }
      if (o.has("loader")) {
        return o;
      }
      try {
        if (!o.has("parent")) {
          return null;
        }
        id = rl(o.get("parent").getAsString());
      } catch (Throwable t) {
        return null;
      }
    }
    return null;
  }

  /** A model written inside of another one (a child of a composite model). The game bakes it with itself as the owner: only its own textures count, not those of the model around it. */
  static BlockModel inlineModel(String name, JsonElement json) {
    BlockModel model = net.minecraft.client.renderer.block.model.GameModelAccess.GSON.fromJson(json, BlockModel.class);
    model.name = name;
    model.resolveParents(GETTER);
    return model;
  }

  /** The JSON with the loader of an inline model: its own or that of the nearest parent. */
  static JsonObject loaderSourceOf(JsonElement inline) {
    if (!inline.isJsonObject()) {
      return null;
    }
    JsonObject o = inline.getAsJsonObject();
    if (o.has("loader")) {
      return o;
    }
    return o.has("parent") ? loaderSource(rl(o.get("parent").getAsString())) : null;
  }

  /** Collects the models that make the quads of a model: itself, or what its loader combines. */
  static void expand(BlockModel model, JsonObject source, List<BlockModel> parts, String[] unverifiable, int depth) {
    String loader = source == null ? "" : source.get("loader").getAsString();
    if (depth > 8) {
      unverifiable[0] = "too deeply nested";
    } else if (ELEMENT_LOADERS.contains(loader)) {
      parts.add(model);
    } else if (COMPOSITE_LOADERS.contains(loader)) {
      JsonElement children = source.get("children");
      if (children != null && children.isJsonObject()) {
        for (Map.Entry<String, JsonElement> child : children.getAsJsonObject().entrySet()) {
          BlockModel childModel = inlineModel(model.name + "#" + child.getKey(), child.getValue());
          expand(childModel, loaderSourceOf(child.getValue()), parts, unverifiable, depth + 1);
        }
      }
    } else if (SEPARATE_TRANSFORM_LOADERS.contains(loader)) {
      JsonElement base = source.get("base");
      BlockModel baseModel = inlineModel(model.name + "#base", base);
      expand(baseModel, loaderSourceOf(base), parts, unverifiable, depth + 1);
    } else if (!EMPTY_LOADERS.contains(loader)) {
      unverifiable[0] = loader;
    }
  }

  /** Bakes one model reference, returns the JSON line or null. */
  static String bake(String modelId, int x, int y, boolean uvlock) {
    BlockModel model = loadModel(rl(modelId));
    if (model == null) {
      return null;
    }
    try {
      model.resolveParents(GETTER);
    } catch (Throwable t) {
      failed.add(modelId + " (parents): " + t);
      return null;
    }

    // What NeoForge does with the model loaders that only combine models (CompositeModel,
    // SeparateTransformsModel, EmptyModel): the model's own elements are not used, each child is
    // baked like a model of its own (and can be a combined model again). Other loaders make
    // geometry by code, that can not be baked here.
    List<BlockModel> parts = new ArrayList<>();
    String[] unverifiable = new String[1];
    try {
      expand(model, loaderSource(rl(modelId)), parts, unverifiable, 0);
    } catch (Throwable t) {
      failed.add(modelId + " (loader): " + t);
      return null;
    }

    if (unverifiable[0] == null) {
      JsonObject reference = new JsonObject();
      reference.addProperty("parent", modelId);
      if (MeshBake.needsLoader(reference, 0)) {
        unverifiable[0] = "transform or visibility (see MeshBake)";
      }
    }
    if (unverifiable[0] == null && (broken(model) || parts.stream().anyMatch(GameBake::broken))) {
      unverifiable[0] = "a parent that the game can not load";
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
    StringBuilder sb = new StringBuilder();
    sb.append("{\"m\":\"").append(modelId).append("\",\"x\":").append(x).append(",\"y\":").append(y)
      .append(",\"uvlock\":").append(uvlock);
    if (unverifiable[0] != null) {
      sb.append(",\"loader\":\"").append(unverifiable[0]).append('"');
    }
    sb.append(",\"q\":[");
    boolean first = true;
    try {
      for (BlockModel part : parts) {
        for (BlockElement element : part.getElements()) {
          for (Map.Entry<Direction, BlockElementFace> entry : element.faces.entrySet()) {
            Direction direction = entry.getKey();
            BlockElementFace face = entry.getValue();
            BakedQuad quad = BAKERY.bakeQuad(element.from, element.to, face, sprite, direction, state, element.rotation, element.shade);
            int[] v = quad.getVertices();
            Material material = part.getMaterial(face.texture());
            if (!first) {
              sb.append(',');
            }
            first = false;
            sb.append("{\"d\":\"").append(quad.getDirection().getName()).append("\",\"t\":\"")
              .append(material.texture()).append("\",\"tint\":").append(face.tintIndex()).append(",\"v\":[");
            for (int i = 0; i < 4; i++) {
              if (i > 0) {
                sb.append(',');
              }
              sb.append('[');
              sb.append(fmt(Float.intBitsToFloat(v[i * 8]))).append(',');
              sb.append(fmt(Float.intBitsToFloat(v[i * 8 + 1]))).append(',');
              sb.append(fmt(Float.intBitsToFloat(v[i * 8 + 2]))).append(',');
              sb.append(fmt(Float.intBitsToFloat(v[i * 8 + 4]))).append(',');
              sb.append(fmt(Float.intBitsToFloat(v[i * 8 + 5])));
              sb.append(']');
            }
            sb.append("]}");
          }
        }
      }
    } catch (Throwable t) {
      failed.add(modelId + " x" + x + " y" + y + " (bake): " + t);
      return null;
    }
    sb.append("]}");
    return sb.toString();
  }

  static void refs(JsonElement e, Set<String> out) {
    if (e == null) {
      return;
    }
    if (e.isJsonArray()) {
      for (JsonElement o : e.getAsJsonArray()) {
        refs(o, out);
      }
    } else if (e.isJsonObject()) {
      JsonObject o = e.getAsJsonObject();
      if (!o.has("model")) {
        return;
      }
      String model = o.get("model").getAsString();
      int x = o.has("x") ? o.get("x").getAsInt() : 0;
      int y = o.has("y") ? o.get("y").getAsInt() : 0;
      boolean uvlock = o.has("uvlock") && o.get("uvlock").getAsBoolean();
      out.add(rl(model) + "|" + Math.floorMod(x, 360) + "|" + Math.floorMod(y, 360) + "|" + uvlock);
    }
  }

  public static void main(String[] args) throws Exception {
    Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
    f.setAccessible(true);
    unsafe = (sun.misc.Unsafe) f.get(null);
    sprite = (TextureAtlasSprite) unsafe.allocateInstance(StubSprite.class);

    addSources(args);

    // block states -> distinct (model, x, y, uvlock)
    Set<String> tuples = new TreeSet<>();
    int stateFiles = 0;
    for (String path : new ArrayList<>(index.keySet())) {
      if (!path.contains("/blockstates/")) {
        continue;
      }
      stateFiles++;
      try {
        JsonObject root = JsonParser.parseString(read(path)).getAsJsonObject();
        JsonElement variants = root.get("variants");
        if (variants != null && variants.isJsonObject()) {
          for (var entry : variants.getAsJsonObject().entrySet()) {
            refs(entry.getValue(), tuples);
          }
        }
        JsonElement multipart = root.get("multipart");
        if (multipart != null && multipart.isJsonArray()) {
          for (JsonElement part : multipart.getAsJsonArray()) {
            if (part.isJsonObject()) {
              refs(part.getAsJsonObject().get("apply"), tuples);
            }
          }
        }
      } catch (Throwable t) {
        failed.add(path + " (blockstate): " + t);
      }
    }
    System.err.println("block state files: " + stateFiles + ", distinct model references: " + tuples.size());

    String[] part = System.getProperty("part", "0/1").split("/");
    int number = Integer.parseInt(part[0]), parts = Integer.parseInt(part[1]);
    List<String> all = new ArrayList<>(tuples);

    int done = 0, skipped = 0;
    try (BufferedWriter out = Files.newBufferedWriter(Path.of(args[0]), StandardCharsets.UTF_8)) {
      for (String t : all.subList(all.size() * number / parts, all.size() * (number + 1) / parts)) {
        String[] p = t.split("\\|");
        String line = bake(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Boolean.parseBoolean(p[3]));
        if (line == null) {
          skipped++;
          continue;
        }
        out.write(line);
        out.write('\n');
        done++;
      }
    }
    System.err.println("baked " + done + " model references, skipped " + skipped);
    for (String s : failed) {
      System.err.println("FAILED " + s);
    }
  }
}
