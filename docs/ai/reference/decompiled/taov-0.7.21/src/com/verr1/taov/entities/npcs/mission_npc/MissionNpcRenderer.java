package com.verr1.taov.entities.npcs.mission_npc;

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
public class MissionNpcRenderer extends MobRenderer<MissionNpc, VillagerModel<MissionNpc>> {
   private static final ResourceLocation VILLAGER_BASE_SKIN = new ResourceLocation("textures/entity/villager/villager.png");

   public MissionNpcRenderer(Context p_174437_) {
      super(p_174437_, new VillagerModel(p_174437_.m_174023_(ModelLayers.f_171210_)), 0.5F);
      this.m_115326_(new CustomHeadLayer(this, p_174437_.m_174027_(), p_174437_.m_234598_()));
      this.m_115326_(new CrossedArmsItemLayer(this, p_174437_.m_234598_()));
   }

   public ResourceLocation getTextureLocation(MissionNpc p_116312_) {
      return VILLAGER_BASE_SKIN;
   }

   protected void scale(MissionNpc p_116314_, PoseStack p_116315_, float p_116316_) {
      float $$3 = 0.9375F;
      if (p_116314_.m_6162_()) {
         $$3 *= 0.5F;
         this.f_114477_ = 0.25F;
      } else {
         this.f_114477_ = 0.5F;
      }

      p_116315_.m_85841_($$3, $$3, $$3);
   }
}
