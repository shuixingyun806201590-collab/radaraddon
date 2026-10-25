package com.verr1.taov.entities.loot_eneity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public class LootEntityRenderer extends EntityRenderer<LootEntity> {
   ResourceLocation beamTex = new ResourceLocation("textures/entity/beacon_beam.png");

   public LootEntityRenderer(Context ctx) {
      super(ctx);
      this.f_114477_ = 0.15F;
   }

   public void render(LootEntity entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
      poseStack.m_85836_();
      poseStack.m_85837_(0.0, -1.0, 0.0);
      float age = (float)entity.f_19797_ + partialTicks;
      poseStack.m_252781_(Axis.f_252436_.m_252977_(age * 0.5F));
      poseStack.m_85841_(12.0F, 12.0F, 12.0F);
      ItemStack stack = entity.getDisplayStack();
      Minecraft.m_91087_()
         .m_91291_()
         .m_269128_(stack, ItemDisplayContext.GROUND, packedLight, OverlayTexture.f_118083_, poseStack, buffer, entity.m_9236_(), entity.m_19879_());
      poseStack.m_85849_();
      poseStack.m_85836_();
      long gameTime = entity.m_9236_().m_46467_();
      int yOffset = 0;
      int height = 24;
      float[] color = new float[]{0.2F, 0.8F, 1.0F};
      float beamRadius = 0.18F;
      float glowRadius = 0.25F;
      BeaconRenderer.m_112184_(poseStack, buffer, this.beamTex, partialTicks, 1.0F, gameTime, yOffset, height, color, beamRadius, glowRadius);
      poseStack.m_85849_();
      super.m_7392_(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
   }

   public ResourceLocation getTextureLocation(LootEntity entity) {
      return InventoryMenu.f_39692_;
   }
}
