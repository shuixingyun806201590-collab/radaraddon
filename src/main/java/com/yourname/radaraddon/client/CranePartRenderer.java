package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.phys.AABB;

/**
 * RIG-0: Create's contraption renderer for crane parts (any orientation comes from applyLocalTransforms); RIG-2: then
 * what moves with the joints (CraneRigRenderer: boom foot, inner sections, hoist rope). Top-level class.
 */
public class CranePartRenderer extends ContraptionEntityRenderer<CranePartEntity> {

    private static final boolean BATCH = !Boolean.getBoolean("radaraddon.disablePartBatch");
    private MultiBufferSource lastSource, forwarding;

    // Create 0.5.1.j calls endBatch() on the entire world buffer between special BEs and
    // actors, even if neither exists. Preserve render-info creation and every vertex, but
    // leave unrelated draws to the regular world flush for these geometry-only parts.
    private MultiBufferSource partSource(CranePartEntity entity, MultiBufferSource source) {
        var c = entity.getContraption();
        if (!BATCH || !(source instanceof MultiBufferSource.BufferSource) || c == null
                || entity.hasCustomName() || c.getSpecialRenderedBEs() == null
                || !c.getSpecialRenderedBEs().isEmpty() || !c.getActors().isEmpty()
                || source != net.minecraft.client.Minecraft.getInstance().renderBuffers().bufferSource()) return source;
        if (lastSource != source) {
            lastSource = source;
            forwarding = source::getBuffer;
        }
        com.yourname.radaraddon.client.perf.FrameCostLog.partBatch();
        return forwarding;
    }

	public CranePartRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
	}

	@Override
	public boolean shouldRender(CranePartEntity entity, Frustum frustum, double x, double y, double z) {
		if (entity.getContraption() == null || !entity.renderablePart()) {
			return false;
		}
		// the entity box already holds every orientation (CranePartContraption.rotationBounds); RIG-2 adds what it draws
		AABB extra = CraneRigRenderer.cullBox(entity);
		if (extra == null) {
			extra = com.yourname.radaraddon.limb.art.LimbHingeRender.cullBox(entity);   // LIMB-4: a leg's first part draws its hinges
		}
		AABB box = (extra != null ? extra : entity.getBoundingBox()).inflate(1.0);
		return frustum.isVisible(box) || super.shouldRender(entity, frustum, x, y, z);
	}

	@Override
	public void render(CranePartEntity entity, float yaw, float partialTicks, PoseStack ms, MultiBufferSource buffers,
			int overlay) {
		if (!entity.renderablePart()) return;
        super.render(entity, yaw, partialTicks, ms, partSource(entity, buffers), overlay);
		com.yourname.radaraddon.limb.art.LimbPartRender.rendered(entity);   // LIMB-14: parts this renderer never reaches are drawn there
		if (CraneRigRenderer.base(entity)!=null) CraneRigRenderer.render(entity, partialTicks, ms, buffers);
		com.yourname.radaraddon.limb.art.LimbHingeRender.render(entity, partialTicks, ms, buffers, overlay);   // LIMB-4: hinges per joint angle
		com.yourname.radaraddon.limb.art.LimbClawRender.render(entity, partialTicks, ms, buffers, overlay);   // LIMB-10: a tentacle's claw per its opening
	}
}
