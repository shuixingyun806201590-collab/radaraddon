package com.yourname.radaraddon.client;

import com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer;
import com.yourname.radaraddon.transition.rail.RailCarriageEntity;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/**
 * CVBG-RAIL-1: Create's contraption renderer for a rail carriage - the orientation comes from the entity's
 * applyLocalTransforms (one quaternion, as CranePartRenderer). Client only; top-level class.
 */
public class RailCarriageRenderer extends ContraptionEntityRenderer<RailCarriageEntity> {

	public RailCarriageRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
	}

	@Override
	public boolean shouldRender(RailCarriageEntity entity, Frustum frustum, double x, double y, double z) {
		if (entity.getContraption() == null) {
			return false;
		}
		// the entity box already holds every orientation (RailCarriageContraption.rotationBounds)
		return frustum.isVisible(entity.getBoundingBox().inflate(1.0)) || super.shouldRender(entity, frustum, x, y, z);
	}
}
