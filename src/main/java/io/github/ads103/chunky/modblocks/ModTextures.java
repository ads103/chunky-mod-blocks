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

import se.llbit.chunky.resources.BitmapImage;
import se.llbit.chunky.resources.Texture;
import se.llbit.json.JsonArray;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonParser;
import se.llbit.json.JsonValue;
import se.llbit.log.Log;
import se.llbit.resources.ImageLoader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads the block textures of mods. The textures are loaded the first time they are used.
 */
public final class ModTextures {
  /** The texture of a texture that could not be loaded, like the game's missing texture. */
  public static final Texture MISSING = new Texture(createMissingImage());

  /**
   * The tiles of a texture that goes on in the blocks next to it.
   *
   * @param rule Where it goes on, null if the texture does not say it
   */
  record Connected(TileSet tiles, ConnectionRule rule) {
  }

  private record Entry(Texture texture, Connected connected) {
  }

  private static final Entry NOT_FOUND = new Entry(MISSING, null);

  private static final Map<ResourceLocation, Entry> cache = new ConcurrentHashMap<>();
  private static final Map<Texture, Boolean> opaque = Collections.synchronizedMap(new IdentityHashMap<>());

  private ModTextures() {
  }

  public static void reset() {
    cache.clear();
    opaque.clear();
    MeshQuads.reset();
  }

  /**
   * @param location Texture name as used in models, for example {@code ae2:block/controller}
   * @return The texture, or {@link #MISSING} if the texture can not be found
   */
  public static Texture get(ResourceLocation location) {
    return entry(location).texture;
  }

  /** @return The tiles of the texture, null if it does not go on in other blocks */
  static Connected connected(ResourceLocation location) {
    return entry(location).connected;
  }

  private static Entry entry(ResourceLocation location) {
    Entry entry = cache.get(location);
    if (entry == null) {
      entry = load(location);
      Entry previous = cache.putIfAbsent(location, entry);
      if (previous != null) {
        entry = previous;
      }
    }
    return entry;
  }

  private static Entry load(ResourceLocation location) {
    if (location.path.equals("white") && (location.namespace.equals("neoforge") || location.namespace.equals("forge"))) {
      // This one comes with the mod loader.
      return new Entry(WHITE, null);
    }
    byte[] png = ModAssets.read(location.assetPath("textures", ".png"));
    if (png == null) {
      Log.warnf("Missing mod texture %s", location);
      return NOT_FOUND;
    }
    try {
      BitmapImage image = ImageLoader.read(new ByteArrayInputStream(png));
      if (image == null || image.width == 0 || image.height == 0) {
        Log.warnf("Mod texture %s is empty", location);
        return NOT_FOUND;
      }
      byte[] meta = ModAssets.read(location.assetPath("textures", ".png.mcmeta"));
      Connected connected = meta == null ? null : readConnected(location, image, meta);
      if (connected != null) {
        return new Entry(connected.tiles.tile(0), connected);
      }
      return new Entry(new Texture(firstFrame(image, meta)), null);
    } catch (IOException | RuntimeException e) {
      Log.warnf("Could not load mod texture %s: %s", location, e.getMessage());
      return NOT_FOUND;
    }
  }

  /** Read what the libraries Fusion and CTM (ConnectedTexturesMod) store with a texture. */
  private static Connected readConnected(ResourceLocation location, BitmapImage image, byte[] mcmeta) {
    JsonObject meta;
    try (JsonParser parser = new JsonParser(new ByteArrayInputStream(mcmeta))) {
      meta = parser.parse().object();
    } catch (IOException | JsonParser.SyntaxError | RuntimeException e) {
      return null;
    }
    JsonObject fusion = meta.get("fusion").object();
    String type = fusion.get("type").asString("");
    if (type.equals("connecting") || type.equals("fusion:connecting")) {
      String layout = fusion.get("layout").asString("full").toLowerCase();
      TileSet tiles = TileSet.sheet(layout, meta.get("animation").isObject() ? TileSet.firstFrame(layout, image) : image);
      if (tiles == null) {
        ModModels.warnOnce("Texture " + location + ": unknown layout for connected textures: " + layout);
        return null;
      }
      JsonValue rule = fusion.get("connections");
      return new Connected(tiles, rule.isUnknown() ? null : ConnectionRule.fromFusion(rule));
    }
    JsonObject ctm = meta.get("ctm").object();
    if (ctm.get("type").asString("").equalsIgnoreCase("ctm") && ModAssets.hasNamespace("ctm")) {
      // Mods have this for the case that CTM is installed. Without it the game ignores it.
      JsonValue textures = ctm.get("textures");
      String sheet = textures.isArray() && textures.array().size() > 0 ? textures.array().get(0).asString("") : "";
      if (!sheet.isEmpty()) {
        ConnectionRule rule = ConnectionRule.fromCtm(ctm.get("extra").object());
        return new Connected(TileSet.withSingle(firstFrame(image, mcmeta), get(ResourceLocation.parse(sheet)).getBitmap()), rule);
      }
    }
    return null;
  }

