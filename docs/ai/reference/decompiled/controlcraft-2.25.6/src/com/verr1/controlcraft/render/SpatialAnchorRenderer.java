package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public class SpatialAnchorRenderer extends SafeBlockEntityRenderer<SpatialAnchorBlockEntity> {
   public SpatialAnchorRenderer(Context context) {
   }

   protected void renderSafe(SpatialAnchorBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      boolean isRunning = be.isRunning();
      boolean isStatic = be.isStatic();
      BlockState state = be.m_58900_();
      VertexConsumer translucent = bufferSource.m_6299_(RenderType.m_110466_());
      SuperByteBuffer buffer = CachedBufferer.partialFacing(ControlCraftPartialModels.SPATIAL_CORE, state);
      float speed = isStatic ? 10.0F : 120.0F;
      float on = isRunning ? 1.0F : 0.0F;
      float time = AnimationTickHolder.getRenderTime(be.m_58904_());
      float angle = time * speed * on * 3.0F / 10.0F % 360.0F / 180.0F * (float) Math.PI;
      buffer.rotateCentered((Direction)state.m_61143_(BlockStateProperties.f_61372_), angle).light(light).renderInto(ms, translucent);
   }

   public int m_142163_() {
      return 1024;
   }
}
