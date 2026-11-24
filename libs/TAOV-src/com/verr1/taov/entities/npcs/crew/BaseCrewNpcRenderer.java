package com.verr1.taov.entities.npcs.crew;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class BaseCrewNpcRenderer extends MobRenderer<BaseCrewNpc, VillagerModel<BaseCrewNpc>> {
   public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("taov_core", "crew_npc"), "main");
   private static final ResourceLocation BASE_SKIN = new ResourceLocation("textures/entity/villager/villager.png");
   private static final Map<CrewProfession, ResourceLocation> PROFESSION_TEXTURES = new EnumMap<>(CrewProfession.class);

   public BaseCrewNpcRenderer(Context ctx) {
      super(ctx, new VillagerModel(ctx.m_174023_(LAYER_LOCATION)), 0.5F);
      this.m_115326_(new CustomHeadLayer(this, ctx.m_174027_(), ctx.m_234598_()));
      this.m_115326_(new CrossedArmsItemLayer(this, ctx.m_234598_()));
   }

   public ResourceLocation getTextureLocation(BaseCrewNpc entity) {
      return PROFESSION_TEXTURES.getOrDefault(entity.getSyncedProfession(), BASE_SKIN);
   }

   protected void scale(BaseCrewNpc entity, PoseStack poseStack, float partialTick) {
      float scale = 0.9375F;
      if (entity.m_6162_()) {
         scale *= 0.5F;
         this.f_114477_ = 0.25F;
      } else {
         this.f_114477_ = 0.5F;
      }

      poseStack.m_85841_(scale, scale, scale);
   }

   static {
      for (CrewProfession profession : CrewProfession.values()) {
         PROFESSION_TEXTURES.put(profession, new ResourceLocation("taov_core", "textures/entity/crew/" + profession.name().toLowerCase() + ".png"));
      }
   }
}
