package com.verr1.taov.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.controlcraft.render.CachedBufferer;
import com.verr1.taov.blocks.gun.machine.MachineGunBlockEntity;
import com.verr1.taov.index.TaovPartialModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class MachineGunRenderer extends SafeBlockEntityRenderer<MachineGunBlockEntity> {
   public MachineGunRenderer(Context context) {
   }

   protected void renderSafe(MachineGunBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
      VertexConsumer solid = buffer.m_6299_(RenderType.m_110451_());
      BlockState state = be.m_58900_();

      for (int barrelIndex = 0; barrelIndex < be.parallelCount(); barrelIndex++) {
         SuperByteBuffer partial = CachedBufferer.partialFacing(TaovPartialModels.MACHINE_GUN_BARREL, state);
         Vec3 renderOffset = be.renderOffset(barrelIndex);
         partial.translate(renderOffset.f_82479_, renderOffset.f_82480_, renderOffset.f_82481_).light(light).renderInto(ms, solid);
      }
   }
}
