package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.utility.AngleHelper;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlock;
import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import com.verr1.controlcraft.utils.MinecraftUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public class CompactFlapRenderer extends SafeBlockEntityRenderer<CompactFlapBlockEntity> {
   private static final float FLAP_MIN_Y = 0.4375F;
   private static final float FLAP_MAX_Y = 0.5625F;
   private static final float FULL_TEXTURE_UNITS = 16.0F;
   private static final float DEFAULT_VISIBLE_DEPTH_UNITS = 14.0F;

   public CompactFlapRenderer(Context context) {
   }

   protected void renderSafe(CompactFlapBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      float angle = be.getClientAnimatedAngle().getValue(partialTicks);
      float tilt = be.getClientAnimatedTilt().getValue(partialTicks);
      Direction facing = be.getDirection();
      boolean invisibleBase = MinecraftUtils.<Boolean>getValueOptional(be.m_58900_(), CompactFlapBlock.INVISIBLE).orElse(false);
      Direction offsetDirection = be.clientRenderVertical();
      double offsetDistance = be.clientRenderOffset();
      Vec3 renderOffset = new Vec3((double)offsetDirection.m_122429_(), (double)offsetDirection.m_122430_(), (double)offsetDirection.m_122431_())
         .m_82490_(offsetDistance);
      BlockState renderMaterial = be.renderMaterial();
      if (!be.hasRenderMaterial()) {
         renderPartialModel(be, ms, bufferSource, light, facing, invisibleBase, renderOffset, angle, tilt);
      } else {
         TextureAtlasSprite sprite = getSprite(renderMaterial, be.hasRenderMaterial());
         int tint = getTint(be, renderMaterial, be.hasRenderMaterial());
         RenderType renderType = be.hasRenderMaterial() ? ItemBlockRenderTypes.m_109282_(renderMaterial) : RenderType.m_110451_();
         VertexConsumer consumer = bufferSource.m_6299_(renderType);
         float widthUnits = (float)(16.0 * be.clientFlapWidth());
         float depthUnits = invisibleBase ? 16.0F : 14.0F;
         float minX = (16.0F - widthUnits) / 2.0F / 16.0F;
         float maxX = (16.0F + widthUnits) / 2.0F / 16.0F;
         float minZ = invisibleBase ? 0.0F : 0.3125F;
         float maxZ = minZ + depthUnits / 16.0F;
         float widthCropMin = (16.0F - widthUnits) / 2.0F / 16.0F;
         float widthCropMax = 1.0F - widthCropMin;
         float depthCropMin = (16.0F - depthUnits) / 2.0F / 16.0F;
         float depthCropMax = 1.0F - depthCropMin;
         ms.m_85836_();
         ms.m_85837_(renderOffset.f_82479_, renderOffset.f_82480_, renderOffset.f_82481_);
         rotateCentered(ms, be.leftDirection(), tilt);
         rotateCentered(ms, facing, angle);
         orientModelToFacing(ms, facing);
         renderBox(ms, consumer, sprite, light, overlay, tint, minX, 0.4375F, minZ, maxX, 0.5625F, maxZ, widthCropMin, widthCropMax, depthCropMin, depthCropMax);
         ms.m_85849_();
      }
   }

   private static void renderPartialModel(
      CompactFlapBlockEntity be,
      PoseStack ms,
      MultiBufferSource bufferSource,
      int light,
      Direction facing,
      boolean invisibleBase,
      Vec3 renderOffset,
      float angle,
      float tilt
   ) {
      BlockState state = be.m_58900_();
      VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
      float widthScale = (float)be.clientFlapWidth();
      SuperByteBuffer flapBuffer = com.simibubi.create.foundation.render.CachedBufferer.partialFacing(
         invisibleBase ? ControlCraftPartialModels.WING_CONTROLLER_TOP_WIDER : ControlCraftPartialModels.WING_CONTROLLER_TOP, state
      );
      float wx = facing.m_122434_() == Axis.X ? 1.0F : widthScale;
      float wz = facing.m_122434_() == Axis.X ? widthScale : 1.0F;
      ((SuperByteBuffer)((SuperByteBuffer)((SuperByteBuffer)flapBuffer.translate(renderOffset))
               .rotateCentered(be.leftDirection(), (float)Math.toRadians((double)tilt))
               .rotateCentered(facing, (float)Math.toRadians((double)angle))
               .centre())
            .scale(wx, 1.0F, wz)
            .unCentre())
         .light(light)
         .renderInto(ms, solid);
   }

   private static void orientModelToFacing(PoseStack ms, Direction facing) {
      float horizontal = AngleHelper.horizontalAngle(facing);
      float vertical = AngleHelper.verticalAngle(facing);
      rotateCentered(ms, Direction.UP, horizontal);
      rotateCentered(ms, Direction.EAST, vertical);
   }

   private static TextureAtlasSprite getSprite(BlockState material, boolean useMaterial) {
      Minecraft minecraft = Minecraft.m_91087_();
      return useMaterial
         ? minecraft.m_91289_().m_110907_().m_110893_(material).m_6160_()
         : (TextureAtlasSprite)minecraft.m_91258_(InventoryMenu.f_39692_).apply(ControlCraft.asResource("block/compact_flap/flap_rotation"));
   }

   private static int getTint(CompactFlapBlockEntity be, BlockState material, boolean useMaterial) {
      if (useMaterial && be.m_58904_() != null) {
         int tint = Minecraft.m_91087_().m_91298_().m_92577_(material, be.m_58904_(), be.m_58899_(), 0);
         return tint == -1 ? 16777215 : tint;
      } else {
         return 16777215;
      }
   }

   private static void rotateCentered(PoseStack ms, Direction axis, float angleDegrees) {
      if (angleDegrees != 0.0F) {
         Quaternionf rotation = new Quaternionf().fromAxisAngleDeg((float)axis.m_122429_(), (float)axis.m_122430_(), (float)axis.m_122431_(), angleDegrees);
         rotateCentered(ms, rotation);
      }
   }

   private static void rotateCentered(PoseStack ms, Quaternionf rotation) {
      ms.m_252880_(0.5F, 0.5F, 0.5F);
      ms.m_252781_(rotation);
      ms.m_252880_(-0.5F, -0.5F, -0.5F);
   }

   private static void renderBox(
      PoseStack ms,
      VertexConsumer consumer,
      TextureAtlasSprite sprite,
      int light,
      int overlay,
      int tint,
      float minX,
      float minY,
      float minZ,
      float maxX,
      float maxY,
      float maxZ,
      float widthCropMin,
      float widthCropMax,
      float depthCropMin,
      float depthCropMax
   ) {
      Matrix4f pose = ms.m_85850_().m_252922_();
      Matrix3f normal = ms.m_85850_().m_252943_();
      float uWidthMin = lerpU(sprite, widthCropMin);
      float uWidthMax = lerpU(sprite, widthCropMax);
      float uDepthMin = lerpU(sprite, depthCropMin);
      float uDepthMax = lerpU(sprite, depthCropMax);
      float vDepthMin = lerpV(sprite, depthCropMin);
      float vDepthMax = lerpV(sprite, depthCropMax);
      float vHeightMin = lerpV(sprite, 0.4375F);
      float vHeightMax = lerpV(sprite, 0.5625F);
      float r = (float)(tint >> 16 & 0xFF) / 255.0F;
      float g = (float)(tint >> 8 & 0xFF) / 255.0F;
      float b = (float)(tint & 0xFF) / 255.0F;
      putFace(
         consumer,
         pose,
         normal,
         light,
         overlay,
         r,
         g,
         b,
         0.0F,
         -1.0F,
         0.0F,
         minX,
         minY,
         maxZ,
         uWidthMin,
         vDepthMax,
         maxX,
         minY,
         maxZ,
         uWidthMax,
         vDepthMax,
         maxX,
         minY,
         minZ,
         uWidthMax,
         vDepthMin,
         minX,
         minY,
         minZ,
         uWidthMin,
         vDepthMin
      );
      putFace(
         consumer,
         pose,
         normal,
         light,
         overlay,
         r,
         g,
         b,
         0.0F,
         1.0F,
         0.0F,
         minX,
         maxY,
         minZ,
         uWidthMin,
         vDepthMin,
         maxX,
         maxY,
         minZ,
         uWidthMax,
         vDepthMin,
         maxX,
         maxY,
         maxZ,
         uWidthMax,
         vDepthMax,
         minX,
         maxY,
         maxZ,
         uWidthMin,
         vDepthMax
      );
      putFace(
         consumer,
         pose,
         normal,
         light,
         overlay,
         r,
         g,
         b,
         0.0F,
         0.0F,
         -1.0F,
         maxX,
         maxY,
         minZ,
         uWidthMax,
         vHeightMin,
         minX,
         maxY,
         minZ,
         uWidthMin,
         vHeightMin,
         minX,
         minY,
         minZ,
         uWidthMin,
         vHeightMax,
         maxX,
         minY,
         minZ,
         uWidthMax,
         vHeightMax
      );
      putFace(
         consumer,
         pose,
         normal,
         light,
         overlay,
         r,
         g,
         b,
         0.0F,
         0.0F,
         1.0F,
         minX,
         maxY,
         maxZ,
         uWidthMin,
         vHeightMin,
         maxX,
         maxY,
         maxZ,
         uWidthMax,
         vHeightMin,
         maxX,
         minY,
         maxZ,
         uWidthMax,
         vHeightMax,
         minX,
         minY,
         maxZ,
         uWidthMin,
         vHeightMax
      );
      putFace(
         consumer,
         pose,
         normal,
         light,
         overlay,
         r,
         g,
         b,
         -1.0F,
         0.0F,
         0.0F,
         minX,
         maxY,
         minZ,
         uDepthMin,
         vHeightMin,
         minX,
         maxY,
         maxZ,
         uDepthMax,
         vHeightMin,
         minX,
         minY,
         maxZ,
         uDepthMax,
         vHeightMax,
         minX,
         minY,
         minZ,
         uDepthMin,
         vHeightMax
      );
      putFace(
         consumer,
         pose,
         normal,
         light,
         overlay,
         r,
         g,
         b,
         1.0F,
         0.0F,
         0.0F,
         maxX,
         maxY,
         maxZ,
         uDepthMax,
         vHeightMin,
         maxX,
         maxY,
         minZ,
         uDepthMin,
         vHeightMin,
         maxX,
         minY,
         minZ,
         uDepthMin,
         vHeightMax,
         maxX,
         minY,
         maxZ,
         uDepthMax,
         vHeightMax
      );
   }

   private static void putFace(
      VertexConsumer consumer,
      Matrix4f pose,
      Matrix3f normal,
      int light,
      int overlay,
      float r,
      float g,
      float b,
      float nx,
      float ny,
      float nz,
      float x0,
      float y0,
      float z0,
      float u0,
      float v0,
      float x1,
      float y1,
      float z1,
      float u1,
      float v1,
      float x2,
      float y2,
      float z2,
      float u2,
      float v2,
      float x3,
      float y3,
      float z3,
      float u3,
      float v3
   ) {
      putVertex(consumer, pose, normal, x0, y0, z0, u0, v0, light, overlay, r, g, b, nx, ny, nz);
      putVertex(consumer, pose, normal, x1, y1, z1, u1, v1, light, overlay, r, g, b, nx, ny, nz);
      putVertex(consumer, pose, normal, x2, y2, z2, u2, v2, light, overlay, r, g, b, nx, ny, nz);
      putVertex(consumer, pose, normal, x3, y3, z3, u3, v3, light, overlay, r, g, b, nx, ny, nz);
      putVertex(consumer, pose, normal, x3, y3, z3, u3, v3, light, overlay, r, g, b, -nx, -ny, -nz);
      putVertex(consumer, pose, normal, x2, y2, z2, u2, v2, light, overlay, r, g, b, -nx, -ny, -nz);
      putVertex(consumer, pose, normal, x1, y1, z1, u1, v1, light, overlay, r, g, b, -nx, -ny, -nz);
      putVertex(consumer, pose, normal, x0, y0, z0, u0, v0, light, overlay, r, g, b, -nx, -ny, -nz);
   }

   private static void putVertex(
      VertexConsumer consumer,
      Matrix4f pose,
      Matrix3f normal,
      float x,
      float y,
      float z,
      float u,
      float v,
      int light,
      int overlay,
      float r,
      float g,
      float b,
      float nx,
      float ny,
      float nz
   ) {
      consumer.m_252986_(pose, x, y, z).m_85950_(r, g, b, 1.0F).m_7421_(u, v).m_86008_(overlay).m_85969_(light).m_252939_(normal, nx, ny, nz).m_5752_();
   }

   private static float lerpU(TextureAtlasSprite sprite, float fraction) {
      return sprite.m_118409_() + (sprite.m_118410_() - sprite.m_118409_()) * fraction;
   }

   private static float lerpV(TextureAtlasSprite sprite, float fraction) {
      return sprite.m_118411_() + (sprite.m_118412_() - sprite.m_118411_()) * fraction;
   }

   public int m_142163_() {
      return 1024;
   }
}
