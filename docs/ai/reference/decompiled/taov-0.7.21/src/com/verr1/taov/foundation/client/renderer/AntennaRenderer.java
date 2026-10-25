package com.verr1.taov.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.controlcraft.render.CachedBufferer;
import com.verr1.taov.blocks.radar_antenna.AntennaBlockEntity;
import com.verr1.taov.index.TaovPartialModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public class AntennaRenderer extends SafeBlockEntityRenderer<AntennaBlockEntity> {
   public AntennaRenderer(Context context) {
   }

   protected void renderSafe(AntennaBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      float angle = be.getClientAnimatedAngle().getValue();
      BlockState state = be.m_58900_();
      VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
      SuperByteBuffer buffer = CachedBufferer.partialFacing(TaovPartialModels.RADAR_TOP, state);
      buffer.rotateCentered((Direction)state.m_61143_(BlockStateProperties.f_61372_), (float)Math.toRadians((double)angle)).light(light).renderInto(ms, solid);
   }

   public int m_142163_() {
      return 1024;
   }
}
