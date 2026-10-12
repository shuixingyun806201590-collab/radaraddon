
package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.bread.client.model.Model战斗机座椅2;

public class Seat2Renderer extends MobRenderer<Seat2Entity, Model战斗机座椅2<Seat2Entity>> {
	public Seat2Renderer(EntityRendererProvider.Context context) {
		super(context, new Model战斗机座椅2<Seat2Entity>(context.bakeLayer(Model战斗机座椅2.LAYER_LOCATION)), 0f);
	}

	@Override
	public ResourceLocation getTextureLocation(Seat2Entity entity) {
		return new ResourceLocation("radaraddon:textures/entities/zhan_dou_ji_zuo_yi_shi_ti_.png");
	}

	@Override
	protected boolean isBodyVisible(Seat2Entity entity) {
		return false;
	}
}
