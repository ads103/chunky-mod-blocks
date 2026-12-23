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

import se.llbit.chunky.model.QuadModel;
import se.llbit.chunky.model.Tint;
import se.llbit.chunky.resources.Texture;
import se.llbit.math.Quad;
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Turns models into the quads Chunky renders. This follows the model baking of the game so the
 * geometry and the texture mapping of blocks match.
 */
public final class ModBaker {

  /** The quads of one or more models. */
  public static final class Baked {
    public final List<Quad> quads = new ArrayList<>();
    public final List<Texture> textures = new ArrayList<>();
    public final List<Tint> tints = new ArrayList<>();
    /** True if the models contain a full cube without transparency (the block hides what is behind it). */
    public boolean fullOpaqueCube = false;
    /** True if the models could not be drawn exactly. */
    public boolean approximated = false;
    /** True if there is only a cube that stands for a model that could not be drawn at all. */
    boolean placeholder = false;
    /** If this is a fluid: what makes it look different next to other blocks. */
    FluidModel fluid = null;
    /** If this is a sign: the kind of sign. */
    SignText.Kind sign = null;
    /** The texture of that cube, null if there is none. */
    ResourceLocation placeholderTexture = null;
    /** True if one can see through a model like through colored glass. */
    boolean translucent = false;
    /** What is wrong with the model, to be logged after the name of the block, or null. */
    private String problem = null;

    public void add(Quad quad, Texture texture, Tint tint) {
      quads.add(quad);
      textures.add(texture);
      tints.add(tint);
    }

    public void addAll(Baked other) {
      quads.addAll(other.quads);
      textures.addAll(other.textures);
      tints.addAll(other.tints);
      fullOpaqueCube |= other.fullOpaqueCube;
      approximated |= other.approximated;
      translucent |= other.translucent;
    }

    boolean isTranslucent() {
      return translucent || textures.stream().anyMatch(ModTextures::isTranslucent);
    }
  }

  private static final Map<String, Baked> cache = new ConcurrentHashMap<>();
  /**
   * Quads that were baked before. Mods repeat the same few shapes (cubes, slabs, stairs, ...) in
   * thousands of models that only differ in their textures, so nearly all quads (97% in a pack of
   * 494 mods) are equal to a quad of another model. A quad is never changed after it was baked, so
   * models can share them. This takes the memory that a big pack needs from 4.7 GB to 1.3 GB.
   */
  private static final Map<QuadKey, Quad> quads = new ConcurrentHashMap<>();
  /** The models of a block state together. Many block states have the same models. */
  private static final Map<Together, ModelCells> cells = new ConcurrentHashMap<>();
  private static final Map<Look, ModelCells> looks = new ConcurrentHashMap<>();
  private static final Map<String, Optional<Baked>> madeByCode = new ConcurrentHashMap<>();

  private ModBaker() {
  }

  public static void reset() {
    cache.clear();
    quads.clear();
    cells.clear();
    looks.clear();
    madeByCode.clear();
    ContextTexture.reset();
    TintGuess.reset();
  }

  /** The values that make a quad (the baker only makes single sided quads), for finding equal ones. */
  private static final class QuadKey {
    private final double[] values;

    QuadKey(Quad quad) {
      values = new double[] {quad.o.x, quad.o.y, quad.o.z, quad.xv.x, quad.xv.y, quad.xv.z,
        quad.yv.x, quad.yv.y, quad.yv.z, quad.uv.x, quad.uv.y, quad.uv.z, quad.uv.w};
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof QuadKey && Arrays.equals(values, ((QuadKey) other).values);
    }

    @Override
    public int hashCode() {
      return Arrays.hashCode(values);
    }
  }

  /** @return An equal quad that was seen before, or this one */
  static Quad shared(Quad quad) {
    Quad previous = quads.putIfAbsent(new QuadKey(quad), quad);
    return previous != null ? previous : quad;
  }

  /** What happens to the sides between two blocks of the same kind. */
  enum InnerSides {
    DRAWN, HIDDEN_IF_TRANSLUCENT, HIDDEN
  }

  private record Together(List<Baked> models, InnerSides innerSides) {
  }

