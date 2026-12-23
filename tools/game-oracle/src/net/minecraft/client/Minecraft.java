package net.minecraft.client;

import net.minecraft.server.packs.resources.ResourceManager;

/** Stand-in for the class of the running game: the loader for OBJ models only asks it for the files. */
public class Minecraft {
  public static ResourceManager files;
  private static final Minecraft INSTANCE = new Minecraft();

  public static Minecraft getInstance() {
    return INSTANCE;
  }

  public ResourceManager getResourceManager() {
    return files;
  }
}
