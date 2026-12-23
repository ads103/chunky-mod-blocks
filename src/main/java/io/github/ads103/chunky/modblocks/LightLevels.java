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

import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.chunky.world.ChunkPosition;
import se.llbit.chunky.world.Dimension;
import se.llbit.chunky.world.region.MCRegion;
import se.llbit.chunky.world.region.Region;
import se.llbit.json.Json;
import se.llbit.json.JsonMember;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonValue;
import se.llbit.log.Log;
import se.llbit.math.Vector3;
import se.llbit.nbt.SpecificTag;
import se.llbit.nbt.Tag;
import se.llbit.util.Mutable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Finds out which blocks of mods give off light, and how much.
 *
 * <p>That is decided by the code of the mod, so there is no file to read it from. But the game saves the
 * light that it worked out with the world: for each place a level from 0 to 15 of the light that comes from
 * blocks. Light gets weaker by at least one with each block, so what comes from the places next to a block
 * is always darker than the brightest of them. If the place of a block is not darker than all the places
 * next to it, the light is from the block itself, and the level of the place is the level of the block.
 *
 * <p>The levels are saved with the scene, because when a saved scene is opened, the world is not read.
 */
final class LightLevels {
  /** Name of the entry in the additional data of a scene: block states with the level (1 to 15). */
  static final String KEY = "modBlocksLight";

  private static final int CACHED_CHUNKS = 64;
  /** After this time without use, read the chunks again, because the world may have changed. */
  private static final long CACHE_NANOS = 10_000_000_000L;

  private final Supplier<Scene> sceneSource;

  private Dimension cachedDimension = null;
  private long lastUse = 0;
  private int chunksRead = 0;
  private final Map<ChunkPosition, ChunkLight> cache = new LinkedHashMap<>(16, 0.75f, true) {
    @Override
    protected boolean removeEldestEntry(Map.Entry<ChunkPosition, ChunkLight> eldest) {
      return size() > CACHED_CHUNKS;
    }
  };

  LightLevels(Supplier<Scene> sceneSource) {
    this.sceneSource = sceneSource;
  }

  /** @return The level that is saved with the current scene, 0 if there is none */
  int saved(String blockState) {
    Scene scene = sceneSource.get();
    if (scene == null) {
      return 0;
    }
    JsonValue levels = scene.getAdditionalData(KEY);
    return levels.isObject() ? clamp(levels.object().get(blockState).asInt(0)) : 0;
  }

  private static int clamp(int level) {
    return Math.max(0, Math.min(15, level));
  }

  private void save(String blockState, int level) {
    Scene scene = sceneSource.get();
    if (scene == null) {
      return;
    }
    Map<String, Integer> levels = new TreeMap<>();
    JsonValue previous = scene.getAdditionalData(KEY);
    if (previous.isObject()) {
      for (JsonMember member : previous.object()) {
        levels.put(member.name, clamp(member.value.asInt(0)));
      }
    }
    if (level > 0) {
      levels.put(blockState, level);
    } else {
      levels.remove(blockState);
    }
    JsonObject object = new JsonObject();
    levels.forEach((name, value) -> object.add(name, Json.of(value)));
    scene.setAdditionalData(KEY, object);
  }

  /** What is known about one block state while a scene is loaded. */
  final class Guess {
    /** If this many places say the same, that is it. */
    private static final int ENOUGH = 3;
    /** Give up if the places so far do not tell anything. */
    private static final int MAX_LOOKS = 40;
    /** Reading a chunk takes some milliseconds, so there is also a limit for that. */
    private static final int MAX_READS = 10;

    private final String blockState;
    private int level;
    private int agreeing = 0;
    private int looks = 0;
    private int reads = 0;

    Guess(String blockState) {
      this.blockState = blockState;
      this.level = saved(blockState);
    }

    /** @return The light level from 0 to 15 */
    int level() {
      return level;
    }

    /**
     * Look at a place where the block is.
     *
     * @return True if it is not necessary to look at more places
     */
    boolean look(Vector3 position) {
      int x = (int) Math.round(position.x);
      int y = (int) Math.round(position.y);
      int z = (int) Math.round(position.z);
      Scene scene = sceneSource.get();
      if (scene == null) {
        return true;
      }
      Dimension dimension = scene.getWorld().currentDimension();
      synchronized (LightLevels.this) {
        int before = chunksRead;
        boolean sure = judge(levelAt(dimension, x, y, z), brightestNextTo(dimension, x, y, z));
        reads += chunksRead - before;
        return sure || ++looks >= MAX_LOOKS || reads >= MAX_READS;
      }
    }