  /**
   * Put the models of a block state together and sort the quads by the cell that they are in.
   *
   * @param models Results of {@link #bake}
   */
  static ModelCells combine(List<Baked> models, InnerSides innerSides) {
    return cells.computeIfAbsent(new Together(models, innerSides), key -> {
      Baked all;
      if (models.size() == 1) {
        all = models.get(0);
      } else {
        all = new Baked();
        // A cube that stands for one part of a block would hide the parts that can be drawn.
        boolean hasParts = models.stream().anyMatch(model -> !model.placeholder && !model.quads.isEmpty());
        for (Baked model : models) {
          if (model.placeholder && hasParts) {
            all.approximated = true;
          } else {
            all.addAll(model);
          }
        }
      }
      if (!all.fullOpaqueCube && (innerSides == InnerSides.HIDDEN
        || innerSides == InnerSides.HIDDEN_IF_TRANSLUCENT && all.isTranslucent())) {
        all = hideInnerSides(all);
      }
      return ModelCells.split(all);
    });
  }

  /**
   * The game does not draw the sides between two blocks of glass, ice and the like. If the model is a cube,
   * make its sides disappear next to the same block.
   */
  private static Baked hideInnerSides(Baked model) {
    int[] sides = new int[model.quads.size()];
    int found = 0;
    for (int i = 0; i < sides.length; i++) {
      sides[i] = coveredSide(model.quads.get(i));
      if (sides[i] >= 0) {
        found |= 1 << sides[i];
      }
    }
    if (found != 0b111111) {
      return model;
    }
    Baked result = new Baked();
    result.approximated = model.approximated;
    for (int i = 0; i < sides.length; i++) {
      Quad quad = model.quads.get(i);
      Texture texture = model.textures.get(i);
      result.add(quad, sides[i] >= 0 ? ContextTexture.culled(texture, quad) : texture, model.tints.get(i));
    }
    return result;
  }

  /** @return The side of the block that the quad is on and that it covers completely, or -1 */
  private static int coveredSide(Quad quad) {
    double[][] bounds = bounds(quad);
    double[] normal = {quad.n.x, quad.n.y, quad.n.z};
    int side = -1;
    for (int axis = 0; axis < 3; axis++) {
      double min = bounds[0][axis];
      double max = bounds[1][axis];
      if (max - min < 1e-6) {
        double outside = normal[axis] < 0 ? 0 : 1;
        if (side >= 0 || Math.abs(min - outside) > 1e-6 || Math.abs(normal[axis]) < 0.999) {
          return -1;
        }
        side = axis * 2 + (int) outside;
      } else if (Math.abs(min) > 1e-6 || Math.abs(max - 1) > 1e-6) {
        return -1;
      }
    }
    return side;
  }

  private record Look(ModelCells cells, List<Integer> numbers) {
  }

  /**
   * @param looks What the textures that depend on the surroundings of the block show, see {@link Looks#read}
   */
  static ModelCells withLooks(ModelCells cells, int[] looks) {
    return ModBaker.looks.computeIfAbsent(new Look(cells, Arrays.stream(looks).boxed().toList()), k -> cells.withLooks(looks));
  }

  /**
   * Bake the model of a block state.
   *
   * @param blockName Name of the block (used to guess the color of tinted faces)
   * @param ref       Model with rotation
   */
  public static Baked bake(String blockName, ModBlockStates.ModelRef ref) {
    // The name of the block only matters for the guess of the tint, so blocks with the same guess
    // (nearly all of them) share the baked model instead of baking it again for each block.
    String tintHint = TintGuess.hint(blockName);
    String key = ref + "|" + tintHint;
    Baked baked = cache.get(key);
    if (baked == null) {
      baked = doBake(tintHint, ref);
      Baked previous = cache.putIfAbsent(key, baked);
      if (previous != null) {
        baked = previous;
      }
    }
    return baked;
  }

  /** Log what is wrong with a model, once for each block that is drawn with it. */
  static void logProblem(String blockName, Baked baked) {
    if (baked.problem != null) {
      ModModels.warnOnce("Block " + blockName + baked.problem);
    }
  }

