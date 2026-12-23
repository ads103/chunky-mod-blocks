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

import org.junit.rules.TemporaryFolder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

/** A mod for tests with the namespace {@code t}, in a folder. */
class TestPack extends TemporaryFolder {
  static final String CUBE = "\"elements\":[" + box(0, 0, 0, 16, 16, 16, "#all") + "]";

  @Override
  protected void before() throws Throwable {
    super.before();
    ModAssets.configure(Collections.singletonList(getRoot()), Collections.emptyList());
  }

  @Override
  protected void after() {
    ModAssets.configure(Collections.emptyList(), Collections.emptyList());
    super.after();
  }

  /** An element with all six faces, each with the whole texture. */
  static String box(int x0, int y0, int z0, int x1, int y1, int z1, String texture) {
    StringBuilder json = new StringBuilder("{\"from\":[" + x0 + "," + y0 + "," + z0 + "],\"to\":[" + x1 + "," + y1 + ","
      + z1 + "],\"faces\":{");
    String separator = "";
    for (String side : new String[] {"down", "up", "north", "south", "west", "east"}) {
      json.append(separator).append("\"").append(side).append("\":{\"uv\":[0,0,16,16],\"texture\":\"").append(texture).append("\"}");
      separator = ",";
    }
    return json.append("}}").toString();
  }

  void file(String name, String text) throws IOException {
    File file = new File(getRoot(), name);
    file.getParentFile().mkdirs();
    Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
  }

  void model(String name, String json) throws IOException {
    file("assets/t/models/block/" + name + ".json", json);
  }

  /** A block that always has the model with its name. */
  void block(String name, String model) throws IOException {
    model(name, model);
    file("assets/t/blockstates/" + name + ".json", "{\"variants\":{\"\":{\"model\":\"t:block/" + name + "\"}}}");
  }

  /** @param path Path of the texture without extension, for example entity/bed/red */
  void image(String path, int width, int height) throws IOException {
    write(path, new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB));
  }

  private void write(String path, BufferedImage image) throws IOException {
    File file = new File(getRoot(), "assets/t/textures/" + path + ".png");
    file.getParentFile().mkdirs();
    ImageIO.write(image, "png", file);
  }

  /** @param argb The colors of the tiles, row by row. A tile is 2x2 pixels. */
  void texture(String name, int columns, int... argb) throws IOException {
    int rows = argb.length / columns;
    BufferedImage image = new BufferedImage(columns * 2, rows * 2, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        image.setRGB(x, y, argb[y / 2 * columns + x / 2]);
      }
    }
    write("block/" + name, image);
  }
}
