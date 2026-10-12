
package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.OcelotModel;

import com.yourname.radaraddon.bread.entity.MortargasammoexplodeentityEntity;

public class MortargasammoexplodeentityRenderer extends MobRenderer<MortargasammoexplodeentityEntity, OcelotModel<MortargasammoexplodeentityEntity>> {
	public MortargasammoexplodeentityRenderer(EntityRendererProvider.Context context) {
		super(context, new OcelotModel<MortargasammoexplodeentityEntity>(context.bakeLayer(ModelLayers.OCELOT)), 0f);
	}

	@Override
	public ResourceLocation getTextureLocation(MortargasammoexplodeentityEntity entity) {
		return new ResourceLocation("radaraddon:textures/entities/zuo_yi_shi_ti_2.png");
	}

	@Override
	protected boolean isBodyVisible(MortargasammoexplodeentityEntity entity) {
		return false;
	}
}
