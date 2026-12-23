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

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import se.llbit.chunky.resources.LayeredResourcePacks;
import se.llbit.chunky.resources.MinecraftFinder;
import se.llbit.chunky.resources.Texture;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonValue;
import se.llbit.log.Log;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Finds the assets (blockstates, models and textures) of mods. Mods are Minecraft mod jars (or
 * directories laid out like a resource pack) and are not loaded like resource packs because a mod
 * pack has hundreds of them: they are indexed by namespace and only the jars that provide a
 * namespace that is actually used by the world are read.
 *
 * <p>Which sources are used is decided by {@link ModContext}, which calls {@link #configure} when
 * the settings, the loaded world or the enabled resource packs change.
 *
 * <p>Look-up order for a resource: the resource packs that are enabled in Chunky (so that a pack can
 * re-texture a mod), then the mod sources that provide the namespace (the source with the most
 * files in the namespace first, so that the mod owning the namespace wins over its addons), then
 * for the {@code minecraft} namespace the Minecraft jar.
 */
public final class ModAssets {
  private static final Object LOCK = new Object();

  /** The mod jars, directories of jars and resource-pack-like directories that are used. */
  private static volatile List<File> configuredRoots = Collections.emptyList();
  /**
   * The resource packs that are enabled in Chunky. This is a private copy of the list because the
   * file systems of the packs are shared with Chunky, so it must never be closed here.
   */
  private static volatile LayeredResourcePacks packs = null;
  private static volatile boolean packsBroken = false;
  private static volatile Index index = null;
  private static volatile Source vanilla = null;
  private static volatile File vanillaFile = null;

  private ModAssets() {
  }

  /**
   * Set where mod assets come from and forget everything that was loaded from the old sources.
   *
   * @param roots         Mod jars, directories of mod jars or resource-pack-like directories
   * @param resourcePacks The resource packs that are enabled in Chunky, in search order (the first
   *                      pack that has a resource wins)
   */
  public static void configure(List<File> roots, List<File> resourcePacks) {
    LayeredResourcePacks layered = new LayeredResourcePacks();
    for (File pack : resourcePacks) {
      try {
        layered.addResourcePack(pack);
      } catch (IOException | RuntimeException e) {
        Log.warnf("Could not open resource pack %s: %s", pack, e.getMessage());
      }
    }
    synchronized (LOCK) {
      configuredRoots = Collections.unmodifiableList(new ArrayList<>(roots));
      packs = layered;
      packsBroken = false;
    }
    reset();
  }

  /**
   * @return True if reading from a resource pack failed because its file system was closed by
   * someone else, so the packs have to be opened again.
   */
  static boolean packsNeedReopening() {
    return packsBroken;
  }

  /**
   * Find the mods that belong to a world in the folder of the game: if the world is in
   * <code>&lt;game dir&gt;/saves/&lt;world&gt;</code>, the mods are in <code>&lt;game dir&gt;/mods</code>.
   * Assets that other mods generate when the game starts are included too.
   *
   * @return The sources that were found. Empty if the world is not in a saves directory.
   */
  public static List<File> detectRoots(File worldDirectory) {
    File saves = worldDirectory.getAbsoluteFile().getParentFile();
    if (saves == null || !saves.getName().equals("saves")) {
      return Collections.emptyList();
    }
    File gameDirectory = saves.getParentFile();
    if (gameDirectory == null) {
      return Collections.emptyList();
    }
    List<File> roots = new ArrayList<>();
    File mods = new File(gameDirectory, "mods");
    if (mods.isDirectory()) {
      roots.add(mods);
    }
    // KubeJS (and similar) keep custom assets in a directory laid out like a resource pack.
    File kubeJs = new File(gameDirectory, "kubejs");
    if (new File(kubeJs, "assets").isDirectory()) {
      roots.add(kubeJs);
    }
    // Modpacks have packs for everybody who plays them in the folders of the mods that load such packs
    // (Open Loader, Paxi, Global Packs).
    for (String folder : new String[] {"config/openloader/packs", "config/openloader/resources",
        "config/paxi/resourcepacks", "global_packs/required_resources"}) {
      File[] packs = new File(gameDirectory, folder).listFiles(
        f -> new File(f, "assets").isDirectory() || f.getName().toLowerCase().endsWith(".zip"));
      if (packs != null) {
        Arrays.sort(packs, Comparator.comparing(File::getName));
        roots.addAll(Arrays.asList(packs));
      }
    }
    // Mods that make models and textures while the game starts (Moonlight Lib: Supplementaries,
    // Amendments, ...) keep them in generated resource packs that the game loads from here.
    File[] generated = new File(gameDirectory, "dynamic-resource-pack-cache").listFiles(
      f -> f.isDirectory() && new File(f, "assets").isDirectory());
    if (generated != null) {
      Arrays.sort(generated, Comparator.comparing(File::getName));
      roots.addAll(Arrays.asList(generated));
    }
    return roots;
  }

  /**
   * Forget everything that was indexed and cached. Called when the resource packs are reloaded.
   */
  public static void reset() {
    synchronized (LOCK) {
      index = null;
      vanilla = null;
      vanillaFile = null;
    }
    ZipPool.closeAll();
    ModTextures.reset();
    ObjModel.reset();
    ModModels.reset();
    ModBlockStates.reset();
    ModBaker.reset();
  }

  /**
   * @return True if the given namespace is provided by one of the mod sources.
   */
  public static boolean hasNamespace(String namespace) {
    return index().sourcesFor(namespace).size() > 0;
  }

  /**
   * @return The number of mod jars and directories that are searched
   */
  public static int sourceCount() {
    return index().sourceCount;
  }

  /**
   * @return The namespaces that are provided by the configured mod sources
   */
  public static Set<String> namespaces() {
    return Collections.unmodifiableSet(index().byNamespace.keySet());
  }

  /**
   * Read a resource.
   *
   * @param path Path of the resource, for example {@code assets/ae2/blockstates/controller.json}
   * @return The bytes of the resource or null if it does not exist
   */
  public static byte[] read(String path) {
    if (!isSafe(path)) {
      Log.warnf("Ignoring suspicious resource path: %s", path);
      return null;
    }

    byte[] data = readFromResourcePacks(path);
    if (data != null) {
      return data;
    }

    String namespace = namespaceOf(path);
    if (namespace == null) {
      return null;
    }
    for (Source source : index().sourcesFor(namespace)) {
      data = source.read(path);
      if (data != null) {
        return data;
      }
    }

    if (namespace.equals(ResourceLocation.DEFAULT_NAMESPACE)) {
      // Models and block states of Minecraft are needed to resolve the parents of mod models even
      // if the default textures are disabled.
      Source vanilla = vanillaSource();
      if (vanilla != null) {
        return vanilla.read(path);
      }
    }
    return null;
  }

  /** @return True if the mods say with a block tag that this is glass */
  static boolean isGlass(String blockName) {
    return index().glass().contains(blockName);
  }

  /**
   * Find the texture of a block whose files do not say which one it is: the one whose name has all words of
   * the name of the block, and not much else.
   *
   * @return null if there is none
   */
  static ResourceLocation findTexture(ResourceLocation name) {
    Set<String> words = words(name.path.substring(name.path.lastIndexOf('/') + 1));
    String best = null;
    int bestScore = Integer.MAX_VALUE;
    for (String texture : index().textures(name.namespace)) {
      Set<String> have = words(texture);
      if (have.containsAll(words)) {
        // The name of a texture for one side has a word more. Front and side look better than the bottom.
        int score = (have.size() - words.size()) * 10 + texture.length()
          + (have.contains("side") || have.contains("front") || have.contains("all") ? -9 : 0);
        if (score < bestScore) {
          bestScore = score;
          best = texture;
        }
      }
    }
    return best == null ? null : new ResourceLocation(name.namespace, best);
  }

  /**
   * Find the texture for a block that the game draws with code, by its name.
   *
   * @param kind    A word in the path has to begin with this, for example "chest"
   * @param words   The words that the path has to have
   * @param without Words that the path must not have
   * @param ratio   How many times as wide as high the image is
   * @return null if there is none
   */
  static Texture findEntityTexture(String namespace, String kind, Set<String> words, Set<String> without, int ratio) {
    Set<String> needed = new HashSet<>(words);
    needed.remove(namespace);
    Map<Integer, String> found = new TreeMap<>();
    for (String path : index().entityTextures(namespace)) {
      Set<String> have = words(path);
      if (have.stream().anyMatch(word -> word.startsWith(kind)) && needed.stream().allMatch(word -> hasWord(have, word))
        && without.stream().noneMatch(word -> hasWord(have, word))) {
        long others = have.stream().filter(word -> !word.startsWith(kind) && !NEUTRAL.contains(word) && !word.equals(namespace)
          && !hasWord(needed, word)).count();
        found.putIfAbsent((int) others * 1000 + path.length(), path);
      }
    }
    if (needed.isEmpty() && found.size() > 1) {
      found.keySet().removeIf(score -> score >= 1000);
    }
    for (String path : found.values()) {
      Texture texture = ModTextures.get(new ResourceLocation(namespace, path));
      if (texture != ModTextures.MISSING && texture.getWidth() == texture.getHeight() * ratio) {
        return texture;
      }
    }
    // Mods that change blocks of the game have the texture of the game, and some mods put theirs next to it.
    return namespace.equals(ResourceLocation.DEFAULT_NAMESPACE) ? null : findGameTexture(kind, needed, without, ratio);
  }

  private static Texture findGameTexture(String kind, Set<String> words, Set<String> without, int ratio) {
    String best = null;
    int bestCount = 0;
    for (String path : index().entityTextures(ResourceLocation.DEFAULT_NAMESPACE)) {
      Set<String> have = words(path);
      if (path.startsWith("entity/" + kind) && without.stream().noneMatch(have::contains)) {
        have.removeIf(word -> word.startsWith(kind) || NEUTRAL.contains(word));
        if (have.size() > bestCount && words.containsAll(have)) {
          bestCount = have.size();
          best = path;
        }
      }
    }
    Texture texture = best == null ? ModTextures.MISSING : ModTextures.get(new ResourceLocation(ResourceLocation.DEFAULT_NAMESPACE, best));
    return texture != ModTextures.MISSING && texture.getWidth() == texture.getHeight() * ratio ? texture : null;
  }

  /** Words in the paths of textures that tell nothing about the block. */
  private static final Set<String> NEUTRAL = new HashSet<>(Arrays.asList("entity", "normal", "single"));

  /** @return True if one of the words is this one or a longer or shorter form of it (trap, trapped) */
  private static boolean hasWord(Set<String> words, String word) {
    return words.contains(word)
      || words.stream().anyMatch(other -> Math.min(word.length(), other.length()) > 3 && (word.startsWith(other) || other.startsWith(word)));
  }

  static Set<String> words(String path) {
    Set<String> words = new LinkedHashSet<>(Arrays.asList(path.split("[/_]")));
    words.remove("block");
    words.remove("");
    return words;
  }

  static boolean isSafe(String path) {
    return !path.isEmpty()
      && !path.startsWith("/")
      && path.indexOf('\\') < 0
      && path.indexOf('\0') < 0
      && !path.equals("..")
      && !path.startsWith("../")
      && !path.endsWith("/..")
      && !path.contains("/../");
  }

  private static String namespaceOf(String path) {
    if (!path.startsWith("assets/")) {
      return null;
    }
    int slash = path.indexOf('/', 7);
    return slash > 7 ? path.substring(7, slash) : null;
  }

  private static byte[] readFromResourcePacks(String path) {
    LayeredResourcePacks current = packs;
    if (current == null) {
      return null;
    }
    try {
      Optional<InputStream> in = current.getInputStream(path);
      if (in.isPresent()) {
        try (InputStream stream = in.get()) {
          return stream.readAllBytes();
        }
      }
    } catch (IOException e) {
      // not found in the packs
    } catch (RuntimeException e) {
      // Chunky closes the file system of a pack when the packs are reloaded (the file systems are
      // shared). ClosedFileSystemException is not an IOException.
      packsBroken = true;
    }
    return null;
  }

  private static Source vanillaSource() {
    File jar = MinecraftFinder.getMinecraftJar();
    if (jar == null) {
      return null;
    }
    synchronized (LOCK) {
      if (vanilla == null || !jar.equals(vanillaFile)) {
        vanillaFile = jar;
        vanilla = new JarSource(jar);
      }
      return vanilla;
    }
  }

  private static Index index() {
    Index current = index;
    if (current != null) {
      return current;
    }
    synchronized (LOCK) {
      if (index == null) {
        index = buildIndex();
      }
      return index;
    }
  }

  private static Index buildIndex() {
    long start = System.nanoTime();
    Set<File> roots = new LinkedHashSet<>(configuredRoots);

    List<Source> sources = new ArrayList<>();
    for (File root : roots) {
      sources.addAll(expand(root));
    }
    int count = sources.size();

    // Scanning a jar means reading its directory, so use all cores for that. Mods can contain other mods as
    // jars. They come last, a mod that is installed itself is preferred.
    Map<Source, Map<String, Integer>> scans = new HashMap<>();
    for (List<Source> next = sources; !next.isEmpty(); ) {
      List<Source> current = next;
      List<Map<String, Integer>> results = new ArrayList<>(Collections.nCopies(current.size(), null));
      java.util.stream.IntStream.range(0, current.size()).parallel()
        .forEach(i -> results.set(i, current.get(i).scan()));
      next = new ArrayList<>();
      for (int i = 0; i < current.size(); i++) {
        scans.put(current.get(i), results.get(i));
        next.addAll(current.get(i).nested);
      }
      sources = new ArrayList<>(sources);
      sources.addAll(next);
    }

    // namespace -> sources, the source with the most files in a namespace first.
    Map<String, List<Source>> byNamespace = new LinkedHashMap<>();
    for (Source source : sources) {
      for (String namespace : scans.get(source).keySet()) {
        byNamespace.computeIfAbsent(namespace, k -> new ArrayList<>()).add(source);
      }
    }
    for (Map.Entry<String, List<Source>> entry : byNamespace.entrySet()) {
      String namespace = entry.getKey();
      entry.getValue().sort(Comparator.comparingInt(
        (Source s) -> -scans.get(s).getOrDefault(namespace, 0)));
    }

    Log.infof("Indexed %d mod asset sources with %d namespaces in %d ms", count,
      byNamespace.size(), (System.nanoTime() - start) / 1_000_000);
    return new Index(byNamespace, sources, count);
  }

  /**
   * Expand a configured file into sources: a jar or zip is one source, a directory with an
   * {@code assets} directory is one source, any other directory is searched for jars.
   */
  static List<Source> expand(File root) {
    if (root.isFile()) {
      String name = root.getName().toLowerCase();
      if (name.endsWith(".jar") || name.endsWith(".zip")) {
        return Collections.singletonList(new JarSource(root));
      }
      return Collections.emptyList();
    }
    if (root.isDirectory()) {
      if (new File(root, "assets").isDirectory()) {
        return Collections.singletonList(new DirSource(root.toPath()));
      }
      File[] jars = root.listFiles(
        f -> f.isFile() && f.getName().toLowerCase().endsWith(".jar"));
      if (jars == null) {
        return Collections.emptyList();
      }
      Arrays.sort(jars, Comparator.comparing(File::getName));
      List<Source> sources = new ArrayList<>(jars.length);
      for (File jar : jars) {
        sources.add(new JarSource(jar));
      }
      return sources;
    }
    Log.warnf("Mod assets path does not exist: %s", root);
    return Collections.emptyList();
  }

  private static final class Index {
    final Map<String, List<Source>> byNamespace;
    final int sourceCount;
    private final List<Source> sources;
    private static final Set<String> NOT_FOR_ENTITIES = new HashSet<>(Arrays.asList(
      "block/", "blocks/", "item/", "items/", "gui/", "particle/", "painting/", "mob_effect/"));
    private final Map<String, List<String>> textures = new ConcurrentHashMap<>();
    private final Map<String, List<String>> entityTextures = new ConcurrentHashMap<>();
    private Set<String> glass = null;

    Index(Map<String, List<Source>> byNamespace, List<Source> sources, int sourceCount) {
      this.byNamespace = byNamespace;
      this.sourceCount = sourceCount;
      this.sources = sources;
    }

    synchronized Set<String> glass() {
      if (glass == null) {
        glass = new HashSet<>();
        for (Source source : sources) {
          for (String file : source.glassTags) {
            byte[] data = source.read(file);
            JsonObject tag = data == null ? null : ModModels.parse(data, file);
            if (tag != null) {
              for (JsonValue value : tag.get("values").array()) {
                // An entry can be an object if it is optional. Other tags (#) of this kind are read anyway.
                glass.add(value.isObject() ? value.object().get("id").asString("") : value.asString(""));
              }
            }
          }
        }
      }
      return glass;
    }

    /** @return The names of the block textures of a mod */
    List<String> textures(String namespace) {
      return textures.computeIfAbsent(namespace, k -> {
        List<String> names = new ArrayList<>();
        for (Source source : sourcesFor(namespace)) {
          names.addAll(source.list("assets/" + namespace + "/textures/block/", ".png"));
        }
        names.replaceAll(name -> "block/" + name);
        Collections.sort(names);
        return names;
      });
    }

    /** @return The names of the textures of a mod that are not for blocks with models, items or the interface */
    List<String> entityTextures(String namespace) {
      return entityTextures.computeIfAbsent(namespace, k -> {
        Set<String> names = new TreeSet<>();
        List<Source> sources = new ArrayList<>(sourcesFor(namespace));
        if (namespace.equals(ResourceLocation.DEFAULT_NAMESPACE) && vanillaSource() != null) {
          sources.add(vanillaSource());
        }
        for (Source source : sources) {
          names.addAll(source.list("assets/" + namespace + "/textures/", ".png"));
        }
        names.removeIf(name -> NOT_FOR_ENTITIES.contains(name.substring(0, name.indexOf('/') + 1)));
        return new ArrayList<>(names);
      });
    }

    List<Source> sourcesFor(String namespace) {
      return byNamespace.getOrDefault(namespace, Collections.emptyList());
    }
  }

  /** A place resources can be read from. */
  abstract static class Source {
    /** The names that mod loaders and Minecraft have for the tags with all glass blocks. */
    private static final Pattern GLASS_TAG = Pattern.compile(
      "data/(?:c|forge|minecraft)/tags/blocks?/(?:glass(?:_blocks)?(?:/.*)?|impermeable)\\.json");

    /** Files of tags that contain glass, found by {@link #scan()}. */
    final List<String> glassTags = new ArrayList<>();
    /** Jars inside of this one, found by {@link #scan()}. */
    final List<Source> nested = new ArrayList<>();

    /** @return The number of files per namespace in this source. */
    abstract Map<String, Integer> scan();

    /** @return The names of the files in a folder and below, without the folder and the extension */
    abstract List<String> list(String folder, String extension);

    /**
     * Open a jar inside of this one. It is kept in memory, so jars without assets (most of them are libraries)
     * are dropped again.
     */
    final void addNested(Path jar) {
      try {
        FileSystem files = FileSystems.newFileSystem(jar);
        Path root = files.getPath("/");
        if (Files.isDirectory(root.resolve("assets")) || Files.isDirectory(root.resolve("META-INF/jars"))
          || Files.isDirectory(root.resolve("META-INF/jarjar"))) {
          nested.add(new DirSource(root));
        } else {
          files.close();
        }
      } catch (IOException | RuntimeException e) {
        Log.warnf("Could not read %s in %s: %s", jar, this, e.getMessage());
      }
    }

    /** Look at one file while scanning. */
    final void see(String name, Map<String, Integer> counts) {
      if (name.startsWith("assets/")) {
        int slash = name.indexOf('/', 7);
        if (slash > 7) {
          counts.merge(name.substring(7, slash), 1, Integer::sum);
        }
      } else if (name.startsWith("data/") && GLASS_TAG.matcher(name).matches()) {
        glassTags.add(name);
      }
    }

    /** @return The bytes of the resource or null if the source does not have it. */
    abstract byte[] read(String path);
  }

  /** A mod jar or zip file. */
  static final class JarSource extends Source {
    private final File file;
    /**
     * The hash codes of the names of all files, null as long as they are not known. Hundreds of mods can have
     * files in the same namespace (many have some for Minecraft), and opening a jar just to see that it does not
     * have a file takes long.
     */
    private volatile IntOpenHashSet names = null;

    JarSource(File file) {
      this.file = file;
    }

    @Override
    Map<String, Integer> scan() {
      Map<String, Integer> counts = new HashMap<>();
      IntOpenHashSet names = new IntOpenHashSet();
      try (ZipFile zip = new ZipFile(file)) {
        List<String> jars = new ArrayList<>();
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
          ZipEntry entry = entries.nextElement();
          if (!entry.isDirectory()) {
            see(entry.getName(), counts);
            names.add(entry.getName().hashCode());
            if (entry.getName().endsWith(".jar")) {
              jars.add(entry.getName());
            }
          }
        }
        this.names = names;
        if (!jars.isEmpty()) {
          try (FileSystem files = FileSystems.newFileSystem(file.toPath())) {
            for (String jar : jars) {
              addNested(files.getPath(jar));
            }
          }
        }
      } catch (IOException | RuntimeException e) {
        Log.warnf("Could not read %s: %s", file, e.getMessage());
      }
      return counts;
    }

    @Override
    List<String> list(String folder, String extension) {
      try (ZipFile zip = new ZipFile(file)) {
        return zip.stream().map(ZipEntry::getName)
          .filter(name -> name.startsWith(folder) && name.endsWith(extension))
          .map(name -> name.substring(folder.length(), name.length() - extension.length()))
          .collect(Collectors.toList());
      } catch (IOException | RuntimeException e) {
        return Collections.emptyList();
      }
    }

    @Override
    byte[] read(String path) {
      IntOpenHashSet names = this.names;
      if (names != null && !names.contains(path.hashCode())) {
        return null;
      }
      try {
        return ZipPool.read(file, path);
      } catch (IOException | RuntimeException e) {
        Log.warnf("Could not read %s from %s: %s", path, file, e.getMessage());
        return null;
      }
    }

    @Override
    public String toString() {
      return file.toString();
    }
  }

  /** A directory laid out like a resource pack. */
  static final class DirSource extends Source {
    private final Path root;

    DirSource(Path root) {
      this.root = root.toAbsolutePath().normalize();
    }

    @Override
    Map<String, Integer> scan() {
      Map<String, Integer> counts = new HashMap<>();
      for (String folder : new String[] {"assets", "data"}) {
        for (String name : list(folder, "")) {
          see(folder + name, counts);
        }
      }
      Path jars = root.resolve("META-INF");
      if (Files.isDirectory(jars)) {
        try (java.util.stream.Stream<Path> files = Files.walk(jars)) {
          files.filter(f -> f.toString().endsWith(".jar") && Files.isRegularFile(f)).forEach(this::addNested);
        } catch (IOException | RuntimeException e) {
          Log.warnf("Could not read %s: %s", jars, e.getMessage());
        }
      }
      return counts;
    }

    @Override
    List<String> list(String folder, String extension) {
      Path start = root.resolve(folder);
      if (!Files.isDirectory(start)) {
        return Collections.emptyList();
      }
      try (java.util.stream.Stream<Path> files = Files.walk(start)) {
        // The names in jars have slashes, also on Windows.
        return files.filter(Files::isRegularFile).map(file -> start.relativize(file).toString().replace('\\', '/'))
          .filter(name -> name.endsWith(extension))
          .map(name -> (folder.endsWith("/") ? "" : "/") + name.substring(0, name.length() - extension.length()))
          .collect(Collectors.toList());
      } catch (IOException | RuntimeException e) {
        Log.warnf("Could not read %s: %s", start, e.getMessage());
        return Collections.emptyList();
      }
    }

    @Override
    byte[] read(String path) {
      Path file = root.resolve(path).normalize();
      if (!file.startsWith(root) || !Files.isRegularFile(file)) {
        return null;
      }
      try {
        return Files.readAllBytes(file);
      } catch (IOException e) {
        return null;
      }
    }

    @Override
    public String toString() {
      return root.toString();
    }
  }

  /**
   * Keeps a limited number of jars open. A modpack has hundreds of jars, which can be more than the
   * number of files a process may open.
   */
  private static final class ZipPool {
    private static final int MAX_OPEN = 48;
    private static final Map<File, ZipFile> open = new LinkedHashMap<File, ZipFile>(16, 0.75f, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<File, ZipFile> eldest) {
        if (size() > MAX_OPEN) {
          try {
            eldest.getValue().close();
          } catch (IOException e) {
            // ignore
          }
          return true;
        }
        return false;
      }
    };

    static synchronized byte[] read(File file, String path) throws IOException {
      ZipFile zip = open.get(file);
      if (zip == null) {
        zip = new ZipFile(file);
        open.put(file, zip);
      }
      ZipEntry entry = zip.getEntry(path);
      if (entry == null || entry.isDirectory()) {
        return null;
      }
      try (InputStream in = zip.getInputStream(entry)) {
        return in.readAllBytes();
      }
    }

    static synchronized void closeAll() {
      for (ZipFile zip : open.values()) {
        try {
          zip.close();
        } catch (IOException e) {
          // ignore
        }
      }
      open.clear();
    }
  }
}
