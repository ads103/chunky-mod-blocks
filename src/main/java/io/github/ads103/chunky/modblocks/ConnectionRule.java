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

import se.llbit.json.JsonMember;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonValue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides if the texture of a face continues into the block next to it. Rules are values, so that
 * textures with equal rules can be shared.
 */
interface ConnectionRule {
  ConnectionRule NEVER = new Constant(false);
  ConnectionRule SAME_BLOCK = new SameBlock();
  ConnectionRule SAME_STATE = new SameState();

  boolean connects(Link link);

  /** A block and a block next to it, in the plane of the face that is looked at. */
  final class Link {
    private static final List<String> DIRECTIONS = Arrays.asList("top", "top_right", "right", "bottom_right",
      "bottom", "bottom_left", "left", "top_left");

    private final Surroundings around;
    private final int x;
    private final int y;
    private final int z;
    private final int[] side;
    private final int direction;
    private final boolean front;

    /**
     * @param x         Where the other block is, relative to the block
     * @param side      Where the face looks
     * @param direction Where the other block is on the face: clockwise from the top of the texture, in
     *                  steps of 45 degrees
     */
    Link(Surroundings around, int x, int y, int z, int[] side, int direction) {
      this(around, x, y, z, side, direction, false);
    }

    private Link(Surroundings around, int x, int y, int z, int[] side, int direction, boolean front) {
      this.around = around;
      this.x = x;
      this.y = y;
      this.z = z;
      this.side = side;
      this.direction = direction;
      this.front = front;
    }

    WorldBlock self() {
      return around.at(0, 0, 0);
    }

    WorldBlock other() {
      WorldBlock other = around.at(x, y, z);
      // A block that is completely enclosed, next to a face that can be seen: a wall or a floor that goes
      // on behind something that stands in front of it. That is most likely the same block.
      return other == WorldBlock.HIDDEN && !front ? self() : other;
    }

    /** @return The same with the block that is in front of the other one */
    Link inFront() {
      return new Link(around, x + side[0], y + side[1], z + side[2], side, direction, true);
    }
  }

