import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.ShulkerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.blockentity.BedRenderer;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.HangingSignRenderer;
import net.minecraft.client.renderer.blockentity.SignRenderer;
import net.minecraft.core.Direction;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Writes down the shapes that the game's code makes for signs, chests, beds and shulker boxes, for all states of
 * these blocks. The boxes come from the game's classes, and how they are placed in the block is done with the
 * steps of the game's renderers (SignRenderer.translateSign and the render methods), which need a running game.
 *
 * usage: EntityShapes <out.jsonl>
 */
public class EntityShapes {
  /** Collects the corners of the faces. */
  static class Corners implements VertexConsumer {
    final List<double[]> corners = new ArrayList<>();

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
      corners.add(new double[] {x, y, z, 0, 0});
      return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
      double[] corner = corners.get(corners.size() - 1);
      corner[3] = u;
      corner[4] = v;
      return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
      return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
      return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
      return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
      return this;
    }
  }

  static PrintStream out;

  static void write(String shape, String state, PoseStack pose, ModelPart... parts) {
    Corners corners = new Corners();
    for (ModelPart part : parts) {
      part.render(pose, corners, 0, 0);
    }
    StringBuilder line = new StringBuilder("{\"shape\":\"" + shape + "\",\"state\":\"" + state + "\",\"q\":[");
    for (int i = 0; i < corners.corners.size(); i++) {
      double[] c = corners.corners.get(i);
      line.append(i % 4 == 0 ? (i == 0 ? "{\"v\":[" : ",{\"v\":[") : ",");
      line.append(String.format(Locale.ROOT, "[%.5f,%.5f,%.5f,%.5f,%.5f]", c[0], c[1], c[2], c[3], c[4]));
      line.append(i % 4 == 3 ? "]}" : "");
    }
    out.println(line.append("]}"));
  }

  static PoseStack sign(boolean standing, float yRot) {
    PoseStack pose = new PoseStack();
    float scale = 0.6666667f;
    pose.translate(0.5f, 0.75f * scale, 0.5f);
    pose.mulPose(Axis.YP.rotationDegrees(yRot));
    if (!standing) {
      pose.translate(0, -0.3125f, -0.4375f);
    }
    pose.scale(scale, -scale, -scale);
    return pose;
  }

  static PoseStack hangingSign(float yRot) {
    PoseStack pose = new PoseStack();
    pose.translate(0.5, 0.9375, 0.5);
    pose.mulPose(Axis.YP.rotationDegrees(yRot));
    pose.translate(0, -0.3125f, 0);
    pose.scale(1, -1, -1);
    return pose;
  }

  public static void main(String[] args) throws Exception {
    out = new PrintStream(args[0], "UTF-8");
    ModelPart sign = SignRenderer.createSignLayer().bakeRoot();
    ModelPart hanging = HangingSignRenderer.createHangingSignLayer().bakeRoot();
    for (int rotation = 0; rotation < 16; rotation++) {
      sign.getChild("stick").visible = true;
      write("sign", "rotation=" + rotation, sign(true, -rotation * 22.5f), sign);
      for (boolean attached : new boolean[] {false, true}) {
        hanging.getChild("plank").visible = false;
        hanging.getChild("vChains").visible = attached;
        hanging.getChild("normalChains").visible = !attached;
        write("hanging_sign", "attached=" + attached + ",rotation=" + rotation, hangingSign(-rotation * 22.5f), hanging);
      }
    }
    ModelPart[] chests = {ChestRenderer.createSingleBodyLayer().bakeRoot(), ChestRenderer.createDoubleBodyLeftLayer().bakeRoot(),
      ChestRenderer.createDoubleBodyRightLayer().bakeRoot()};
    ModelPart head = BedRenderer.createHeadLayer().bakeRoot();
    ModelPart foot = BedRenderer.createFootLayer().bakeRoot();
    for (Direction facing : new Direction[] {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
      sign.getChild("stick").visible = false;
      write("wall_sign", "facing=" + facing, sign(false, -facing.toYRot()), sign);
      hanging.getChild("plank").visible = true;
      hanging.getChild("vChains").visible = false;
      hanging.getChild("normalChains").visible = true;
      write("wall_hanging_sign", "facing=" + facing, hangingSign(-facing.toYRot()), hanging);
      for (int type = 0; type < 3; type++) {
        PoseStack pose = new PoseStack();
        pose.translate(0.5f, 0.5f, 0.5f);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.translate(-0.5f, -0.5f, -0.5f);
        write("chest", "facing=" + facing + ",type=" + new String[] {"single", "left", "right"}[type], pose, chests[type]);
      }
      for (boolean isHead : new boolean[] {true, false}) {
        PoseStack pose = new PoseStack();
        pose.translate(0, 0.5625f, 0);
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.translate(0.5f, 0.5f, 0.5f);
        pose.mulPose(Axis.ZP.rotationDegrees(180 + facing.toYRot()));
        pose.translate(-0.5f, -0.5f, -0.5f);
        write("bed", "facing=" + facing + ",part=" + (isHead ? "head" : "foot"), pose, isHead ? head : foot);
      }
    }
    ModelPart box = ShulkerModel.createBodyLayer().bakeRoot();
    for (Direction facing : Direction.values()) {
      PoseStack pose = new PoseStack();
      pose.translate(0.5f, 0.5f, 0.5f);
      pose.scale(0.9995f, 0.9995f, 0.9995f);
      pose.mulPose(facing.getRotation());
      pose.scale(1, -1, -1);
      pose.translate(0, -1, 0);
      write("shulker_box", "facing=" + facing, pose, box.getChild("base"), box.getChild("lid"));
    }
    out.close();
  }
}