  /**
   * Animated textures have all frames below each other in one image. Chunky renders blocks with the
   * first frame, like it does for the textures of the game.
   */
  static BitmapImage firstFrame(BitmapImage image, byte[] mcmeta) {
    int frameWidth = image.width;
    int frameHeight = image.width;
    int frameIndex = 0;
    if (mcmeta != null) {
      try (JsonParser parser = new JsonParser(new ByteArrayInputStream(mcmeta))) {
        JsonObject animation = parser.parse().object().get("animation").object();
        frameWidth = animation.get("width").asInt(frameWidth);
        // Frames are square unless the animation says otherwise.
        frameHeight = animation.get("height").asInt(frameWidth);
        JsonValue frames = animation.get("frames");
        if (frames.isArray() && !frames.array().isEmpty()) {
          JsonValue first = frames.array().get(0);
          frameIndex = first.isObject() ? first.object().get("index").asInt(0) : first.asInt(0);
        }
      } catch (IOException | JsonParser.SyntaxError | RuntimeException e) {
        // ignore a broken animation file, the texture is used as it is
      }
    }
    if (frameWidth <= 0 || frameHeight <= 0 || frameWidth > image.width || frameHeight > image.height) {
      frameWidth = image.width;
      frameHeight = Math.min(image.width, image.height);
    }
    if (frameWidth == image.width && frameHeight == image.height) {
      return image;
    }

    int columns = Math.max(1, image.width / frameWidth);
    int rows = Math.max(1, image.height / frameHeight);
    frameIndex = Math.floorMod(frameIndex, columns * rows);
    int x0 = (frameIndex % columns) * frameWidth;
    int y0 = (frameIndex / columns) * frameHeight;
    BitmapImage frame = new BitmapImage(frameWidth, frameHeight);
    for (int y = 0; y < frameHeight; y++) {
      System.arraycopy(image.data, (y0 + y) * image.width + x0, frame.data, y * frameWidth, frameWidth);
    }
    return frame;
  }

  /**
   * @return True if no pixel of the texture is transparent
   */
  public static boolean isOpaque(Texture texture) {
    if (texture instanceof ContextTexture) {
      return ((ContextTexture) texture).isOpaque();
    }
    Boolean known = opaque.get(texture);
    if (known != null) {
      return known;
    }
    boolean result = true;
    for (int argb : texture.getBitmap().data) {
      if ((argb >>> 24) != 0xFF) {
        result = false;
        break;
      }
    }
    opaque.put(texture, result);
    return result;
  }

  /** @return True if one can see through much of the texture like through colored glass */
  static boolean isTranslucent(Texture texture) {
    if (isOpaque(texture)) {
      return false;
    }
    int[] data = texture.getBitmap().data;
    int count = 0;
    for (int argb : data) {
      int alpha = argb >>> 24;
      count += alpha > 0 && alpha < 0xFF ? 1 : 0;
    }
    return count * 4 >= data.length;
  }

  /** One transparent pixel. */
  static final Texture NOTHING = new Texture(new BitmapImage(1, 1));
  static final Texture WHITE = white();

  private static Texture white() {
    BitmapImage image = new BitmapImage(1, 1);
    image.setPixel(0, 0, 0xFFFFFFFF);
    return new Texture(image);
  }

  private static BitmapImage createMissingImage() {
    BitmapImage image = new BitmapImage(16, 16);
    for (int y = 0; y < 16; y++) {
      for (int x = 0; x < 16; x++) {
        boolean checker = ((x / 8) + (y / 8)) % 2 == 0;
        image.setPixel(x, y, checker ? 0xFFF800F8 : 0xFF000000);
      }
    }
    return image;
  }
}
