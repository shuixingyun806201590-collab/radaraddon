package com.yourname.radaraddon.bread.client.renderer;

import com.yourname.radaraddon.bread.entity.GunTurrettansheEntity;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/** Vanilla arrow mesh. The original MCreator bullet model is not ported; see the task card. */
public class GunTurrettansheRenderer extends ArrowRenderer<GunTurrettansheEntity> {
	private static final ResourceLocation TEXTURE = new ResourceLocation("minecraft", "textures/entity/projectiles/arrow.png");

	public GunTurrettansheRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public ResourceLocation getTextureLocation(GunTurrettansheEntity entity) {
		return TEXTURE;
	}
}
