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

  private static final Map<ResourceLocation, Texture> cache = new ConcurrentHashMap<>();
  private static final Map<Texture, Boolean> opaque = Collections.synchronizedMap(new IdentityHashMap<>());

  private ModTextures() {
  }

  public static void reset() {
    cache.clear();
    opaque.clear();
  }

  /**
   * @param location Texture name as used in models, for example {@code ae2:block/controller}
   * @return The texture, or {@link #MISSING} if the texture can not be found
   */
  public static Texture get(ResourceLocation location) {
    Texture texture = cache.get(location);
    if (texture == null) {
      texture = load(location);
      Texture previous = cache.putIfAbsent(location, texture);
      if (previous != null) {
        texture = previous;
      }
    }
    return texture;
  }

  private static Texture load(ResourceLocation location) {
    byte[] png = ModAssets.read(location.assetPath("textures", ".png"));
    if (png == null) {
      Log.warnf("Missing mod texture %s", location);
      return MISSING;
    }
    try {
      BitmapImage image = ImageLoader.read(new ByteArrayInputStream(png));
      if (image == null || image.width == 0 || image.height == 0) {
        Log.warnf("Mod texture %s is empty", location);
        return MISSING;
      }
      byte[] meta = ModAssets.read(location.assetPath("textures", ".png.mcmeta"));
      return new Texture(firstFrame(image, meta));
    } catch (IOException | RuntimeException e) {
      Log.warnf("Could not load mod texture %s: %s", location, e.getMessage());
      return MISSING;
    }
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
