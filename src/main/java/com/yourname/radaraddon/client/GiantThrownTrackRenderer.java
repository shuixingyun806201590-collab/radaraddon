package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.vehicle.wheel.GiantGeom;
import com.yourname.radaraddon.vehicle.wheel.GiantThrownTrackEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/**
 * GT-1 R1 甩到地上的巨型履带：每块板用巨型履带板网格（{@link GiantMeshes#PAD}），姿态同车上下段（板外面贴地、销在 {@link GiantThrownTrackEntity}
 * 记的销点、内面往上一个板厚，绕 x 转到下段的走向 {@link TrackLoop#linkAngle}(0, 1)），整条绕 y 转到它的走向；受损的板同车上压暗。顶层类。
 */
public class GiantThrownTrackRenderer extends EntityRenderer<GiantThrownTrackEntity> {
	private static final ResourceLocation TEX = new ResourceLocation("radaraddon", "textures/block/giant_track.png");

	public GiantThrownTrackRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		this.shadowRadius = 0.0f;
	}

	@Override
	public void render(GiantThrownTrackEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
		GiantMesh pad = GiantMeshes.get(GiantMeshes.PAD);
		if (pad == null || e.plates() == 0) return;
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEX));
		float ang = (float) TrackLoop.linkAngle(0.0, 1.0);
		for (int k = 0; k < e.plates(); k++) {
			ps.pushPose();
			ps.translate(e.plateX(k), e.plateY(k), e.plateZ(k));
			ps.mulPose(Axis.YP.rotation(e.yaw()));
			ps.scale(1.0f / 16.0f, 1.0f / 16.0f, 1.0f / 16.0f);
			ps.translate(0.0, GiantGeom.T, 0.0);
			ps.mulPose(Axis.XP.rotation(ang));
			pad.draw(ps.last(), vc, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, GiantTrackRenderer.shade(e.plateHp(k)));
			ps.popPose();
		}
		super.render(e, yaw, partial, ps, buffers, light);
	}

	@Override
	public ResourceLocation getTextureLocation(GiantThrownTrackEntity e) {
		return TEX;
	}
}
