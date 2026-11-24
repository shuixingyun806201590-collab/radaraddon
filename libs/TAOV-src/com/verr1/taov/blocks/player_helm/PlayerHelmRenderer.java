package com.verr1.taov.blocks.player_helm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.item.SmartInventory;
import com.simibubi.create.foundation.utility.AngleHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

public class PlayerHelmRenderer implements BlockEntityRenderer<PlayerHelmBlockEntity> {
   private static final Vec3 UPGRADE_POSITION = new Vec3(-0.625, 0.0, 0.44375);

   public PlayerHelmRenderer(Context context) {
   }

   public void render(PlayerHelmBlockEntity blockEntity, float v, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
      SmartInventory inventory = blockEntity.upgrade;
      Direction facing = (Direction)blockEntity.m_58900_().m_61143_(BlockStateProperties.f_61374_);
      float yaw = AngleHelper.horizontalAngle(facing);
      int packedLight = LevelRenderer.m_109541_(blockEntity.m_58904_(), blockEntity.m_58899_());
      this.renderUpgrade(blockEntity, inventory.m_8020_(0), yaw, false, ms, buffer, packedLight, overlay);
      this.renderUpgrade(blockEntity, inventory.m_8020_(1), yaw, true, ms, buffer, packedLight, overlay);
   }

   private void renderUpgrade(
      PlayerHelmBlockEntity blockEntity, ItemStack stack, float yaw, boolean mirrored, PoseStack ms, MultiBufferSource buffer, int packedLight, int overlay
   ) {
      if (!stack.m_41619_()) {
         ms.m_85836_();
         ms.m_85837_(0.5, 0.5, 0.5);
         ms.m_252781_(Axis.f_252436_.m_252977_(yaw));
         ms.m_85837_(mirrored ? -UPGRADE_POSITION.f_82479_ : UPGRADE_POSITION.f_82479_, UPGRADE_POSITION.f_82480_, UPGRADE_POSITION.f_82481_);
         if (mirrored) {
            ms.m_252781_(Axis.f_252436_.m_252977_(180.0F));
         }

         ItemRenderer itemRenderer = Minecraft.m_91087_().m_91291_();
         itemRenderer.m_269128_(stack, ItemDisplayContext.FIXED, packedLight, overlay, ms, buffer, blockEntity.m_58904_(), 0);
         ms.m_85849_();
      }
   }
}