    /**
     * @param here    Light level at the place of the block, -1 if it is not known
     * @param next    The brightest level next to it, -1 if it is not known
     * @return True if the level is sure
     */
    boolean judge(int here, int next) {
      if (here < 0) {
        return false;
      }
      if (here == 0) {
        // It would be lit by itself.
        setLevel(0);
        return true;
      }
      if (next >= 0 && here >= next) {
        if (agreeing > 0 && here != level) {
          // The light depends on something else than the block state.
          setLevel(0);
          return true;
        }
        setLevel(here);
        return ++agreeing >= ENOUGH;
      }
      if (here < level) {
        setLevel(0);
        return agreeing > 0;
      }
      return false;
    }

    private void setLevel(int level) {
      if (level != this.level) {
        this.level = level;
        save(blockState, level);
      }
    }
  }

  private int brightestNextTo(Dimension dimension, int x, int y, int z) {
    int brightest = 0;
    int[][] places = {{x - 1, y, z}, {x + 1, y, z}, {x, y - 1, z}, {x, y + 1, z}, {x, y, z - 1}, {x, y, z + 1}};
    for (int[] place : places) {
      int level = levelAt(dimension, place[0], place[1], place[2]);
      if (level < 0) {
        return -1;
      }
      brightest = Math.max(brightest, level);
    }
    return brightest;
  }

  /** @return The level of the light from blocks in the world, -1 if it is not known */
  private int levelAt(Dimension dimension, int x, int y, int z) {
    long now = System.nanoTime();
    if (dimension != cachedDimension || now - lastUse > CACHE_NANOS) {
      cache.clear();
      cachedDimension = dimension;
    }
    lastUse = now;
    ChunkPosition position = new ChunkPosition(x >> 4, z >> 4);
    ChunkLight chunk = cache.get(position);
    if (chunk == null) {
      chunk = ChunkLight.read(dimension, position);
      chunksRead++;
      cache.put(position, chunk);
    }
    return chunk.level(x & 15, y, z & 15);
  }

  /** The light of a chunk of the world. */
  static final class ChunkLight {
    private static final String[] LIGHT_IS_VALID = {".isLightOn", ".Level.isLightOn", ".Level.LightPopulated"};
    /** Starlight and ScalableLux write light like the game, but set isLightOn to false. */
    private static final String STARLIGHT = ".starlight.light_version";
    private static final String[] SECTIONS = {".sections", ".Level.Sections"};

    private final boolean valid;
    private final Map<Integer, byte[]> sections = new HashMap<>();

    private ChunkLight(boolean valid) {
      this.valid = valid;
    }

    static ChunkLight read(Dimension dimension, ChunkPosition position) {
      Region region = dimension.getRegion(position.getRegionPosition());
      if (region instanceof MCRegion) {
        Set<String> request = new HashSet<>(Set.of(LIGHT_IS_VALID));
        request.addAll(Set.of(SECTIONS));
        request.add(STARLIGHT);
        try {
          Map<String, Tag> data = ((MCRegion) region).getChunkTags(position, request, new Mutable<>(0));
          if (data != null) {
            return of(data);
          }
        } catch (Exception e) {
          Log.infof("Mod blocks: could not read the light of chunk %s: %s", position, e.getMessage());
        }
      }
      return new ChunkLight(false);
    }

    static ChunkLight of(Map<String, Tag> data) {
      boolean valid = data.containsKey(STARLIGHT) && !data.get(STARLIGHT).isError();
      for (String name : LIGHT_IS_VALID) {
        valid |= data.containsKey(name) && data.get(name).byteValue(0) != 0;
      }
      ChunkLight chunk = new ChunkLight(valid);
      if (valid) {
        for (String name : SECTIONS) {
          Tag sections = data.get(name);
          if (sections == null || !sections.isList()) {
            continue;
          }
          for (SpecificTag section : sections.asList()) {
            byte[] levels = section.get("BlockLight").byteArray();
            if (levels.length == 2048) {
              chunk.sections.put(section.get("Y").byteValue(0), levels);
            }
          }
        }
      }
      return chunk;
    }

    int level(int x, int y, int z) {
      if (!valid) {
        return -1;
      }
      byte[] levels = sections.get(y >> 4);
      if (levels == null) {
        return 0; // the game leaves out sections without any light
      }
      int index = (y & 15) << 8 | z << 4 | x;
      return levels[index >> 1] >> (index & 1) * 4 & 15;
    }
  }
}
