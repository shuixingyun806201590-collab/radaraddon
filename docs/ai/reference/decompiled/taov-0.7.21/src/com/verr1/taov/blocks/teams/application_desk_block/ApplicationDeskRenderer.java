package com.verr1.taov.blocks.teams.application_desk_block;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import com.simibubi.create.foundation.item.SmartInventory;
import com.simibubi.create.foundation.utility.AngleHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

public class ApplicationDeskRenderer extends SmartBlockEntityRenderer<ApplicationDeskBlockEntity> {
   public ApplicationDeskRenderer(Context context) {
      super(context);
   }

   protected void renderSafe(ApplicationDeskBlockEntity blockEntity, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
      super.renderSafe(blockEntity, partialTicks, ms, buffer, light, overlay);
      SmartInventory inventory = blockEntity.inventory;
      Direction facing = (Direction)blockEntity.m_58900_().m_61143_(BlockStateProperties.f_61374_);
      float yaw = AngleHelper.horizontalAngle(facing);
      Vec3 position = new Vec3(0.0, -0.4375, 0.0);
      ItemStack stack = inventory.m_8020_(0);
      if (!stack.m_41619_()) {
         ms.m_85836_();
         ms.m_85837_(0.5, 0.5, 0.5);
         ms.m_252781_(Axis.f_252436_.m_252977_(yaw));
         ms.m_85837_(position.f_82479_, position.f_82480_, position.f_82481_);
         ms.m_252781_(Axis.f_252529_.m_252977_(-90.0F));
         ms.m_85841_(0.75F, 0.75F, 0.75F);
         ItemRenderer itemRenderer = Minecraft.m_91087_().m_91291_();
         int packedLight = LevelRenderer.m_109541_(blockEntity.m_58904_(), blockEntity.m_58899_());
         itemRenderer.m_269128_(stack, ItemDisplayContext.FIXED, packedLight, overlay, ms, buffer, blockEntity.m_58904_(), 0);
         ms.m_85849_();
      }
   }
}