  private static Baked doBake(String tintHint, ModBlockStates.ModelRef ref) {
    Baked baked = new Baked();
    ModelData model = ModModels.get(ref.model);
    if (model == null) {
      baked.problem = ": model " + ref.model + " not found";
      addPlaceholder(baked, null);
      return baked;
    }
    bakeModel(baked, model, null, Matrix.IDENTITY, tintHint, ref);
    removeMissingLayers(baked);
    baked.fullOpaqueCube = isFullOpaqueCube(baked);
    baked.translucent = model.isTranslucent();
    if (model.unsupportedLoader != null) {
      // Loaders of single mods. There are too many to know them all, and new ones all the time.
      baked.approximated = true;
      baked.problem = ": the shape is made by the code of a mod (" + model.unsupportedLoader + "), drawing "
        + (baked.quads.isEmpty() ? "a cube" : "what is in its file");
    }
    if (baked.quads.isEmpty() && !model.empty && (model.unsupportedLoader != null || !model.hasGeometry())) {
      if (model.unsupportedLoader == null && !model.builtinEntity && model.textures.isEmpty()) {
        // No elements and not even a particle texture (the model of air is just {}): the game
        // draws nothing for this block, so neither do we.
        return baked;
      }
      // There is nothing to draw: the model is made by code (chests, signs, ...). Show a cube with the
      // texture of the block so it does not vanish.
      if (model.builtinEntity) {
        baked.problem = " is drawn by the game's code, drawing a cube instead";
      } else if (model.unsupportedLoader == null) {
        baked.problem = ": model " + ref.model + " has no geometry";
      }
      addPlaceholder(baked, placeholderTexture(model));
    }
    return baked;
  }

  /**
   * Some files name textures that are not there: they belong to a mod that is not installed, or code makes them while
   * the game runs. Leave these out where there is something else to see.
   */
  private static void removeMissingLayers(Baked baked) {
    for (int i = baked.quads.size() - 1; i >= 0; i--) {
      if (baked.textures.get(i) == ModTextures.MISSING) {
        Quad quad = baked.quads.get(i);
        for (int other = 0; other < baked.quads.size(); other++) {
          if (baked.textures.get(other) != ModTextures.MISSING && covers(baked.quads.get(other), quad)) {
            baked.quads.remove(i);
            baked.textures.remove(i);
            baked.tints.remove(i);
            baked.approximated = true;
            break;
          }
        }
      }
    }
  }

  /** @return True if all sides of the block are covered by something that one can't see through */
  private static boolean isFullOpaqueCube(Baked baked) {
    int sides = 0;
    for (int i = 0; i < baked.quads.size(); i++) {
      int side = coveredSide(baked.quads.get(i));
      sides |= side >= 0 && ModTextures.isOpaque(baked.textures.get(i)) ? 1 << side : 0;
    }
    return sides == 0b111111;
  }

  /**
   * Bake a block that the game draws with code, see {@link EntityModels} and {@link FluidModel}.
   *
   * @param instead The model that is in the files of the mod
   * @return null if it is none of the kinds that are known
   */
  static Baked bakeByCode(String blockName, Map<String, String> properties, Baked instead) {
    return madeByCode.computeIfAbsent(ModBlockProvider.stateName(blockName, properties), k -> {
      ResourceLocation block = ResourceLocation.parse(blockName);
      Baked baked = EntityModels.bake(block, properties);
      String level = properties.getOrDefault("level", "");
      if (baked == null && instead.placeholderTexture != null && level.matches("[0-9]|1[0-5]")) {
        baked = FluidModel.bake(block, instead.placeholderTexture, Integer.parseInt(level));
      }
      return Optional.ofNullable(baked);
    }).orElse(null);
  }

  private static Texture particleTexture(ModelData model) {
    ResourceLocation particle = textureOf(model, "particle");
    return particle == null ? ModTextures.MISSING : ModTextures.get(particle);
  }

  /** @return The texture that says best what a block is, if its shape is not known */
  private static ResourceLocation placeholderTexture(ModelData model) {
    List<ResourceLocation> names = new ArrayList<>();
    names.add(textureOf(model, "particle"));
    for (String variable : model.textures.keySet()) {
      names.add(textureOf(model, variable));
    }
    names.addAll(model.otherTextures);
    names.add(ModAssets.findTexture(model.location));
    names.removeIf(name -> name == null || ModTextures.get(name) == ModTextures.MISSING);
    if (names.isEmpty() || names.get(0).equals(textureOf(model, "particle"))) {
      return names.isEmpty() ? null : names.get(0);
    }
    for (ResourceLocation name : names) {
      if (ModTextures.isOpaque(ModTextures.get(name))) {
        return name;
      }
    }
    return names.get(0);
  }

  private static ResourceLocation textureOf(ModelData model, String variable) {
    String name = model.resolveTexture("#" + variable);
    return name == null || name.isEmpty() ? null : ResourceLocation.parse(name);
  }

