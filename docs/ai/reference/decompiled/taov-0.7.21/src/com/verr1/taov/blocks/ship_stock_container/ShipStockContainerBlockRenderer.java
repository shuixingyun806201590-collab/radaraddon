package com.verr1.taov.blocks.ship_stock_container;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import com.simibubi.create.foundation.item.SmartInventory;
import com.verr1.taov.TaovMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public class ShipStockContainerBlockRenderer extends SmartBlockEntityRenderer<ShipStockContainerBlockEntity> {
   Logger LOGGER;

   public ShipStockContainerBlockRenderer(Context context) {
      super(context);
      this.LOGGER = TaovMod.LOGGER;
   }

   protected void renderSafe(ShipStockContainerBlockEntity blockEntity, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
      super.renderSafe(blockEntity, partialTicks, ms, buffer, light, overlay);
      SmartInventory inventory = blockEntity.inventory;
      float yaw = 0.0F;
      Vec3 position = new Vec3(0.0, -0.0625, 0.0);
      ItemStack stack = inventory.getStackInSlot(0);
      if (!stack.m_41619_()) {
         ms.m_85836_();
         ms.m_85837_(0.5, 0.5, 0.5);
         ms.m_85837_(position.f_82479_, position.f_82480_, position.f_82481_);
         ms.m_85841_(1.857F, 1.857F, 1.857F);
         ItemRenderer itemRenderer = Minecraft.m_91087_().m_91291_();
         int packedLight = LevelRenderer.m_109541_(blockEntity.m_58904_(), blockEntity.m_58899_());
         itemRenderer.m_269128_(stack, ItemDisplayContext.FIXED, packedLight, overlay, ms, buffer, blockEntity.m_58904_(), 0);
         ms.m_85849_();
      }
   }
}
