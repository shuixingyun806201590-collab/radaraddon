
package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.HumanoidModel;

import com.yourname.radaraddon.bread.entity.Laserpoint3Entity;

public class Laserpoint3Renderer extends HumanoidMobRenderer<Laserpoint3Entity, HumanoidModel<Laserpoint3Entity>> {
	public Laserpoint3Renderer(EntityRendererProvider.Context context) {
		super(context, new HumanoidModel<Laserpoint3Entity>(context.bakeLayer(ModelLayers.PLAYER)), 0f);
		this.addLayer(new HumanoidArmorLayer(this, new HumanoidModel(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)), new HumanoidModel(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
	}

	@Override
	public ResourceLocation getTextureLocation(Laserpoint3Entity entity) {
		return new ResourceLocation("radaraddon:textures/entities/dan_pian_.png");
	}

	@Override
	protected boolean isBodyVisible(Laserpoint3Entity entity) {
		return false;
	}
}