  private static void addPlaceholder(Baked baked, ResourceLocation texture) {
    baked.approximated = true;
    baked.placeholder = true;
    baked.placeholderTexture = texture;
    addCube(baked, texture == null ? ModTextures.MISSING : ModTextures.get(texture));
  }

  private static void addCube(Baked baked, Texture texture) {
    for (Quad quad : QuadModel.FULL_BLOCK_QUADS) {
      baked.add(quad, texture, Tint.NONE);
    }
    baked.fullOpaqueCube = ModTextures.isOpaque(texture);
  }

  /**
   * @param around    The model that this one is a part of, if textures that are missing here can be there
   * @param transform Of the model that this one is a part of
   */
  private static void bakeModel(Baked baked, ModelData model, ModelData around, Matrix transform, String tintHint,
      ModBlockStates.ModelRef ref) {
    Matrix place = model.transform == Matrix.IDENTITY ? transform : transform.times(model.transform);
    for (ModelData.Element element : model.elements) {
      bakeElement(baked, model, around, element, place, tintHint, ref);
    }
    if (model.mesh != null) {
      // For these the game has the origin of the transform in the center of the block.
      bakeMesh(baked, model, around, transform.times(model.transform.around(0.5, 0.5, 0.5)), tintHint, ref);
    }
    for (ModelData.Part part : model.children) {
      ModelData child = part.model();
      if (model.unsupportedLoader == null) {
        if (model.isVisible(part.name())) {
          bakeModel(baked, child, null, place, tintHint, ref);
        }
        continue;
      }
      // Some mods draw all models of a file together, others choose one of them (for a table that has a table
      // next to it, for example). So don't draw a model where another one is already.
      Baked quads = new Baked();
      bakeModel(quads, child, model, place, tintHint, ref);
      if (!quads.textures.contains(ModTextures.MISSING) && !isInstead(quads, baked)) {
        baked.addAll(quads);
      }
    }
  }

  private static void bakeMesh(Baked baked, ModelData model, ModelData around, Matrix place, String tintHint,
      ModBlockStates.ModelRef ref) {
    MeshQuads mesh = new MeshQuads();
    Map<ObjModel.Material, Texture> textures = new HashMap<>();
    Map<ObjModel.Material, Tint> tints = new HashMap<>();
    for (ObjModel.Face face : model.mesh.model().faces) {
      if (!model.isVisible(face.group()) || face.object() != null && !model.isVisible(face.group() + "/" + face.object())) {
        continue;
      }
      ObjModel.Material material = face.material();
      Texture texture = textures.computeIfAbsent(material, m -> {
        String name = textureName(model, around, m.texture());
        Texture found = name == null ? ModTextures.MISSING : ModTextures.get(ResourceLocation.parse(name));
        return found == ModTextures.MISSING ? particleTexture(model) : found;
      });
      Tint tint = tints.computeIfAbsent(material,
        m -> tintFor(tintHint, String.valueOf(textureName(model, around, m.texture())), m.tintIndex(), m.color()));
      double[][] corners = new double[face.corners().length][];
      for (int i = 0; i < corners.length; i++) {
        double[] c = face.corners()[i];
        double[] position = place.apply(c[0], c[1], c[2]);
        rotateModel(position, ref.x, ref.y);
        corners[i] = new double[] {position[0], position[1], position[2], c[3], model.mesh.flipped() ? 1 - c[4] : c[4]};
      }
      mesh.add(texture, tint, corners);
    }
    mesh.addTo(baked);
  }

  /** @return The name of the texture, or null if it is a variable that is not known */
  private static String textureName(ModelData model, ModelData around, String reference) {
    String name = model.resolveTexture(reference);
    return name == null && around != null ? around.resolveTexture(reference) : name;
  }

  /** @return True if the parts have solid surfaces at the same places, so the game does not draw both of them */
  private static boolean isInstead(Baked part, Baked other) {
    for (int i = 0; i < part.quads.size(); i++) {
      if (ModTextures.isOpaque(part.textures.get(i))) {
        for (Quad quad : other.quads) {
          if (coincide(part.quads.get(i), quad)) {
            return true;
          }
        }
      }
    }
    return false;
  }

