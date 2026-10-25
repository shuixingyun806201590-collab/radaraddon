package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.AllSpecialTextures;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.RenderTypes;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.verr1.controlcraft.content.blocks.jet.JetRudderBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import com.verr1.controlcraft.utils.MathUtils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3dc;

public class JetRudderRenderer extends SafeBlockEntityRenderer<JetRudderBlockEntity> {
   private static final float FLAME_OFFSET = 1.0F;
   private static final float FLAME_SCALE = 1.0F;
   private static final float FLAME_THRUST_XY_BOOST = 0.35F;
   private static final float FLAME_THRUST_Z_BOOST = 1.2F;
   private static final float FLAME_GLOW_SPLIT = 0.08F;

   public JetRudderRenderer(Context context) {
   }

   protected void renderSafe(JetRudderBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      Vector3dc dir = be.getRenderDirection(partialTicks);
      float exhaustX = (float)(-dir.x());
      float exhaustY = (float)(-dir.y());
      float exhaustZ = (float)(-dir.z());
      double horizontal = Math.atan2(dir.y(), dir.z());
      double vertical = Math.atan2(dir.x(), Math.sqrt(dir.y() * dir.y() + dir.z() * dir.z()));
      VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
      VertexConsumer translucent = bufferSource.m_6299_(RenderType.m_110466_());
      SuperByteBuffer rudder = CachedBufferer.partial(ControlCraftPartialModels.RUDDER_PART, be.m_58900_());
      rudder.rotateCentered(Direction.EAST, -((float)horizontal)).rotateCentered(Direction.UP, (float)(vertical + Math.PI)).light(light).renderInto(ms, solid);
      float thrust = (float)MathUtils.clamp((double)be.getAnimatedThrust(partialTicks) * 1.0E-5, 0.0, 1.0);
      if (!(thrust < 0.02F)) {
         float scaleXY = 1.0F * (1.0F + thrust * 0.35F);
         float scaleZ = 1.0F * (0.5F + thrust * 1.2F);
         VertexConsumer glow = bufferSource.m_6299_(RenderTypes.getOutlineTranslucent(AllSpecialTextures.BLANK.getLocation(), false));
         float time = AnimationTickHolder.getRenderTime(be.m_58904_()) + partialTicks;
         float flickerSeed = (float)(be.m_58899_().m_121878_() & 31L);
         float flicker = 0.94F + 0.06F * Mth.m_14031_(time * 0.45F + flickerSeed);
         float coreLength = (1.05F + 1.25F * thrust) * scaleZ * flicker;
         float coreStartRadius = 0.18F * scaleXY;
         float coreEndRadius = 0.012F * scaleXY;
         float outerLength = (1.65F + 2.35F * thrust) * scaleZ * flicker;
         float outerStartRadius = 0.3F * scaleXY;
         float outerEndRadius = 0.038F * scaleXY;
         int outerR = lerpColor(thrust, 255, 48);
         int outerG = lerpColor(thrust, 64, 168);
         int outerB = lerpColor(thrust, 32, 255);
         int innerR = lerpColor(thrust, 255, 255);
         int innerG = lerpColor(thrust, 220, 255);
         int innerB = lerpColor(thrust, 80, 255);
         int outerSideR = scaleColor(outerR, 0.62F);
         int outerSideG = scaleColor(outerG, 0.62F);
         int outerSideB = scaleColor(outerB, 0.62F);
         ms.m_85836_();
         ms.m_252880_(0.5F, 0.5F, 0.5F);
         ms.m_252781_(new Quaternionf().rotationTo(0.0F, 0.0F, 1.0F, exhaustX, exhaustY, exhaustZ));
         ms.m_252880_(0.0F, 0.0F, 1.0F);
         ms.m_252781_(Axis.f_252403_.m_252961_(time * 0.035F));
         drawBeam(ms, glow, outerLength, outerStartRadius, outerEndRadius, outerR, outerG, outerB, 110, 0);
         drawBeam(ms, glow, coreLength, coreStartRadius, coreEndRadius, innerR, innerG, innerB, 190, 12);
         ms.m_85836_();
         ms.m_252880_(0.0F, 0.08F * scaleXY, 0.0F);
         drawBeam(ms, glow, outerLength * 0.92F, outerStartRadius * 0.9F, outerEndRadius, outerSideR, outerSideG, outerSideB, 72, 0);
         ms.m_85849_();
         ms.m_85836_();
         ms.m_252880_(0.0F, -0.08F * scaleXY, 0.0F);
         drawBeam(ms, glow, outerLength * 0.92F, outerStartRadius * 0.9F, outerEndRadius, outerSideR, outerSideG, outerSideB, 72, 0);
         ms.m_85849_();
         ms.m_85849_();
      }
   }

