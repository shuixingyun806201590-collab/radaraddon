package com.verr1.taov.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.taov.blocks.rocket_rack.SingleTossRocketRackBlockEntity;
import com.verr1.taov.blocks.rocket_rack.tau.TauMissileBlockItem;
import com.verr1.taov.index.TaovPartialModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public class TauRackRenderer extends SafeBlockEntityRenderer<SingleTossRocketRackBlockEntity> {
   public TauRackRenderer(Context context) {
   }

   protected void renderSafe(SingleTossRocketRackBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      ItemStack stack = be.renderedStack();
      Vec3i dir = be.getDirection().m_122436_();
      Vec3 view = new Vec3((double)dir.m_123341_(), (double)dir.m_123342_(), (double)dir.m_123343_()).m_82490_(-0.0625);
      if (!stack.m_41619_() && stack.m_41720_() instanceof TauMissileBlockItem rocket) {
         BlockState var15 = be.m_58900_();
         ms.m_85836_();
         ms.m_85837_(view.f_82479_, view.f_82480_, view.f_82481_);
         VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
         SuperByteBuffer buffer = CachedBufferer.partialFacing(TaovPartialModels.TAU, var15);
         Vector3d translate = be.frontLocal().mul(0.0, new Vector3d());
         buffer.translate(translate.x(), translate.y(), translate.z()).light(light).renderInto(ms, solid);
         ms.m_85849_();
      }
   }
}