  /** @return The smallest and the largest coordinates of a quad */
  static double[][] bounds(Quad quad) {
    double[] origin = {quad.o.x, quad.o.y, quad.o.z};
    double[] xv = {quad.xv.x, quad.xv.y, quad.xv.z};
    double[] yv = {quad.yv.x, quad.yv.y, quad.yv.z};
    double[][] bounds = new double[2][3];
    for (int axis = 0; axis < 3; axis++) {
      bounds[0][axis] = origin[axis] + Math.min(0, xv[axis]) + Math.min(0, yv[axis]);
      bounds[1][axis] = origin[axis] + Math.max(0, xv[axis]) + Math.max(0, yv[axis]);
    }
    return bounds;
  }

  /** @return True if both quads look in the same direction and the second is in the area of the first */
  private static boolean covers(Quad a, Quad b) {
    if (!coincide(a, b)) {
      return false;
    }
    double[][] boundsA = bounds(a);
    double[][] boundsB = bounds(b);
    for (int axis = 0; axis < 3; axis++) {
      if (boundsB[0][axis] < boundsA[0][axis] - 1e-3 || boundsB[1][axis] > boundsA[1][axis] + 1e-3) {
        return false;
      }
    }
    return true;
  }

  /** @return True if both quads look in the same direction and cover a common area of the same plane */
  private static boolean coincide(Quad a, Quad b) {
    if (a.n.dot(b.n) < 0.999 || Math.abs(a.n.dot(a.o) - a.n.dot(b.o)) > 1e-3) {
      return false;
    }
    double[][] boundsA = bounds(a);
    double[][] boundsB = bounds(b);
    int common = 0;
    for (int axis = 0; axis < 3; axis++) {
      double size = Math.min(boundsA[1][axis], boundsB[1][axis]) - Math.max(boundsA[0][axis], boundsB[0][axis]);
      if (size < -1e-3) {
        return false;
      }
      common += size > 1 / 32.0 ? 1 : 0;
    }
    return common >= 2;
  }

  private static void bakeElement(Baked baked, ModelData model, ModelData around, ModelData.Element element,
      Matrix place, String tintHint, ModBlockStates.ModelRef ref) {
    for (ModelData.Direction direction : ModelData.Direction.values()) {
      ModelData.Face face = element.faces[direction.ordinal()];
      if (face == null) {
        continue;
      }
      String textureName = textureName(model, around, face.texture);
      ModTextures.Connected connected = null;
      Texture texture;
      if (textureName == null || textureName.isEmpty()) {
        ModModels.warnOnce("Model " + model.location + ": unresolved texture " + face.texture);
        texture = ModTextures.MISSING;
      } else {
        ResourceLocation location = ResourceLocation.parse(textureName);
        texture = ModTextures.get(location);
        connected = connectedTexture(model, face, location);
      }
      if (texture == ModTextures.MISSING) {
        // Mods can make textures while the game runs, there is no file for those.
        texture = particleTexture(model);
      }

      Quad quad = bakeFace(element, direction, face.uv, face.rotation, place, ref.x, ref.y, ref.uvlock);
      if (quad == null) {
        continue;
      }
      Tint tint = tintFor(tintHint, textureName, face.tintIndex, face.color);
      if (!MeshQuads.isRectangle(quad)) {
        // The transform made it slanted.
        MeshQuads mesh = new MeshQuads();
        mesh.add(texture, tint, quad);
        mesh.addTo(baked);
        continue;
      }
      if (connected != null && !connected.rule().equals(ConnectionRule.NEVER)) {
        texture = ContextTexture.connected(connected.tiles(), connected.rule(), quad);
      }
      baked.add(shared(quad), texture, tint);
    }
  }

  /** @return The tiles for a face and where it goes on, null if its texture has only one tile */
  private static ModTextures.Connected connectedTexture(ModelData model, ModelData.Face face,
      ResourceLocation texture) {
    ConnectionRule rule = model.connectionRule(face);
    ModTextures.Connected connected = ModTextures.connected(texture);
    if (connected == null || (rule == null && connected.rule() != null)) {
      return connected;
    }
    return new ModTextures.Connected(connected.tiles(), rule != null ? rule : ConnectionRule.SAME_STATE);
  }

  private static Tint tintFor(String tintHint, String textureName, int tintIndex, int color) {
    if ((color & 0xFFFFFF) != 0xFFFFFF) {
      return new Tint(color | 0xFF000000);
    }
    return tintIndex < 0 ? Tint.NONE : TintGuess.of(tintHint, textureName);
  }

