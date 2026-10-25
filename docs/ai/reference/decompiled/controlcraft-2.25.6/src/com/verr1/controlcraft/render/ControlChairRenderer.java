package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.utility.AngleHelper;
import com.verr1.controlcraft.content.blocks.controlchair.ControlChairBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

public class ControlChairRenderer extends SafeBlockEntityRenderer<ControlChairBlockEntity> {
   private static final float HANDLE_FORWARD_OFFSET = 0.5F;
   private static final float HANDLE_DOWN_OFFSET = 0.375F;

   public ControlChairRenderer(Context context) {
   }

   protected void renderSafe(ControlChairBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
      BlockState state = be.m_58900_();
      Direction facing = be.getDirection();
      float yawAngle = be.animatedHandleRoll(partialTicks);
      float pitchAngle = be.animatedHandlePitch(partialTicks);
      VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
      SuperByteBuffer handle = CachedBufferer.partial(ControlCraftPartialModels.CHAIR_HANDLE, state);
      ms.m_85836_();
      ms.m_252880_(0.5F, 0.5F, 0.5F);
      ms.m_252781_(Axis.f_252436_.m_252977_(AngleHelper.horizontalAngle(facing)));
      ms.m_252880_(0.0F, -0.375F, 0.5F);
      ms.m_252781_(Axis.f_252403_.m_252977_(yawAngle));
      ms.m_252781_(Axis.f_252529_.m_252977_(pitchAngle));
      ms.m_252880_(-0.5F, -0.5F, -0.5F);
      handle.light(light).renderInto(ms, solid);
      ms.m_85849_();
   }

   public int m_142163_() {
      return 1024;
   }
}
