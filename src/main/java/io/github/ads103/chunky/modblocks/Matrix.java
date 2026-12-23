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

import se.llbit.json.JsonArray;
import se.llbit.json.JsonMember;
import se.llbit.json.JsonObject;
import se.llbit.json.JsonValue;

/** Moves, turns and scales points: three rows with four numbers. */
final class Matrix {
  static final Matrix IDENTITY = new Matrix(new double[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0});

  private final double[] m;

  private Matrix(double[] m) {
    this.m = m;
  }

  static Matrix translation(double x, double y, double z) {
    return new Matrix(new double[] {1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z});
  }

  static Matrix scale(double x, double y, double z) {
    return new Matrix(new double[] {x, 0, 0, 0, 0, y, 0, 0, 0, 0, z, 0});
  }

  /** @param axis 0 for x, 1 for y, 2 for z */
  static Matrix rotation(int axis, double degrees) {
    double sin = Math.sin(Math.toRadians(degrees));
    double cos = Math.cos(Math.toRadians(degrees));
    int a = (axis + 1) % 3;
    int b = (axis + 2) % 3;
    double[] m = new double[12];
    m[axis * 4 + axis] = 1;
    m[a * 4 + a] = cos;
    m[a * 4 + b] = -sin;
    m[b * 4 + a] = sin;
    m[b * 4 + b] = cos;
    return new Matrix(m);
  }

  private static Matrix quaternion(double x, double y, double z, double w) {
    return new Matrix(new double[] {
      w * w + x * x - y * y - z * z, 2 * (x * y - z * w), 2 * (x * z + y * w), 0,
      2 * (x * y + z * w), w * w - x * x + y * y - z * z, 2 * (y * z - x * w), 0,
      2 * (x * z - y * w), 2 * (y * z + x * w), w * w - x * x - y * y + z * z, 0});
  }

  /** @return What the other one does, followed by what this one does */
  Matrix times(Matrix other) {
    double[] result = new double[12];
    for (int row = 0; row < 3; row++) {
      for (int column = 0; column < 4; column++) {
        double sum = column == 3 ? m[row * 4 + 3] : 0;
        for (int i = 0; i < 3; i++) {
          sum += m[row * 4 + i] * other.m[i * 4 + column];
        }
        result[row * 4 + column] = sum;
      }
    }
    return new Matrix(result);
  }

  /** @return The same, with this point where the origin was */
  Matrix around(double x, double y, double z) {
    return translation(x, y, z).times(this).times(translation(-x, -y, -z));
  }

  double[] apply(double x, double y, double z) {
    double[] result = new double[3];
    for (int row = 0; row < 3; row++) {
      result[row] = m[row * 4] * x + m[row * 4 + 1] * y + m[row * 4 + 2] * z + m[row * 4 + 3];
    }
    return result;
  }

  /**
   * Read the transform of a model, which NeoForge added to the format.
   *
   * @return For points with coordinates from 0 to 1 in the block
   */
  static Matrix fromJson(JsonValue json) {
    if (json.isArray()) {
      return rows(json.array());
    }
    JsonObject object = json.object();
    if (object.get("matrix").isArray()) {
      return rows(object.get("matrix").array());
    }
    Matrix result = translation(number(object.get("translation"), 0, 0), number(object.get("translation"), 1, 0),
      number(object.get("translation"), 2, 0));
    result = result.times(rotation(object, "rotation", "left_rotation"));
    JsonValue scale = object.get("scale");
    double all = scale.isArray() ? 1 : scale.asDouble(1);
    result = result.times(scale(number(scale, 0, all), number(scale, 1, all), number(scale, 2, all)));
    result = result.times(rotation(object, "right_rotation", "post-rotation"));
    JsonValue origin = object.get("origin");
    double corner = switch (origin.asString("opposing-corner")) {
      case "corner" -> 0;
      case "center" -> 0.5;
      default -> 1;
    };
    return result.around(number(origin, 0, corner), number(origin, 1, corner), number(origin, 2, corner));
  }

  private static Matrix rows(JsonArray rows) {
    double[] m = IDENTITY.m.clone();
    for (int i = 0; i < 12 && rows.size() >= 3; i++) {
      m[i] = number(rows.get(i / 4), i % 4, m[i]);
    }
    return new Matrix(m);
  }

  private static Matrix rotation(JsonObject object, String name, String otherName) {
    JsonValue json = object.get(name).isUnknown() ? object.get(otherName) : object.get(name);
    Matrix result = IDENTITY;
    if (json.isObject()) {
      result = rotation(json.object());
    } else if (json.isArray() && json.array().size() > 0 && json.array().get(0).isObject()) {
      for (JsonValue part : json.array()) {
        result = result.times(rotation(part.object()));
      }
    } else if (json.isArray() && json.array().size() == 3) {
      for (int axis = 0; axis < 3; axis++) {
        result = result.times(rotation(axis, number(json, axis, 0)));
      }
    } else if (json.isArray()) {
      result = quaternion(number(json, 0, 0), number(json, 1, 0), number(json, 2, 0), number(json, 3, 1));
    }
    return result;
  }

  /** @param json For example {"y": 45} */
  private static Matrix rotation(JsonObject json) {
    Matrix result = IDENTITY;
    for (JsonMember member : json) {
      int axis = "xyz".indexOf(member.name);
      if (axis >= 0 && member.name.length() == 1) {
        result = result.times(rotation(axis, member.value.asDouble(0)));
      }
    }
    return result;
  }

  private static double number(JsonValue json, int index, double otherwise) {
    return json.isArray() && json.array().size() > index ? json.array().get(index).asDouble(otherwise) : otherwise;
  }
}
