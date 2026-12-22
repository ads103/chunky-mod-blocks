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
import static org.junit.Assert.assertTrue;

/**
 * Bakes a small synthetic model pack and compares every quad with what the game's own
 * {@code FaceBakery} made of the same models (NeoForge 21.1.268, see {@code tools/game-oracle}).
 *
 * <p>The pack has 11 models with all 32 combinations of x rotation, y rotation and uvlock each, so
 * this checks where every texture lands on every face: default and explicit uv rectangles, face
 * rotation, element rotation with and without rescale, flat elements, model rotation, uvlock,
 * parents and texture variables.
 */
public class ModBakerGoldenTest {
  private File pack() throws URISyntaxException {
    return new File(getClass().getResource("/golden/pack/assets").toURI()).getParentFile();
  }

  @Before
  public void configure() throws URISyntaxException {
    ModAssets.configure(Collections.singletonList(pack()), Collections.emptyList());
  }

  @After
  public void clean() {
    ModAssets.configure(Collections.emptyList(), Collections.emptyList());
  }

  @Test
  public void quadsAreTheSameAsTheGamesQuads() throws IOException, URISyntaxException {
    File dump = new File(getClass().getResource("/golden/game-quads.jsonl.gz").toURI());
    try (BufferedReader reader = GameGolden.open(dump)) {
      GameGolden.Report report = GameGolden.compare(reader, 0);
      assertEquals(report.toString(), 0, report.problems());
      // make sure the test compared something
      assertEquals(352, report.references);
      assertEquals(352, report.identical);
      assertTrue(report.quads > 3000);
    }
  }
}
