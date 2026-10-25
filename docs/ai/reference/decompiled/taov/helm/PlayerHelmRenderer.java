package com.verr1.taov.blocks.player_helm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.item.SmartInventory;
import com.simibubi.create.foundation.utility.AngleHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

public class PlayerHelmRenderer implements BlockEntityRenderer<PlayerHelmBlockEntity> {
   public PlayerHelmRenderer(BlockEntityRendererProvider.Context context) {
   }

   public void render(PlayerHelmBlockEntity blockEntity, float v, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
      SmartInventory inventory = blockEntity.upgrade;
      Direction facing = (Direction)blockEntity.m_58900_().m_61143_(BlockStateProperties.f_61374_);
      float yaw = AngleHelper.horizontalAngle(facing);
      Vec3 position = new Vec3((double)-0.625F, (double)0.0F, 0.44375);
      ItemStack stack = inventory.m_8020_(0);
      if (!stack.m_41619_()) {
         ms.m_85836_();
         ms.m_85837_((double)0.5F, (double)0.5F, (double)0.5F);
         ms.m_252781_(Axis.f_252436_.m_252977_(yaw));
         ms.m_85837_(position.f_82479_, position.f_82480_, position.f_82481_);
         ItemRenderer itemRenderer = Minecraft.m_91087_().m_91291_();
         int packedLight = LevelRenderer.m_109541_(blockEntity.m_58904_(), blockEntity.m_58899_());
         itemRenderer.m_269128_(stack, ItemDisplayContext.FIXED, packedLight, overlay, ms, buffer, blockEntity.m_58904_(), 0);
         ms.m_85849_();
      }
   }
}
