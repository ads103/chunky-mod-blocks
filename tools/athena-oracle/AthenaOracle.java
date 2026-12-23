import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import earth.terrarium.athena.api.client.models.AthenaBlockModel;
import earth.terrarium.athena.api.client.models.AthenaModelFactory;
import earth.terrarium.athena.api.client.models.AthenaQuad;
import earth.terrarium.athena.api.client.models.TintProvider;
import earth.terrarium.athena.api.client.neoforge.ForgeAthenaUtils;
import earth.terrarium.athena.api.client.utils.AppearanceAndTintGetter;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

import java.io.PrintStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Asks the REAL Athena library what the block in the middle of 3x3x3 random blocks looks like, for each kind of
 * model that it has, and writes the quads down. AthenaGoldenTest compares the plugin with them.
 *
 * usage: AthenaOracle <out.jsonl> <cases per model>
 */
public class AthenaOracle {
  static sun.misc.Unsafe unsafe;

  static class Sprite extends TextureAtlasSprite {
    String name;

    Sprite() {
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

  /** Blocks and states without the registries of the game. */
  static final Map<String, Block> blocks = new HashMap<>();
  static final Map<String, BlockState> states = new HashMap<>();

  static BlockState state(String name) throws Exception {
    BlockState known = states.get(name);
    if (known != null) {
      return known;
    }
    int bracket = name.indexOf('[');
    String blockName = bracket < 0 ? name : name.substring(0, bracket);
    Block block = blocks.get(blockName);
    if (block == null) {
      block = (Block) unsafe.allocateInstance(Block.class);
      blocks.put(blockName, block);
    }
    Reference2ObjectArrayMap<Property<?>, Comparable<?>> values = new Reference2ObjectArrayMap<>();
    if (bracket >= 0) {
      for (String part : name.substring(bracket + 1, name.length() - 1).split(",")) {
        String[] entry = part.split("=");
        Property<?> property = switch (entry[0]) {
          case "axis" -> BlockStateProperties.AXIS;
          case "north" -> BlockStateProperties.NORTH;
          case "south" -> BlockStateProperties.SOUTH;
          case "east" -> BlockStateProperties.EAST;
          case "west" -> BlockStateProperties.WEST;
          default -> throw new IllegalArgumentException(name);
        };
        values.put(property, property.getValue(entry[1]).get());
      }
    }
    BlockState state = (BlockState) unsafe.allocateInstance(BlockState.class);
    set(state, "owner", block);
    set(state, "values", values);
    states.put(name, state);
    return state;
  }

  static void set(Object object, String name, Object value) throws Exception {
    Field field = StateHolder.class.getDeclaredField(name);
    unsafe.putObject(object, unsafe.objectFieldOffset(field), value);
  }

  static AppearanceAndTintGetter world(Map<BlockPos, BlockState> world) {
    return (AppearanceAndTintGetter) Proxy.newProxyInstance(AthenaOracle.class.getClassLoader(),
      new Class<?>[] {AppearanceAndTintGetter.class}, (proxy, method, args) -> {
        switch (method.getName()) {
          case "getBlockState":
            return world.get((BlockPos) args[0]);
          case "getAppearance":
            return args[0] instanceof BlockState ? args[0] : world.get((BlockPos) args[0]);
          case "query":
            BlockState there = world.get((BlockPos) args[0]);
            return new AppearanceAndTintGetter.Query(there, there);
          case "hashCode":
            return 1;
          case "equals":
            return proxy == args[0];
          default:
            throw new UnsupportedOperationException(method.toString());
        }
      });
  }

  static final String FIVE = "\"particle\":\"t:particle\",\"center\":\"t:center\",\"vertical\":\"t:vertical\","
    + "\"horizontal\":\"t:horizontal\",\"empty\":\"t:empty\"";
  static final String PILLAR = "\"particle\":\"t:particle\",\"self\":\"t:self\",\"top\":\"t:top\",\"center\":\"t:center\","
    + "\"bottom\":\"t:bottom\"";

  static String giant(int width, int height) {
    StringBuilder textures = new StringBuilder("\"particle\":\"t:particle\"");
    for (int i = 1; i <= width * height; i++) {
      textures.append(",\"").append(i).append("\":\"t:n").append(i).append('"');
    }
    return "{\"athena:loader\":\"athena:giant\",\"width\":" + width + ",\"height\":" + height + ",\"ctm_textures\":{" + textures + "}}";
  }

  public static void main(String[] args) throws Exception {
    Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
    field.setAccessible(true);
    unsafe = (sun.misc.Unsafe) field.get(null);
    int count = Integer.parseInt(args[1]);
    // The properties of blocks refer to sounds, and those to the registries, that only work in a running game.
    Field started = net.minecraft.server.Bootstrap.class.getDeclaredField("isBootstrapped");
    unsafe.putBoolean(unsafe.staticFieldBase(started), unsafe.staticFieldOffset(started), true);

    Map<String, String[]> models = new java.util.LinkedHashMap<>(); // block state file -> class of the model, what kind of states
    models.put("{\"athena:loader\":\"athena:ctm\",\"ctm_textures\":{" + FIVE + "}}", new String[] {"ConnectedBlockModel", "axis"});
    models.put("{\"athena:loader\":\"athena:ctm\",\"connect_to\":{\"type\":\"sameBlock\"},\"ctm_textures\":{" + FIVE + "}}", new String[] {"ConnectedBlockModel", "axis"});
    models.put("{\"athena:loader\":\"athena:carpet_ctm\",\"ctm_textures\":{" + FIVE + "}}", new String[] {"ConnectedCarpetBlockModel", ""});
    models.put("{\"athena:loader\":\"athena:pillar\",\"ctm_textures\":{" + PILLAR + "}}", new String[] {"PillarBlockModel", "axis"});
    models.put("{\"athena:loader\":\"athena:limited_pillar\",\"ctm_textures\":{" + PILLAR + "}}", new String[] {"LimitedPillarBlockModel", ""});
    models.put("{\"athena:loader\":\"athena:pane_ctm\",\"ctm_textures\":{" + FIVE + "}}", new String[] {"PaneConnectedBlockModel", "pane"});
    models.put("{\"athena:loader\":\"athena:pane_ctm\",\"ctm_textures\":{" + FIVE + ",\"edge\":\"t:edge\",\"side_edge\":\"t:side_edge\"}}", new String[] {"PaneConnectedBlockModel", "pane"});
    models.put("{\"athena:loader\":\"athena:pane_pillar\",\"ctm_textures\":{" + PILLAR + "}}", new String[] {"PanePillarBlockModel", "pane"});
    models.put("{\"athena:loader\":\"athena:pane_pillar\",\"ctm_textures\":{" + PILLAR + ",\"edge\":\"t:edge\",\"side_edge\":\"t:side_edge\"}}", new String[] {"PanePillarBlockModel", "pane"});
    models.put(giant(2, 2), new String[] {"GiantBlockModel", ""});
    models.put(giant(3, 3), new String[] {"GiantBlockModel", ""});
    models.put(giant(4, 4), new String[] {"GiantBlockModel", ""});

    Random random = new Random(1);
    try (PrintStream out = new PrintStream(args[0], "UTF-8")) {
      for (Map.Entry<String, String[]> entry : models.entrySet()) {
        Class<?> type = Class.forName("earth.terrarium.athena.impl.client.models." + entry.getValue()[0]);
        JsonObject json = JsonParser.parseString(entry.getKey()).getAsJsonObject();
        AthenaBlockModel model = ((AthenaModelFactory) type.getField("FACTORY").get(null)).create(json).get();
        Int2ObjectMap<TextureAtlasSprite> sprites = model.getTextures(material -> {
          try {
            Sprite sprite = (Sprite) unsafe.allocateInstance(Sprite.class);
            sprite.name = material.texture().toString();
            return sprite;
          } catch (InstantiationException e) {
            throw new RuntimeException(e);
          }
        });
        out.println("{\"model\":" + entry.getKey() + "}");
        String kind = entry.getValue()[1];
        for (int i = 0; i < count; i++) {
          BlockPos middle = new BlockPos(random.nextInt(40) - 20, random.nextInt(40) - 20, random.nextInt(40) - 20);
          Map<BlockPos, BlockState> world = new HashMap<>();
          List<String> names = new ArrayList<>();
          double same = i % 4 == 0 ? 0.9 : i % 4 == 1 ? 0.7 : 0.45;
          String self = "m:a" + properties(kind, random);
          for (int y = -1; y <= 1; y++) {
            for (int z = -1; z <= 1; z++) {
              for (int x = -1; x <= 1; x++) {
                double r = random.nextDouble();
                String name = x == 0 && y == 0 && z == 0 || r < same ? self
                  : r < same + 0.15 ? "m:a" + properties(kind, random) : random.nextBoolean() ? "m:b" : "minecraft:air";
                names.add(name);
                world.put(middle.offset(x, y, z), state(name));
              }
            }
          }
          StringBuilder line = new StringBuilder("{\"at\":[" + middle.getX() + "," + middle.getY() + "," + middle.getZ()
            + "],\"blocks\":[\"" + String.join("\",\"", names) + "\"],\"q\":[");
          boolean first = true;
          for (Direction direction : Direction.values()) {
            for (AthenaQuad quad : model.getQuads(world(world), state(self), middle, direction)) {
              Sprite sprite = (Sprite) sprites.get(quad.sprite());
              for (BakedQuad baked : ForgeAthenaUtils.bakeQuad(quad, direction, sprite, new TintProvider.Index(-1))) {
                line.append(first ? "" : ",").append("{\"d\":\"").append(baked.getDirection().getName()).append("\",\"t\":\"")
                  .append(sprite.name).append("\",\"v\":[");
                first = false;
                int[] v = baked.getVertices();
                for (int corner = 0; corner < 4; corner++) {
                  line.append(corner == 0 ? "[" : ",[");
                  for (int k : new int[] {0, 1, 2, 4, 5}) {
                    String number = Float.toString(Float.intBitsToFloat(v[corner * 8 + k]));
                    line.append(k == 0 ? "" : ",").append(number.endsWith(".0") ? number.substring(0, number.length() - 2) : number);
                  }
                  line.append(']');
                }
                line.append("]}");
              }
            }
          }
          out.println(line.append("]}"));
        }
      }
    }
  }

  static String properties(String kind, Random random) {
    switch (kind) {
      case "axis":
        return "[axis=" + "xyz".charAt(random.nextInt(3)) + "]";
      case "pane":
        return "[east=" + random.nextBoolean() + ",north=" + random.nextBoolean() + ",south=" + random.nextBoolean()
          + ",west=" + random.nextBoolean() + "]";
      default:
        return "";
    }
  }
}
