
package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.HumanoidModel;

import com.yourname.radaraddon.bread.entity.SmokelauncherammoentityEntity;

public class SmokelauncherammoentityRenderer extends HumanoidMobRenderer<SmokelauncherammoentityEntity, HumanoidModel<SmokelauncherammoentityEntity>> {
	public SmokelauncherammoentityRenderer(EntityRendererProvider.Context context) {
		super(context, new HumanoidModel<SmokelauncherammoentityEntity>(context.bakeLayer(ModelLayers.PLAYER)), 0f);
		this.addLayer(new HumanoidArmorLayer(this, new HumanoidModel(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)), new HumanoidModel(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
	}

	@Override
	public ResourceLocation getTextureLocation(SmokelauncherammoentityEntity entity) {
		return new ResourceLocation("radaraddon:textures/entities/zuo_yi_shi_ti_2.png");
	}

	@Override
	protected boolean isBodyVisible(SmokelauncherammoentityEntity entity) {
		return false;
	}
}
