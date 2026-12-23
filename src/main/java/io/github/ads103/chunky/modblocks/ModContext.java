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

import se.llbit.chunky.PersistentSettings;
import se.llbit.chunky.main.Chunky;
import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.chunky.renderer.scene.SceneManager;
import se.llbit.chunky.resources.ResourcePackLoader;
import se.llbit.chunky.world.World;
import se.llbit.json.JsonValue;
import se.llbit.log.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Decides which mods are used and keeps {@link ModAssets} in step with that.
 *
 * <p>The decision depends on things that change while Chunky runs: the settings of the scene (which
 * are loaded before the blocks of the scene are looked up), the world that is loaded, and the
 * resource packs that are enabled. Chunky has no event for any of these that a plugin can listen
 * to, so {@link #sync()} looks at them each time a block of a mod is looked up and only does work
 * when one of them is not the same object as the last time.
 *
 * <p>Which settings apply: the ones saved in the scene if it has any, otherwise the default in the
 * Chunky settings, otherwise the built-in default (find the mods next to the world).
 */
public final class ModContext {
  /**
   * Mods can also be given with a JVM option, for headless use:
   * {@code -Dchunky.modblocks.paths=/path/to/mods:/path/to/other.jar}
   * (separated like a class path). They are used in addition to the settings.
   */
  public static final String PATHS_PROPERTY = "chunky.modblocks.paths";

  /** Where the settings that are used come from. */
  public enum Origin {
    SCENE("saved with this scene"),
    DEFAULT_SETTINGS("the default for new scenes"),
    BUILT_IN("built-in defaults");

    public final String description;

    Origin(String description) {
      this.description = description;
    }
  }

  /** The result of working out which mods to use. */
  public static final class Effective {
    public final Origin origin;
    public final ModBlocksConfig config;
    /** The folder of the loaded world or null if there is none. */
    public final File worldDirectory;
    /** What was found next to the world. */
    public final List<File> detected;
    /** Everything that is searched for mods: the configured paths, then the detected ones. */
    public final List<File> roots;

    Effective(Origin origin, ModBlocksConfig config, File worldDirectory, List<File> detected,
        List<File> roots) {
      this.origin = origin;
      this.config = config;
      this.worldDirectory = worldDirectory;
      this.detected = Collections.unmodifiableList(detected);
      this.roots = Collections.unmodifiableList(roots);
    }
  }

  /** The things the decision depends on. */
  private static final class Inputs {
    final JsonValue scene;
    final JsonValue global;
    final World world;
    final List<File> packs;
    final String property;

    Inputs(JsonValue scene, JsonValue global, World world, List<File> packs, String property) {
      this.scene = scene;
      this.global = global;
      this.world = world;
      this.packs = packs;
      this.property = property;
    }

    boolean sameAs(Inputs other) {
      return scene == other.scene
        && global == other.global
        && world == other.world
        && packs.equals(other.packs)
        && Objects.equals(property, other.property);
    }
  }

  private final Supplier<Scene> sceneSource;
  private final Supplier<List<File>> packSource;
  private final LightLevels lightLevels;
  private final Object lock = new Object();
  private volatile Inputs applied = null;
  private volatile Effective effective = null;
  private volatile List<File> appliedPacks = null;

  private final Set<String> approximatedBlocks = ConcurrentHashMap.newKeySet();
  private final Set<String> unknownNamespaces = ConcurrentHashMap.newKeySet();

  public ModContext(Chunky chunky) {
    this(new SceneLookup(chunky), ResourcePackLoader::getLoadedResourcePacks);
  }

  /** For tests: where the current scene and the enabled resource packs come from. */
  ModContext(Supplier<Scene> sceneSource, Supplier<List<File>> packSource) {
    this.sceneSource = sceneSource;
    this.packSource = packSource;
    this.lightLevels = new LightLevels(sceneSource);
  }

  /**
   * Make sure {@link ModAssets} uses the mods that belong to the scene that is being loaded. Cheap
   * if nothing changed.
   */
  public void sync() {
    Inputs inputs = readInputs();
    Inputs last = applied;
    if (last != null && last.sameAs(inputs) && !ModAssets.packsNeedReopening()) {
      return;
    }
    synchronized (lock) {
      last = applied;
      boolean reopenPacks = ModAssets.packsNeedReopening();
      if (last != null && last.sameAs(inputs) && !reopenPacks) {
        return;
      }
      Effective decided = resolve(inputs);
      Effective previous = effective;
      boolean sourcesChanged = previous == null
        || !previous.roots.equals(decided.roots)
        || !inputs.packs.equals(appliedPacks)
        || reopenPacks;
      if (sourcesChanged) {
        ModAssets.configure(decided.roots, inputs.packs);
        approximatedBlocks.clear();
        unknownNamespaces.clear();
        appliedPacks = inputs.packs;
        if (previous == null || !previous.roots.equals(decided.roots)) {
          if (decided.roots.isEmpty()) {
            Log.info("Mod blocks: no mods found. Add them in the Mod Blocks tab.");
          } else {
            Log.infof("Mod blocks: using %s (%s)", decided.roots, decided.origin.description);
          }
        }
      }
      effective = decided;
      applied = inputs;
    }
  }

  /** @return What was decided the last time {@link #sync()} did work (null before that). */
  public Effective effective() {
    return effective;
  }

  /**
   * Work out which mods would be used for a scene, without applying anything. For the user
   * interface.
   */
  public Effective preview(Scene scene) {
    return resolve(readInputs(scene));
  }

  /** Save the settings with the scene (the scene file has them after it is saved). */
  public void saveToScene(Scene scene, ModBlocksConfig config) {
    scene.setAdditionalData(ModBlocksConfig.KEY, config.toJson());
  }

  /** Save the settings as the default for scenes that have none of their own. */
  public void saveAsDefault(ModBlocksConfig config) {
    PersistentSettings.settings.set(ModBlocksConfig.KEY, config.toJson());
    PersistentSettings.save();
  }

  /**
   * @param blockState Name of the block with its properties
   * @return Finds out how much light the block gives off, null if that is turned off
   */
  LightLevels.Guess lightOf(String blockState) {
    Effective current = effective;
    return current != null && current.config.light() ? lightLevels.new Guess(blockState) : null;
  }

  /** @return True if this thread is loading the scene (and not, for example, the map) */
  boolean isLoadingScene() {
    Scene scene = sceneSource.get();
    return scene != null && Thread.holdsLock(scene);
  }

  /** Remember that a block could not be drawn with its real model. */
  void noteApproximated(String block) {
    if (approximatedBlocks.size() < 5000) {
      approximatedBlocks.add(block);
    }
  }

  /** Remember that blocks of a mod were found in the world but no mod provides that namespace. */
  void noteUnknownNamespace(String namespace) {
    if (unknownNamespaces.size() < 5000) {
      unknownNamespaces.add(namespace);
    }
  }

  /** @return Blocks drawn as a cube because their model needs code of the mod. */
  public Set<String> approximatedBlocks() {
    return new java.util.TreeSet<>(approximatedBlocks);
  }

  /** @return Namespaces of blocks that the world has and that were not found in any mod. */
  public Set<String> unknownNamespaces() {
    return new java.util.TreeSet<>(unknownNamespaces);
  }

  private Inputs readInputs() {
    return readInputs(sceneSource.get());
  }

  private Inputs readInputs(Scene scene) {
    JsonValue sceneValue = scene == null ? null : scene.getAdditionalData(ModBlocksConfig.KEY);
    JsonValue globalValue = PersistentSettings.settings.get(ModBlocksConfig.KEY);
    World world = scene == null ? null : scene.getWorld();
    return new Inputs(sceneValue, globalValue, world, packSource.get(),
      System.getProperty(PATHS_PROPERTY));
  }

  private static Effective resolve(Inputs inputs) {
    ModBlocksConfig config = ModBlocksConfig.fromJson(inputs.scene);
    Origin origin = Origin.SCENE;
    if (config == null) {
      config = ModBlocksConfig.fromJson(inputs.global);
      origin = Origin.DEFAULT_SETTINGS;
    }
    if (config == null) {
      config = ModBlocksConfig.defaults();
      origin = Origin.BUILT_IN;
    }

    Set<File> roots = new LinkedHashSet<>();
    for (String path : config.paths()) {
      roots.add(new File(path));
    }
    if (inputs.property != null) {
      for (String path : inputs.property.split(File.pathSeparator)) {
        if (!path.trim().isEmpty()) {
          roots.add(new File(path.trim()));
        }
      }
    }

    File worldDirectory = inputs.world == null ? null : inputs.world.getWorldDirectory();
    List<File> detected = Collections.emptyList();
    if (config.autoDetect() && worldDirectory != null) {
      detected = ModAssets.detectRoots(worldDirectory);
      roots.addAll(detected);
    }
    return new Effective(origin, config, worldDirectory, new ArrayList<>(detected),
      new ArrayList<>(roots));
  }

  /**
   * Finds the scene of Chunky. The scene manager is asked for only once because
   * {@link Chunky#getSceneManager()} locks the Chunky object, and this is called from the threads
   * that load chunks while they hold the lock of the scene.
   */
  private static final class SceneLookup implements Supplier<Scene> {
    private final Chunky chunky;
    private volatile SceneManager manager;

    SceneLookup(Chunky chunky) {
      this.chunky = chunky;
    }

    @Override
    public Scene get() {
      SceneManager current = manager;
      if (current == null) {
        if (!chunky.sceneInitialized()) {
          return null;
        }
        current = chunky.getSceneManager();
        manager = current;
      }
      return current.getScene();
    }
  }
}
