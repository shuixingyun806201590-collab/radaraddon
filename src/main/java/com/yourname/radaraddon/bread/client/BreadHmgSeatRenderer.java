package com.yourname.radaraddon.bread.client;

import com.yourname.radaraddon.bread.entity.BreadHmgSeatEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public class BreadHmgSeatRenderer extends EntityRenderer<BreadHmgSeatEntity> {
	public BreadHmgSeatRenderer(EntityRendererProvider.Context ctx) { super(ctx); }
	@Override public ResourceLocation getTextureLocation(BreadHmgSeatEntity entity) { return new ResourceLocation("minecraft", "textures/misc/white.png"); }
}
