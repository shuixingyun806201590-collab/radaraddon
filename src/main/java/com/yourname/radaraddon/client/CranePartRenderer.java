package com.yourname.radaraddon.client;

import com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** RIG-0: Create's contraption renderer for crane parts (any orientation comes from applyLocalTransforms). Top-level class. */
public class CranePartRenderer extends ContraptionEntityRenderer<CranePartEntity> {

	public CranePartRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
	}

	@Override
	public boolean shouldRender(CranePartEntity entity, Frustum frustum, double x, double y, double z) {
		if (entity.getContraption() == null) {
			return false;
		}
		// the entity box already holds every orientation (CranePartContraption.rotationBounds)
		return frustum.isVisible(entity.getBoundingBox().inflate(1.0)) || super.shouldRender(entity, frustum, x, y, z);
	}
}
