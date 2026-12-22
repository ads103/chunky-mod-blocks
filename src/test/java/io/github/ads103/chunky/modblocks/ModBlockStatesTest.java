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

import org.junit.Test;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ModBlockStatesTest {
  private static JsonObject json(String text) {
    try (JsonParser parser = new JsonParser(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)))) {
      return parser.parse().object();
    } catch (IOException | JsonParser.SyntaxError e) {
      throw new AssertionError(e);
    }
  }

  private static Map<String, String> state(String... keyValues) {
    Map<String, String> map = new HashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      map.put(keyValues[i], keyValues[i + 1]);
    }
    return map;
  }

  private static String models(List<ModBlockStates.ModelRef> refs) {
    StringBuilder sb = new StringBuilder();
    for (ModBlockStates.ModelRef ref : refs) {
      sb.append(sb.length() == 0 ? "" : ", ").append(ref);
    }
    return sb.toString();
  }

  @Test
  public void variantsMatchOnTheirProperties() {
    ModBlockStates.Definition d = ModBlockStates.parse(json("{\"variants\":{"
      + "\"facing=north,lit=false\":{\"model\":\"t:off\"},"
      + "\"facing=north,lit=true\":{\"model\":\"t:on\"},"
      + "\"facing=south\":{\"model\":\"t:south\",\"y\":180,\"uvlock\":true}}}"));
    assertEquals("t:on", models(d.select(state("facing", "north", "lit", "true"))));
    assertEquals("t:off", models(d.select(state("lit", "false", "facing", "north"))));
    // properties that the key does not mention do not matter
    assertEquals("t:south y180 uvlock",
      models(d.select(state("facing", "south", "waterlogged", "true", "lit", "true"))));
  }

  @Test
  public void aStateThatNothingMatchesUsesTheFirstVariant() {
    ModBlockStates.Definition d = ModBlockStates.parse(json("{\"variants\":{"
      + "\"a=1\":{\"model\":\"t:first\"},\"a=2\":{\"model\":\"t:second\"}}}"));
    assertEquals("t:first", models(d.select(state("a", "3"))));
    assertEquals("t:first", models(d.select(state())));
  }

  @Test
  public void emptyKeyMatchesEveryState() {
    ModBlockStates.Definition d = ModBlockStates.parse(json("{\"variants\":{\"\":{\"model\":\"t:any\"}}}"));
    assertEquals("t:any", models(d.select(state("x", "y"))));
    d = ModBlockStates.parse(json("{\"variants\":{\"normal\":{\"model\":\"t:normal\"}}}"));
    assertEquals("t:normal", models(d.select(state())));
  }

  @Test
  public void weightedModelsPickTheHeaviestAndTheFirstOfEqualOnes() {
    ModBlockStates.Definition d = ModBlockStates.parse(json("{\"variants\":{\"\":["
      + "{\"model\":\"t:a\",\"weight\":1},{\"model\":\"t:b\",\"weight\":5},{\"model\":\"t:c\",\"weight\":5}]}}"));
    assertEquals("t:b", models(d.select(state())));
    d = ModBlockStates.parse(json("{\"variants\":{\"\":[{\"model\":\"t:a\"},{\"model\":\"t:b\"}]}}"));
    assertEquals("t:a", models(d.select(state())));
  }

  @Test
  public void rotationsAreNormalised() {
    ModBlockStates.Definition d = ModBlockStates.parse(json(
      "{\"variants\":{\"\":{\"model\":\"t:m\",\"x\":-90,\"y\":450}}}"));
    ModBlockStates.ModelRef ref = d.select(state()).get(0);
    assertEquals(270, ref.x);
    assertEquals(90, ref.y);
    assertFalse(ref.uvlock);
  }

  @Test
  public void entriesWithoutModelAreIgnored() {
    ModBlockStates.Definition d = ModBlockStates.parse(json(
      "{\"variants\":{\"a=1\":{\"x\":90},\"a=2\":\"nonsense\",\"a=3\":{\"model\":\"t:ok\"}}}"));
    assertEquals("t:ok", models(d.select(state("a", "3"))));
    assertTrue(ModBlockStates.parse(json("{}")).isEmpty());
  }

  @Test
  public void multipartAddsEveryPartThatMatches() {
    ModBlockStates.Definition d = ModBlockStates.parse(json("{\"multipart\":["
      + "{\"apply\":{\"model\":\"t:post\"}},"
      + "{\"when\":{\"north\":\"true\"},\"apply\":{\"model\":\"t:side\"}},"
      + "{\"when\":{\"east\":\"true\"},\"apply\":{\"model\":\"t:side\",\"y\":90,\"uvlock\":true}},"
      + "{\"when\":{\"up\":true},\"apply\":{\"model\":\"t:up\"}}]}"));
    assertEquals("t:post", models(d.select(state("north", "false", "east", "false", "up", "false"))));
    assertEquals("t:post, t:side, t:side y90 uvlock, t:up",
      models(d.select(state("north", "true", "east", "true", "up", "true"))));
    // a property that is missing from the state never matches
    assertEquals("t:post", models(d.select(state())));
  }

  @Test
  public void whenClausesSupportListsNegationAndOrAnd() {
    assertTrue(ModBlockStates.matches(json("{\"facing\":\"north|east\"}"), state("facing", "east")));
    assertFalse(ModBlockStates.matches(json("{\"facing\":\"north|east\"}"), state("facing", "south")));
    assertTrue(ModBlockStates.matches(json("{\"facing\":\"!north\"}"), state("facing", "south")));
    assertFalse(ModBlockStates.matches(json("{\"facing\":\"!north\"}"), state("facing", "north")));
    assertTrue(ModBlockStates.matches(json("{\"OR\":[{\"a\":\"1\"},{\"b\":\"2\"}]}"), state("a", "0", "b", "2")));
    assertFalse(ModBlockStates.matches(json("{\"OR\":[{\"a\":\"1\"},{\"b\":\"2\"}]}"), state("a", "0", "b", "0")));
    assertTrue(ModBlockStates.matches(json("{\"AND\":[{\"a\":\"1\"},{\"b\":\"2\"}]}"), state("a", "1", "b", "2")));
    assertFalse(ModBlockStates.matches(json("{\"AND\":[{\"a\":\"1\"},{\"b\":\"2\"}]}"), state("a", "1", "b", "3")));
    // several properties in one clause must all match
    assertTrue(ModBlockStates.matches(json("{\"a\":\"1\",\"b\":\"2\"}"), state("a", "1", "b", "2")));
    assertFalse(ModBlockStates.matches(json("{\"a\":\"1\",\"b\":\"2\"}"), state("a", "1", "b", "9")));
    // numbers and booleans in the file
    assertTrue(ModBlockStates.matches(json("{\"age\":3,\"on\":true}"), state("age", "3", "on", "true")));
  }

  @Test
  public void variantKeysAreParsed() {
    assertTrue(ModBlockStates.parseConditions("").isEmpty());
    assertTrue(ModBlockStates.parseConditions("normal").isEmpty());
    Map<String, String> c = ModBlockStates.parseConditions("facing=north, half = top ,x=1");
    assertEquals(3, c.size());
    assertEquals("north", c.get("facing"));
    assertEquals("top", c.get("half"));
    assertEquals("1", c.get("x"));
  }
}