  record Constant(boolean value) implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      return value;
    }
  }

  record SameBlock() implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      return !link.self().isAir() && link.self().name().equals(link.other().name());
    }
  }

  record SameState() implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      return !link.self().isAir() && link.self().equals(link.other());
    }
  }

  /** The same kind of glass pane, and it goes on in both directions along the wall. */
  record SamePane() implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      WorldBlock other = link.other();
      boolean alongX = link.side[2] != 0;
      return SAME_BLOCK.connects(link) && "true".equals(other.properties().get(alongX ? "west" : "north"))
        && "true".equals(other.properties().get(alongX ? "east" : "south"));
    }
  }

  /** The block is one of these and its properties have one of these values. */
  record OneOf(Set<String> names, Map<String, Set<String>> properties) implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      WorldBlock other = link.other();
      if (!names.contains(other.isAir() ? WorldBlock.AIR.name() : other.name())) {
        return false;
      }
      for (Map.Entry<String, Set<String>> property : properties.entrySet()) {
        String value = other.properties().get(property.getKey());
        if (value == null || !property.getValue().contains(value)) {
          return false;
        }
      }
      return true;
    }
  }

  /** The rule is true for the block in front of the other block. */
  record InFront(ConnectionRule rule) implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      return rule.connects(link.inFront());
    }
  }

  /** The side of the other block is not covered. */
  record FaceVisible() implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      Link front = link.inFront();
      return !front.around.hides(front.x, front.y, front.z);
    }
  }

  /** @param mask A bit for each direction, in the order that is used by {@link Link} */
  record Directions(int mask) implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      return (mask >> link.direction & 1) != 0;
    }
  }

  record AnyOf(List<ConnectionRule> rules) implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      for (ConnectionRule rule : rules) {
        if (rule.connects(link)) {
          return true;
        }
      }
      return false;
    }
  }

  record AllOf(List<ConnectionRule> rules) implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      for (ConnectionRule rule : rules) {
        if (!rule.connects(link)) {
          return false;
        }
      }
      return true;
    }
  }

  record Not(ConnectionRule rule) implements ConnectionRule {
    @Override
    public boolean connects(Link link) {
      return !rule.connects(link);
    }
  }

  /** Read a rule ("predicate") of the Fusion library. Several in an array mean that one of them is enough. */
  static ConnectionRule fromFusion(JsonValue json) {
    if (json.isArray()) {
      List<ConnectionRule> rules = new ArrayList<>();
      for (JsonValue rule : json.array()) {
        rules.add(fromFusion(rule));
      }
      return anyOf(rules);
    }
    JsonObject object = json.object();
    String type = object.get("type").asString("");
    switch (type.startsWith("fusion:") ? type.substring(7) : type) {
      case "true":
        return new Constant(true);
      case "false":
        return NEVER;
      case "is_same_block":
        return SAME_BLOCK;
      case "is_same_state":
        return SAME_STATE;
      case "is_face_visible":
        return new FaceVisible();
      case "match_block":
      case "match_state":
        return new OneOf(names(object), properties(object.get("properties")));
      case "match_block_in_front":
      case "match_state_in_front":
        return new InFront(new OneOf(names(object), properties(object.get("properties"))));
      case "is_direction":
        int mask = 0;
        for (String direction : strings(object.get("direction"), object.get("directions"))) {
          int index = Link.DIRECTIONS.indexOf(direction.toLowerCase());
          if (index >= 0) {
            mask |= 1 << index;
          }
        }
        return new Directions(mask);
      case "or":
        return fromFusion(object.get("predicates"));
      case "and": {
        List<ConnectionRule> rules = new ArrayList<>();
        for (JsonValue rule : object.get("predicates").array()) {
          rules.add(fromFusion(rule));
        }
        return new AllOf(rules);
      }
      case "not":
        return new Not(fromFusion(object.get("predicate")));
      default:
        ModModels.warnOnce("Unknown rule for connected textures: " + type);
        return NEVER;
    }
  }

  /** Read when a texture goes on from the "extra" entry of the CTM mod. */
  static ConnectionRule fromCtm(JsonObject extra) {
    Set<String> names = new HashSet<>();
    JsonValue connectTo = extra.get("connect_to");
    if (connectTo.isArray()) {
      for (JsonValue block : connectTo.array()) {
        names.addAll(names(block.object()));
      }
    } else if (connectTo.isObject()) {
      names.addAll(names(connectTo.object()));
    }
    ConnectionRule rule = names.isEmpty() ? SAME_STATE : new OneOf(names, new HashMap<>());
    if (extra.get("connect_inside").asBoolean(false)) {
      return rule;
    }
    // In an inner edge the texture ends, unless the mod wants it to go on.
    return new AllOf(Arrays.asList(rule, new Not(new InFront(rule))));
  }

  static ConnectionRule anyOf(List<ConnectionRule> rules) {
    List<ConnectionRule> needed = new ArrayList<>();
    Set<String> names = new HashSet<>();
    for (ConnectionRule rule : rules) {
      if (rule instanceof OneOf && ((OneOf) rule).properties().isEmpty()) {
        // Mods list many single blocks here. One set of names is faster.
        names.addAll(((OneOf) rule).names());
      } else if (rule instanceof AnyOf) {
        needed.addAll(((AnyOf) rule).rules());
      } else if (!rule.equals(NEVER)) {
        needed.add(rule);
      }
    }
    if (!names.isEmpty()) {
      needed.add(new OneOf(names, new HashMap<>()));
    }
    return needed.isEmpty() ? NEVER : needed.size() == 1 ? needed.get(0) : new AnyOf(needed);
  }

  private static Set<String> names(JsonObject object) {
    Set<String> names = new HashSet<>();
    for (String name : strings(object.get("block"), object.get("blocks"))) {
      names.add(name.indexOf(':') < 0 ? ResourceLocation.DEFAULT_NAMESPACE + ":" + name : name);
    }
    return names;
  }

  private static Map<String, Set<String>> properties(JsonValue json) {
    Map<String, Set<String>> properties = new HashMap<>();
    if (json.isObject()) {
      for (JsonMember property : json.object()) {
        properties.put(property.name, new HashSet<>(strings(property.value)));
      }
    }
    return properties;
  }

  /** The strings in values that are a string (or a number or boolean) or an array of those. */
  private static List<String> strings(JsonValue... values) {
    List<String> strings = new ArrayList<>();
    for (JsonValue value : values) {
      if (value.isArray()) {
        for (JsonValue element : value.array()) {
          strings.addAll(strings(element));
        }
      } else if (!value.isUnknown() && !value.isObject()) {
        String string = value.asString("");
        strings.add(string.isEmpty() ? value.toCompactString() : string);
      }
    }
    return strings;
  }
}
