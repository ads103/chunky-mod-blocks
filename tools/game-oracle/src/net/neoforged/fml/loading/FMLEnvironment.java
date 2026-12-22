package net.neoforged.fml.loading;

import net.neoforged.api.distmarker.Dist;

/** Stand-in for the loader's class, which can not start outside of the game launcher. */
public class FMLEnvironment {
  public static final Dist dist = Dist.CLIENT;
  public static final boolean production = true;
}