   public int m_142163_() {
      return 1024;
   }

   private static void drawBeam(
      PoseStack ms, VertexConsumer vc, float length, float startRadius, float endRadius, int r, int g, int b, int alphaStart, int alphaEnd
   ) {
      Matrix4f pose = ms.m_85850_().m_252922_();
      Matrix3f normal = ms.m_85850_().m_252943_();
      float sx0 = -startRadius;
      float sy0 = -startRadius;
      float ex0 = -endRadius;
      float ey0 = -endRadius;
      addQuadGradient(vc, pose, normal, sx0, sy0, 0.0F, startRadius, sy0, 0.0F, endRadius, ey0, length, ex0, ey0, length, r, g, b, alphaStart, alphaEnd);
      addQuadGradient(
         vc,
         pose,
         normal,
         startRadius,
         sy0,
         0.0F,
         startRadius,
         startRadius,
         0.0F,
         endRadius,
         endRadius,
         length,
         endRadius,
         ey0,
         length,
         r,
         g,
         b,
         alphaStart,
         alphaEnd
      );
      addQuadGradient(
         vc,
         pose,
         normal,
         startRadius,
         startRadius,
         0.0F,
         sx0,
         startRadius,
         0.0F,
         ex0,
         endRadius,
         length,
         endRadius,
         endRadius,
         length,
         r,
         g,
         b,
         alphaStart,
         alphaEnd
      );
      addQuadGradient(vc, pose, normal, sx0, startRadius, 0.0F, sx0, sy0, 0.0F, ex0, ey0, length, ex0, endRadius, length, r, g, b, alphaStart, alphaEnd);
      addQuadGradient(vc, pose, normal, 0.0F, sy0, 0.0F, 0.0F, startRadius, 0.0F, 0.0F, endRadius, length, 0.0F, ey0, length, r, g, b, alphaStart, alphaEnd);
      addQuadGradient(vc, pose, normal, sx0, 0.0F, 0.0F, startRadius, 0.0F, 0.0F, endRadius, 0.0F, length, ex0, 0.0F, length, r, g, b, alphaStart, alphaEnd);
   }

   private static void addQuadGradient(
      VertexConsumer vc,
      Matrix4f pose,
      Matrix3f normal,
      float x0,
      float y0,
      float z0,
      float x1,
      float y1,
      float z1,
      float x2,
      float y2,
      float z2,
      float x3,
      float y3,
      float z3,
      int r,
      int g,
      int b,
      int alphaNear,
      int alphaFar
   ) {
      float ax = x1 - x0;
      float ay = y1 - y0;
      float az = z1 - z0;
      float bx = x2 - x1;
      float by = y2 - y1;
      float bz = z2 - z1;
      float nx = ay * bz - az * by;
      float ny = az * bx - ax * bz;
      float nz = ax * by - ay * bx;
      float normalLength = Mth.m_14116_(nx * nx + ny * ny + nz * nz);
      if (normalLength > 1.0E-6F) {
         nx /= normalLength;
         ny /= normalLength;
         nz /= normalLength;
      } else {
         nx = 0.0F;
         ny = 1.0F;
         nz = 0.0F;
      }

      putVertex(vc, pose, normal, x0, y0, z0, r, g, b, alphaNear, nx, ny, nz);
      putVertex(vc, pose, normal, x1, y1, z1, r, g, b, alphaNear, nx, ny, nz);
      putVertex(vc, pose, normal, x2, y2, z2, r, g, b, alphaFar, nx, ny, nz);
      putVertex(vc, pose, normal, x3, y3, z3, r, g, b, alphaFar, nx, ny, nz);
   }

   private static void putVertex(
      VertexConsumer vc, Matrix4f pose, Matrix3f normal, float x, float y, float z, int r, int g, int b, int alpha, float nx, float ny, float nz
   ) {
      vc.m_252986_(pose, x, y, z)
         .m_6122_(r, g, b, alpha)
         .m_7421_(0.0F, 0.0F)
         .m_86008_(OverlayTexture.f_118083_)
         .m_85969_(15728880)
         .m_252939_(normal, nx, ny, nz)
         .m_5752_();
   }

   private static int lerpColor(float t, int start, int end) {
      return Mth.m_14045_(Math.round(Mth.m_14179_(t, (float)start, (float)end)), 0, 255);
   }

   private static int scaleColor(int color, float factor) {
      return Mth.m_14045_(Math.round((float)color * factor), 0, 255);
   }
}
