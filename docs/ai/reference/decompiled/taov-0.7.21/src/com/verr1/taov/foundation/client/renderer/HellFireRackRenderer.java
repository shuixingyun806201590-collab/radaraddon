package com.verr1.taov.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.verr1.taov.blocks.rocket_rack.SingleTossRocketRackBlockEntity;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireMissileBlock;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireMissileBlockItem;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

public class HellFireRackRenderer extends SafeBlockEntityRenderer<SingleTossRocketRackBlockEntity> {
   public HellFireRackRenderer(Context context) {
   }

   protected void renderSafe(SingleTossRocketRackBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      ItemStack stack = be.renderedStack();
      Vec3i dir = be.getDirection().m_122436_();
      Vec3 view = new Vec3((double)dir.m_123341_(), (double)dir.m_123342_(), (double)dir.m_123343_()).m_82490_(-0.5);
      if (!stack.m_41619_() && stack.m_41720_() instanceof HellFireMissileBlockItem rocket) {
         ms.m_85836_();
         ms.m_85837_(view.f_82479_, view.f_82480_, view.f_82481_);
         BlockState var12 = (BlockState)((HellFireMissileBlock)TaovWeaponBlocks.HELL_FIRE_MISSILE.get())
            .m_49966_()
            .m_61124_(BlockStateProperties.f_61372_, be.getDirection());
         Minecraft.m_91087_().m_91289_().m_110912_(var12, ms, bufferSource, light, OverlayTexture.f_118083_);
         ms.m_85849_();
      }
   }
}
