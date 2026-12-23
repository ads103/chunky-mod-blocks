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

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.util.Collections;

import static org.junit.Assert.assertEquals;

/**
 * Bakes the models in {@code golden/mesh} and looks at them from many directions. That has to be the same as with the
 * quads that NeoForge's own model loaders made of them (NeoForge 21.1.268, see {@code tools/game-oracle}).
 *
 * <p>The models have shapes from OBJ files, transforms of all kinds, several parts, and parts that are hidden.
 */
public class MeshGoldenTest {
  @Before
  public void configure() throws URISyntaxException {
    File pack = new File(getClass().getResource("/golden/mesh/assets").toURI()).getParentFile();
    ModAssets.configure(Collections.singletonList(pack), Collections.emptyList());
  }

  @After
  public void clean() {
    ModAssets.configure(Collections.emptyList(), Collections.emptyList());
  }

  @Test
  public void modelsLookLikeInTheGame() throws IOException, URISyntaxException {
    int models = 0;
    StringBuilder different = new StringBuilder();
    File dump = new File(getClass().getResource("/golden/mesh-quads.jsonl.gz").toURI());
    try (BufferedReader reader = GameGolden.open(dump)) {
      for (String line = reader.readLine(); line != null; line = reader.readLine()) {
        models++;
        double difference = MeshComparison.difference(line, 200);
        if (difference != 0) {
          different.append(difference).append(' ').append(line, 0, line.indexOf(",\"q\"")).append('\n');
        }
      }
    }
    assertEquals("", different.toString());
    assertEquals(124, models);
  }
}
