package com.verr1.taov.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.verr1.taov.blocks.rocket_rack.single.RocketRackBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

public class RocketRackRenderer extends SafeBlockEntityRenderer<RocketRackBlockEntity> {
   public RocketRackRenderer(Context context) {
   }

   protected void renderSafe(RocketRackBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      ItemStack stack = be.renderedStack();
      Vec3i dir = be.getDirection().m_122436_();
      Vec3 view = new Vec3((double)dir.m_123341_(), (double)dir.m_123342_(), (double)dir.m_123343_()).m_82490_(-0.5);
      if (!stack.m_41619_() && stack.m_41720_() instanceof BlockItem rocket) {
         ms.m_85836_();
         ms.m_85837_(view.f_82479_, view.f_82480_, view.f_82481_);
         BlockState state = rocket.m_40614_().m_49966_();
         if (state.m_61138_(BlockStateProperties.f_61372_)) {
            state = (BlockState)state.m_61124_(BlockStateProperties.f_61372_, be.getDirection());
         }

         Minecraft.m_91087_().m_91289_().m_110912_(state, ms, bufferSource, light, OverlayTexture.f_118083_);
         ms.m_85849_();
      }
   }
}