  /**
   * Create the quad for one face of an element.
   *
   * @param uv        Texture area (u0, v0, u1, v1) in pixels of a 16x16 texture or null for the default
   * @param rotation  Rotation of the texture on the face in degrees
   * @param place     Moves the model before it is rotated
   * @param xRotation Rotation of the model around the x axis in degrees
   * @param yRotation Rotation of the model around the y axis in degrees
   * @param uvLock    Keep the texture where it is when the model is rotated
   * @return The quad, or null if the face has no area
   */
  static Quad bakeFace(ModelData.Element element, ModelData.Direction direction, double[] uv,
      int rotation, Matrix place, int xRotation, int yRotation, boolean uvLock) {
    double[] from = element.from;
    double[] to = element.to;
    if (uv == null) {
      uv = defaultUv(direction, from, to);
    }

    // Corners in the order top left, bottom left, bottom right, top right as seen from outside.
    double[][] corners = corners(direction, from, to);
    for (int corner = 0; corner < corners.length; corner++) {
      if (element.rotation != null) {
        rotateElement(corners[corner], element.rotation);
      }
      for (int i = 0; i < 3; i++) {
        corners[corner][i] /= 16;
      }
      if (place != Matrix.IDENTITY) {
        corners[corner] = place.apply(corners[corner][0], corners[corner][1], corners[corner][2]);
      }
      rotateModel(corners[corner], xRotation, yRotation);
    }

    // The corners of the texture area in the same order. A rotated texture moves the corners: the
    // corner i of the face gets the corner i + rotation / 90 of the area.
    double[] area = uv;
    int faceTurns = rotation / 90;
    if (uvLock) {
      // The texture stays where it is when the model is rotated. This follows the game's own
      // algorithm (FaceBakery.recomputeUVs), including the details that a pure rotation of the
      // texture would not have, because models of mods are made to look right with that:
      // - two opposite corners of the area are turned about the center of the texture by the angle
      //   that the face turned, and the area is rebuilt from them so that it keeps the direction
      //   (u0 < u1 or u0 > u1, v0 < v1 or v0 > v1) that it had,
      // - the rotation of the face is added to the turn, but with the opposite sign. This happens
      //   even if the model is not rotated, then a face with rotation 90 gets 270.
      int turns = uvLockTurns(direction, xRotation, yRotation);
      double[] first = turnAboutCenter(uv[0], uv[1], turns);
      double[] second = turnAboutCenter(uv[2], uv[3], turns);
      double u0;
      double u1;
      double v0;
      double v1;
      if (Math.signum(uv[2] - uv[0]) == Math.signum(second[0] - first[0])) {
        u0 = first[0];
        u1 = second[0];
      } else {
        u0 = second[0];
        u1 = first[0];
      }
      if (Math.signum(uv[3] - uv[1]) == Math.signum(second[1] - first[1])) {
        v0 = first[1];
        v1 = second[1];
      } else {
        v0 = second[1];
        v1 = first[1];
      }
      area = new double[] {u0, v0, u1, v1};
      faceTurns = -(faceTurns + turns);
    }
    double[][] areaCorners = {{area[0], area[1]}, {area[0], area[3]}, {area[2], area[3]}, {area[2], area[1]}};
    int shift = Math.floorMod(faceTurns, 4);
    double[][] texture = new double[4][];
    for (int corner = 0; corner < 4; corner++) {
      texture[corner] = areaCorners[(corner + shift) % 4].clone();
    }

    // The quad starts at the first corner, its x axis runs along the edge on which only u changes
    // and its y axis along the edge on which only v changes. With an odd number of quarter turns
    // these are the other two edges. (The turns decide this, not the values: a texture area can be
    // flat, mods use that for faces that should show one line of pixels.)
    int xCorner = shift % 2 == 0 ? 3 : 1;
    int yCorner = shift % 2 == 0 ? 1 : 3;

    Vector3 origin = position(corners[0]);
    Vector3 du = new Vector3();
    du.sub(position(corners[xCorner]), origin);
    Vector3 dv = new Vector3();
    dv.sub(position(corners[yCorner]), origin);

    Vector3 normal = new Vector3();
    normal.cross(du, dv);
    if (normal.lengthSquared() < 1e-12) {
      return null;
    }

    // The normal of a quad points the way the face is seen from. Chunky only renders quads from the
    // front, so when the texture is mirrored the quad is built from the other end.
    Vector3 right = new Vector3(corners[3][0] - corners[0][0], corners[3][1] - corners[0][1],
      corners[3][2] - corners[0][2]);
    Vector3 up = new Vector3(corners[0][0] - corners[1][0], corners[0][1] - corners[1][1],
      corners[0][2] - corners[1][2]);
    Vector3 outward = new Vector3();
    outward.cross(right, up);

    double u0 = texture[0][0] / 16;
    double u1 = texture[xCorner][0] / 16;
    double v0 = 1 - texture[0][1] / 16;
    double v1 = 1 - texture[yCorner][1] / 16;

    Vector3 v0Position = new Vector3(origin);
    Vector3 xEnd = new Vector3(origin);
    xEnd.add(du);
    Vector3 yEnd = new Vector3(origin);
    yEnd.add(dv);
    Vector4 textureArea = new Vector4(u0, u1, v0, v1);
    if (normal.dot(outward) < 0) {
      // Start at the other end of the u axis and walk back.
      Vector3 newY = new Vector3(yEnd);
      newY.add(du);
      v0Position = xEnd;
      xEnd = new Vector3(origin);
      yEnd = newY;
      textureArea = new Vector4(u1, u0, v0, v1);
    }
    return new Quad(v0Position, xEnd, yEnd, textureArea);
  }

