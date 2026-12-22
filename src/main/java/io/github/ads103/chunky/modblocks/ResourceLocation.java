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

import java.util.Objects;

/**
 * A namespaced resource name such as {@code ae2:block/controller}. A name without a namespace
 * belongs to the {@code minecraft} namespace, like in the game.
 */
public final class ResourceLocation {
  public static final String DEFAULT_NAMESPACE = "minecraft";

  public final String namespace;
  public final String path;

  public ResourceLocation(String namespace, String path) {
    this.namespace = namespace;
    this.path = path;
  }

  public static ResourceLocation parse(String name) {
    int colon = name.indexOf(':');
    if (colon < 0) {
      return new ResourceLocation(DEFAULT_NAMESPACE, name);
    }
    String namespace = name.substring(0, colon);
    return new ResourceLocation(namespace.isEmpty() ? DEFAULT_NAMESPACE : namespace,
      name.substring(colon + 1));
  }

  /**
   * The path of a resource in a resource pack or mod jar,
   * for example {@code assets/ae2/models/block/foo.json}.
   *
   * @param folder    Folder below the namespace (e.g. {@code models}, {@code textures})
   * @param extension File extension including the dot
   */
  public String assetPath(String folder, String extension) {
    return "assets/" + namespace + "/" + folder + "/" + path + extension;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ResourceLocation)) {
      return false;
    }
    ResourceLocation other = (ResourceLocation) o;
    return namespace.equals(other.namespace) && path.equals(other.path);
  }

  @Override
  public int hashCode() {
    return Objects.hash(namespace, path);
  }

  @Override
  public String toString() {
    return namespace + ":" + path;
  }
}
