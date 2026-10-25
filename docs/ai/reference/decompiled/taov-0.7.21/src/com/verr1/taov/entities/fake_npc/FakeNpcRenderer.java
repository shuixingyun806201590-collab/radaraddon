package com.verr1.taov.entities.fake_npc;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class FakeNpcRenderer extends MobRenderer<FakeNpc, VillagerModel<FakeNpc>> {
   private static final ResourceLocation VILLAGER_SKIN = new ResourceLocation("textures/entity/villager/villager.png");

   public FakeNpcRenderer(Context context) {
      super(context, new VillagerModel(context.m_174023_(ModelLayers.f_171210_)), 0.5F);
      this.m_115326_(new CustomHeadLayer(this, context.m_174027_(), context.m_234598_()));
      this.m_115326_(new CrossedArmsItemLayer(this, context.m_234598_()));
   }

   public ResourceLocation getTextureLocation(FakeNpc entity) {
      return VILLAGER_SKIN;
   }

   protected void scale(FakeNpc entity, PoseStack poseStack, float partialTick) {
      poseStack.m_85841_(0.9375F, 0.9375F, 0.9375F);
      this.f_114477_ = 0.5F;
   }
}