  private static Vector3 position(double[] corner) {
    return new Vector3(corner[0], corner[1], corner[2]);
  }

  /** Turn a point of a 16x16 texture by quarter turns about the center of the texture. */
  private static double[] turnAboutCenter(double u, double v, int turns) {
    double a = u - 8;
    double b = v - 8;
    for (int turn = 0; turn < turns; turn++) {
      double next = -b;
      b = a;
      a = next;
    }
    return new double[] {8 + a, 8 + b};
  }

  /**
   * How many quarter turns the texture area of a face has to be turned for uvlock: the angle between
   * the texture layout of the face and the layout of the side it faces after the model is rotated.
   * The layout of a side is the one that is used if no texture area is given.
   */
  static int uvLockTurns(ModelData.Direction direction, int xRotation, int yRotation) {
    double[] u = textureAxisU(direction);
    double[] normal = normal(direction);
    rotateVector(u, xRotation, yRotation);
    rotateVector(normal, xRotation, yRotation);
    ModelData.Direction facing = nearest(normal);
    double cos = dot(u, textureAxisU(facing));
    double sin = dot(u, textureAxisV(facing));
    return Math.floorMod((int) Math.round(Math.atan2(sin, cos) / (Math.PI / 2)), 4);
  }

  private static void rotateVector(double[] vector, int xRotation, int yRotation) {
    if (xRotation != 0) {
      rotateAxis(vector, 'x', Math.toRadians(-xRotation));
    }
    if (yRotation != 0) {
      rotateAxis(vector, 'y', Math.toRadians(-yRotation));
    }
  }

  private static double dot(double[] a, double[] b) {
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
  }

  private static ModelData.Direction nearest(double[] vector) {
    double ax = Math.abs(vector[0]);
    double ay = Math.abs(vector[1]);
    double az = Math.abs(vector[2]);
    if (ax >= ay && ax >= az) {
      return vector[0] > 0 ? ModelData.Direction.EAST : ModelData.Direction.WEST;
    }
    if (ay >= az) {
      return vector[1] > 0 ? ModelData.Direction.UP : ModelData.Direction.DOWN;
    }
    return vector[2] > 0 ? ModelData.Direction.SOUTH : ModelData.Direction.NORTH;
  }

  private static double[] normal(ModelData.Direction direction) {
    switch (direction) {
      case DOWN:
        return new double[] {0, -1, 0};
      case UP:
        return new double[] {0, 1, 0};
      case NORTH:
        return new double[] {0, 0, -1};
      case SOUTH:
        return new double[] {0, 0, 1};
      case WEST:
        return new double[] {-1, 0, 0};
      case EAST:
      default:
        return new double[] {1, 0, 0};
    }
  }

  /** The way u grows on a side, in the world, if no texture area is given. */
  private static double[] textureAxisU(ModelData.Direction direction) {
    switch (direction) {
      case DOWN:
      case UP:
      case SOUTH:
        return new double[] {1, 0, 0};
      case NORTH:
        return new double[] {-1, 0, 0};
      case WEST:
        return new double[] {0, 0, 1};
      case EAST:
      default:
        return new double[] {0, 0, -1};
    }
  }

