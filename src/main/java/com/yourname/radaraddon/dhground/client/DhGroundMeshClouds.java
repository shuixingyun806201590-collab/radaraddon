package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

/**
 * FAR-MESH ⑩ (PL-025 §8, plan agreed with Fable 11-24; meshClouds, off by default): a far cloud layer of our own, a flat ring at
 * the cloud base (meshCloudY) from beyond vanilla's clouds out to the mesh's edge, bent with the made-up planet like the mesh.
 * Its cover a made-up pattern (smooth value noise per pixel, far_cloud.fsh, the ground shadows' own: a shadow under its cloud),
 * drifting; lit by vanilla's cloud colour now, gone into the haze the farther. Drawn after the mesh, tested against its depth (mountains in front), not written. Vanilla's clouds are
 * left as they are (hiding them high up is a later step). Top-level (project rule); render thread.
 */
final class DhGroundMeshClouds {
	private DhGroundMeshClouds() {
	}

	static final int RINGS = 28, AROUND = 72;

	/** `cloudY` the base; `curve` the mesh's FarCurve (1 / 2R scaled); `reach` the mesh's edge; `haze` its colour, `hazeL` its length. */
	static void draw(Matrix4f pose, Matrix4f projection, double camX, double camY, double camZ, double cloudY, double curve, double reach,
		float[] fog, float[] haze, double hazeL, double time, float rain) {
		ShaderInstance sh = DhGroundMeshShader.cloud();
		var level = Minecraft.getInstance().level;
		if (sh == null || level == null) return;
		double inner = Math.max(256, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0), fadeIn = inner * 1.4;
		if (reach <= fadeIn) return;
		double y = cloudY - camY, cloudL = 2 * hazeL;
		// (AIRC 11-25, 0.1.6.9: soft edges, each cloud over its shadow: the cover per pixel in far_cloud.fsh from the ground shadows'
		// own pattern and place (DhGroundMesh.CLOUD_X / Z); lit as vanilla's clouds are now (Level.getCloudColor: dark at night,
		// grey in rain, the sunset's tint as vanilla gives it))
		net.minecraft.world.phys.Vec3 lit = level.getCloudColor(Minecraft.getInstance().getFrameTime());
		sh.safeGetUniform("FarCloud").set(DhGroundMesh.CLOUD_X, DhGroundMesh.CLOUD_Z, 0f, 0f);
		sh.safeGetUniform("CloudLight").set((float) lit.x, (float) lit.y, (float) lit.z);
		sh.safeGetUniform("CloudHaze").set(haze[0], haze[1], haze[2]);
		sh.safeGetUniform("CloudHazeL").set((float) cloudL, 0f);
		sh.safeGetUniform("CloudDebug").set(Boolean.getBoolean("radaraddon.farmesh.cloudDebug") ? 1f : 0f);
		RenderSystem.backupProjectionMatrix();
		RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
		RenderSystem.setShader(() -> sh);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		BufferBuilder bb = Tesselator.getInstance().getBuilder();
		bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		for (int i = 0; i < RINGS; i++) {
			double r0 = ring(i, inner, reach), r1 = ring(i + 1, inner, reach);
			for (int k = 0; k < AROUND; k++) {
				double a0 = 2 * Math.PI * k / AROUND, a1 = 2 * Math.PI * (k + 1) / AROUND;
				vertex(bb, pose, r0, a0, y, curve, inner, fadeIn, reach, rain);
				vertex(bb, pose, r1, a0, y, curve, inner, fadeIn, reach, rain);
				vertex(bb, pose, r1, a1, y, curve, inner, fadeIn, reach, rain);
				vertex(bb, pose, r0, a1, y, curve, inner, fadeIn, reach, rain);
			}
		}
		// (AIRC review 11-25: the vertices camera-relative in world axes (far_cloud.vsh adds FarCloud.xy to Position.xz for the
		// pattern), the view's turn in the model-view matrix, not on the CPU: the pattern then stays on the world as the head turns)
		var mvs = RenderSystem.getModelViewStack();
		mvs.pushPose();
		mvs.mulPoseMatrix(pose);
		RenderSystem.applyModelViewMatrix();
		BufferUploader.drawWithShader(bb.end());
		mvs.popPose();
		RenderSystem.applyModelViewMatrix();
		RenderSystem.depthMask(true);
		RenderSystem.disableBlend();
		RenderSystem.enableCull();
		RenderSystem.restoreProjectionMatrix();
	}

	/** Ring radii, closer together near (geometric from `inner` to `reach`). */
	static double ring(int i, double inner, double reach) {
		return inner * Math.pow(reach / inner, (double) i / RINGS);
	}

	/** Where the curve starts (blocks): DhGroundMesh.curveFrom on composite frames, 0 otherwise (as the mesh's FarCurveFrom). */
	static double curveFrom;

	private static double sink(double r) {
		if (curveFrom <= 0) return r * r;
		double past = Math.max(0, r - curveFrom);
		return past * past;
	}

	private static void vertex(BufferBuilder bb, Matrix4f pose, double r, double a, double y, double curve, double inner, double fadeIn, double reach, float rain) {
		double x = Math.cos(a) * r, z = Math.sin(a) * r;
		// (the ring's fade: in past vanilla's clouds, out before the mesh's edge; a little more cover in rain)
		float alpha = (float) (DhGroundMeshSky.smooth(inner, fadeIn, r) * (1 - DhGroundMeshSky.smooth(0.85 * reach, reach, r)) * Math.min(1, 0.85 + 0.3 * rain));
		// (Position camera-relative: far_cloud.vsh adds FarCloud.xy for the pattern's place)
		bb.vertex((float) x, (float) (y - sink(r) * curve), (float) z).color(1f, 1f, 1f, alpha).endVertex();
	}

	static void release() {
		// (nothing held: the cover is worked out per pixel)
	}
}
