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

import se.llbit.chunky.entity.SignEntity;
import se.llbit.chunky.model.Tint;
import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.chunky.resources.BitmapImage;
import se.llbit.chunky.resources.SignTexture;
import se.llbit.chunky.resources.Texture;
import se.llbit.json.JsonArray;
import se.llbit.math.Quad;
import se.llbit.math.Vector3;
import se.llbit.math.Vector4;
import se.llbit.nbt.CompoundTag;
import se.llbit.nbt.SpecificTag;
import se.llbit.nbt.Tag;

/**
 * The text on the signs of mods, with the letters that Chunky has for the signs of the game. The game saves the
 * text apart from the block. Here it becomes an entry in the tag of the block, so that it is saved with the scene.
 */
final class SignText {
  /** The kinds of signs. The letters have other sizes on them. */
  enum Kind {
    NORMAL(24, 12, 4, 1, 10), HANGING(14, 10, 4.5, 3, 9);

    private final int width;
    private final int height;
    private final double scale;
    private final int margin;
    private final int lineHeight;

    Kind(int width, int height, double scale, int margin, int lineHeight) {
      this.width = width;
      this.height = height;
      this.scale = scale;
      this.margin = margin;
      this.lineHeight = lineHeight;
    }
  }

  /** The entry in the tag of a block. */
  private static final String TAG = "modBlocksText";
  /** What the game saves about the text, since 1.20 and before. */
  private static final String[] ENTRIES = {"front_text", "back_text", "Text1", "Text2", "Text3", "Text4", "Color", "GlowingText"};
  /** The text is a little in front of the board. */
  private static final double DISTANCE = 0.005;

  private SignText() {
  }

  /** How Chunky reads the text of the signs of the game. */
  private static final class Lines extends SignEntity {
    private Lines() {
      super(null, (CompoundTag) null, 0, null);
    }

    static JsonArray[] read(CompoundTag tag, boolean front) {
      return front ? getFrontTextLines(tag) : getBackTextLines(tag);
    }

    static Color color(CompoundTag tag, boolean front) {
      return front ? getFrontDyeColor(tag) : getBackDyeColor(tag);
    }

    static boolean isGlowing(CompoundTag tag, boolean front) {
      return front ? getFrontGlowing(tag) : getBackGlowing(tag);
    }
  }

  /**
   * @param data What the game saves for the sign
   * @return What is needed for the text, null if there is no text
   */
  static CompoundTag of(CompoundTag data) {
    try {
      if (Lines.read(data, true) == null && Lines.read(data, false) == null) {
        return null;
      }
    } catch (RuntimeException e) {
      return null; // not a sign like those of the game
    }
    CompoundTag text = new CompoundTag();
    for (String entry : ENTRIES) {
      if (data.get(entry) instanceof SpecificTag && !data.get(entry).isError()) {
        text.add(entry, (SpecificTag) data.get(entry));
      }
    }
    return text;
  }

  /** @return The tag of a block with a text */
  static CompoundTag withText(Tag block, CompoundTag text) {
    CompoundTag tag = new CompoundTag();
    Overhang.addEntries(tag, block);
    tag.add(TAG, text);
    return tag;
  }

  /** @return The text of a block, null if it has none */
  static CompoundTag read(Tag tag) {
    Tag text = tag.get(TAG);
    return text.isCompoundTag() ? text.asCompound() : null;
  }

  /** @return The sign with the text on both sides */
  static ModBaker.Baked addTo(ModBaker.Baked sign, CompoundTag text) {
    ModBaker.Baked result = new ModBaker.Baked();
    result.addAll(sign);
    for (boolean front : new boolean[] {true, false}) {
      JsonArray[] lines = Lines.read(text, front);
      if (lines != null) {
        Quad board = sign.quads.get(front ? EntityModels.SIGN_FRONT : EntityModels.SIGN_BACK);
        Vector3 origin = new Vector3(board.o);
        origin.scaleAdd(DISTANCE, board.n);
        Vector3 right = new Vector3(origin);
        right.add(board.xv);
        Vector3 up = new Vector3(origin);
        up.add(board.yv);
        result.add(new Quad(origin, right, up, new Vector4(0, 1, 0, 1)),
          draw(sign.sign, lines, Lines.color(text, front), Lines.isGlowing(text, front)), Tint.NONE);
      }
    }
    return result;
  }

  private static Texture draw(Kind kind, JsonArray[] lines, SignEntity.Color color, boolean glowing) {
    SignTexture text = new SignTexture(lines, color, glowing, ModTextures.NOTHING, kind.width, kind.height, 0, 0, 1, 1, kind.scale,
      kind.margin, kind.lineHeight);
    BitmapImage image = new BitmapImage((int) Math.ceil(kind.width * kind.scale), (int) Math.ceil(kind.height * kind.scale));
    for (int y = 0; y < image.height; y++) {
      for (int x = 0; x < image.width; x++) {
        // Chunky has the text mirrored on the quads of its signs.
        float[] linear = text.getColor(1 - (x + 0.5) / image.width, (y + 0.5) / image.height);
        if (linear[3] > 0) {
          int argb = 0xFF;
          for (int i = 0; i < 3; i++) {
            argb = argb << 8 | (int) Math.round(255 * Math.pow(linear[i], 1 / Scene.DEFAULT_GAMMA));
          }
          image.setPixel(x, y, argb);
        }
      }
    }
    return new Texture(image);
  }
}