  /** The way v grows on a side, in the world, if no texture area is given. */
  private static double[] textureAxisV(ModelData.Direction direction) {
    switch (direction) {
      case DOWN:
        return new double[] {0, 0, -1};
      case UP:
        return new double[] {0, 0, 1};
      default:
        return new double[] {0, -1, 0};
    }
  }

  private static double[] defaultUv(ModelData.Direction direction, double[] from, double[] to) {
    double x1 = from[0], y1 = from[1], z1 = from[2];
    double x2 = to[0], y2 = to[1], z2 = to[2];
    switch (direction) {
      case DOWN:
        return new double[] {x1, 16 - z2, x2, 16 - z1};
      case UP:
        return new double[] {x1, z1, x2, z2};
      case NORTH:
        return new double[] {16 - x2, 16 - y2, 16 - x1, 16 - y1};
      case SOUTH:
        return new double[] {x1, 16 - y2, x2, 16 - y1};
      case WEST:
        return new double[] {z1, 16 - y2, z2, 16 - y1};
      case EAST:
      default:
        return new double[] {16 - z2, 16 - y2, 16 - z1, 16 - y1};
    }
  }

  /** The corners of a face, top left first, going down and around, as seen from outside. */
  private static double[][] corners(ModelData.Direction direction, double[] from, double[] to) {
    double x1 = from[0], y1 = from[1], z1 = from[2];
    double x2 = to[0], y2 = to[1], z2 = to[2];
    switch (direction) {
      case DOWN:
        return new double[][] {{x1, y1, z2}, {x1, y1, z1}, {x2, y1, z1}, {x2, y1, z2}};
      case UP:
        return new double[][] {{x1, y2, z1}, {x1, y2, z2}, {x2, y2, z2}, {x2, y2, z1}};
      case NORTH:
        return new double[][] {{x2, y2, z1}, {x2, y1, z1}, {x1, y1, z1}, {x1, y2, z1}};
      case SOUTH:
        return new double[][] {{x1, y2, z2}, {x1, y1, z2}, {x2, y1, z2}, {x2, y2, z2}};
      case WEST:
        return new double[][] {{x1, y2, z1}, {x1, y1, z1}, {x1, y1, z2}, {x1, y2, z2}};
      case EAST:
      default:
        return new double[][] {{x2, y2, z2}, {x2, y1, z2}, {x2, y1, z1}, {x2, y2, z1}};
    }
  }

  /** Rotate a point (in pixels) with the rotation of an element. */
  private static void rotateElement(double[] point, ModelData.Rotation rotation) {
    double[] origin = rotation.origin;
    for (int i = 0; i < 3; i++) {
      point[i] -= origin[i];
    }
    rotateAxis(point, rotation.axis, Math.toRadians(rotation.angle));
    if (rotation.rescale) {
      double scale = 1 / Math.cos(Math.toRadians(rotation.angle));
      switch (rotation.axis) {
        case 'x':
          point[1] *= scale;
          point[2] *= scale;
          break;
        case 'y':
          point[0] *= scale;
          point[2] *= scale;
          break;
        default:
          point[0] *= scale;
          point[1] *= scale;
          break;
      }
    }
    for (int i = 0; i < 3; i++) {
      point[i] += origin[i];
    }
  }

  /** Rotate a point of the block (0 to 1) with the rotation of a block state (clockwise degrees). */
  private static void rotateModel(double[] point, int xRotation, int yRotation) {
    if (xRotation == 0 && yRotation == 0) {
      return;
    }
    for (int i = 0; i < 3; i++) {
      point[i] -= 0.5;
    }
    // The game turns blocks clockwise, which is a negative angle for a right-handed system.
    if (xRotation != 0) {
      rotateAxis(point, 'x', Math.toRadians(-xRotation));
    }
    if (yRotation != 0) {
      rotateAxis(point, 'y', Math.toRadians(-yRotation));
    }
    for (int i = 0; i < 3; i++) {
      point[i] += 0.5;
    }
  }

  private static void rotateAxis(double[] p, char axis, double angle) {
    double cos = Math.cos(angle);
    double sin = Math.sin(angle);
    double x = p[0], y = p[1], z = p[2];
    switch (axis) {
      case 'x':
        p[1] = y * cos - z * sin;
        p[2] = y * sin + z * cos;
        break;
      case 'y':
        p[0] = x * cos + z * sin;
        p[2] = -x * sin + z * cos;
        break;
      default:
        p[0] = x * cos - y * sin;
        p[1] = x * sin + y * cos;
        break;
    }
  }
}
