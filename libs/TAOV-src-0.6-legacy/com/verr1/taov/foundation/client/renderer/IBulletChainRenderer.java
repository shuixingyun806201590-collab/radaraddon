package com.verr1.taov.foundation.client.renderer;

import com.jozufozu.flywheel.core.PartialModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.index.TaovPartialModels;
import com.verr1.taov.util.ChainRenderUtil;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovMinecraftUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public interface IBulletChainRenderer {
   default void renderChain(IBulletChainRenderer.CurveData curveData, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      curveData.points().forEach(p -> {
         SuperByteBuffer buffer = curveData.buffer();
         VertexConsumer vc = bufferSource.m_6299_(RenderType.m_110451_());
         p.renderAt(buffer, ms, vc, light);
      });
   }

   public static class CurveData {
      public static final IBulletChainRenderer.CurveData EMPTY = new IBulletChainRenderer.CurveData(TaovPartialModels.RADAR_TOP);
      private final List<IBulletChainRenderer.PositionRotation> points = new ArrayList<>();
      private final PartialModel bulletModel;

      public CurveData(PartialModel bulletModel) {
         this.bulletModel = bulletModel;
      }

      public void setPoints(List<IBulletChainRenderer.PositionRotation> points) {
         this.points.clear();
         this.points.addAll(points);
      }

      public List<IBulletChainRenderer.PositionRotation> points() {
         return Collections.unmodifiableList(this.points);
      }

      public SuperByteBuffer buffer() {
         return CachedBufferer.partial(this.bulletModel, Blocks.f_50016_.m_49966_());
      }

      public static IBulletChainRenderer.CurveData bezier(
         Vector3dc startPos, Vector3dc startDir, Vector3dc control_0, Vector3dc control_1, Vector3dc endPos, Vector3dc endDir, int segments, PartialModel model
      ) {
         IBulletChainRenderer.CurveData data = new IBulletChainRenderer.CurveData(model);
         List<IBulletChainRenderer.PositionRotation> points = ChainRenderUtil.calculateBezierWithRotation(
            startPos, startDir, control_0, control_1, endPos, endDir, segments
         );
         data.setPoints(points);
         return data;
      }

      public static IBulletChainRenderer.CurveData straightLine(Vector3dc start, Vector3dc end, int segments, PartialModel model) {
         IBulletChainRenderer.CurveData data = new IBulletChainRenderer.CurveData(model);
         List<IBulletChainRenderer.PositionRotation> points = new ArrayList<>();
         Vector3dc direction = end.sub(start, new Vector3d()).normalize();
         Vector3dc normal = MathUtils.safeNormalize(new Vector3d(0.0, 1.0, 0.0).cross(direction), new Vector3d(0.0, 0.0, 1.0));

         for (int i = 0; i <= segments; i++) {
            double t = (double)i / (double)segments;
            Vector3dc position = new Vector3d(
               start.x() + t * (end.x() - start.x()), start.y() + t * (end.y() - start.y()), start.z() + t * (end.z() - start.z())
            );
            points.add(new IBulletChainRenderer.PositionRotation(direction, normal, position));
         }

         data.setPoints(points);
         return data;
      }
   }

   public static record PositionRotation(Vector3dc direction, Vector3dc normal, Vector3dc position) {
      public void renderAt(SuperByteBuffer buffer, PoseStack ms, VertexConsumer vc, int light) {
         Vector3dc bh = TaovMinecraftUtils.toJOML(Direction.WEST);
         Vector3dc bl = TaovMinecraftUtils.toJOML(Direction.SOUTH);
         Quaterniondc rot = TaovMathUtils.rotateAlign(bh, bl, this.normal, this.direction);
         buffer.translate(this.position.x(), this.position.y(), this.position.z())
            .rotateCentered(new Quaternionf(rot).conjugate())
            .light(light)
            .renderInto(ms, vc);
      }
   }
}
