package com.verr1.taov.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.controlcraft.render.CachedBufferer;
import com.verr1.taov.blocks.gun.single.GunBlockEntity;
import com.verr1.taov.index.TaovPartialModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class GunRenderer extends SafeBlockEntityRenderer<GunBlockEntity> implements IBulletChainRenderer {
   public GunRenderer(Context context) {
   }

   protected void renderSafe(GunBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      IBulletChainRenderer.CurveData data = be.curveData();
      ms.m_85836_();
      this.renderChain(data, partialTicks, ms, bufferSource, light, overlay);
      ms.m_85849_();
      float angle = be.getClientAnimatedAngle().getValue(partialTicks);
      BlockState state = be.m_58900_();
      VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
      SuperByteBuffer buffer = CachedBufferer.partialFacing(TaovPartialModels.GUN_BARREL, state);
      Vector3dc translate = be.frontLocal().mul(1.5, new Vector3d());
      buffer.translate(translate.x(), translate.y(), translate.z())
         .rotateCentered((Direction)state.m_61143_(BlockStateProperties.f_61372_), (float)Math.toRadians((double)angle))
         .light(light)
         .renderInto(ms, solid);
   }
}
