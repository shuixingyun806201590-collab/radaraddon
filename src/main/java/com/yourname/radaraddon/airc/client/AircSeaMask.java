package com.yourname.radaraddon.airc.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.airc.AircTopology;
import com.yourname.radaraddon.airc.AircWaterline;
import com.yourname.radaraddon.airc.game.AircConfig;
import com.yourname.radaraddon.airc.game.AircShipView;
import com.yourname.radaraddon.airc.game.AircWorld;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * AIRC-4a: the sea's surface is not drawn inside dry cabins. The world's water is one sheet at sea level that knows nothing of
 * ships, so it cuts through every hull that lies across the waterline. Before the translucent pass, depth alone is written on
 * the part of that sheet's plane that lies inside dry chambers, a hair's breadth on the camera's side of it: the sheet fails the
 * depth test there. Per frame: one cut of the plane through each box of a dry pool that reaches across it (most boxes do not);
 * nothing is allocated per box. Its own buffer; the colour buffer is not touched. Skipped under a shader pack (its water is not drawn
 * in this pass).
 */
public final class AircSeaMask {
	/** The water's top face stands at 8/9 of its block; the mask lies this far from it, towards the camera. */
	private static final double WATER_TOP = 8.0 / 9.0, OFFSET = 0.004;
	private static final BufferBuilder BUFFER = new BufferBuilder(1 << 14);
	private static final double[] CORNER = new double[24], POLY = new double[18], ANGLE = new double[6], M = new double[12];

	private AircSeaMask() {
	}

	static void render(RenderLevelStageEvent e) {
		if (!AircConfig.enabled() || !AircConfig.mask()) return;
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || ShaderPipelineCompat.packInUse() || ShaderPipelineCompat.shadowPass()) return;
		AircWorld world = AircWorld.peek(level);
		if (world == null) return;
		AircShipView[] views = world.views();
		if (views.length == 0) return;
		Vec3 cam = e.getCamera().getPosition();
		final double surface = level.getSeaLevel() - 1 + WATER_TOP;
		final double plane = cam.y >= surface ? surface + OFFSET : surface - OFFSET;
		Matrix4f pose = e.getPoseStack().last().pose();
		boolean any = false;
		for (AircShipView v : views) {
			if (v.dryPools == 0 || v.minY > surface || v.maxY < surface) continue;
			if (!frameMap(level, v)) continue;
			AircTopology t = v.topology;
			for (int u = 0; u < t.units.length; u++) {
				if (v.flooded[t.unitPool[u]]) continue;
				int n = AircWaterline.cut(M, t.ox, t.oy, t.oz, t.units[u], surface, POLY, CORNER, ANGLE);
				if (n < 3) continue;
				if (!any) {
					BUFFER.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
					any = true;
				}
				// a fan round the first corner
				for (int k = 1; k + 1 < n; k++) {
					vertex(pose, cam, 0, plane);
					vertex(pose, cam, k, plane);
					vertex(pose, cam, k + 1, plane);
				}
			}
		}
		if (!any) return;
		RenderSystem.setShader(GameRenderer::getPositionShader);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		RenderSystem.disableCull();
		RenderSystem.colorMask(false, false, false, false);
		try {
			BufferUploader.drawWithShader(BUFFER.end());
		} finally {
			RenderSystem.colorMask(true, true, true, true);
			RenderSystem.enableCull();
		}
	}

	private static void vertex(Matrix4f pose, Vec3 cam, int k, double plane) {
		BUFFER.vertex(pose, (float) (POLY[3 * k] - cam.x), (float) (plane - cam.y), (float) (POLY[3 * k + 2] - cam.z)).endVertex();
	}

	/** The ship's shipyard-to-world map for this frame (where it is drawn, not where the last tick left it), into M. */
	private static boolean frameMap(ClientLevel level, AircShipView v) {
		Object ship = VsPhysics.loadedShipById(level, v.shipId);
		if (ship == null) {
			System.arraycopy(v.toWorld, 0, M, 0, 12);
			return true;
		}
		AircTopology t = v.topology;
		Vec3 base = new Vec3(t.ox, t.oy, t.oz);
		Vec3 o = VsPhysics.pointToWorld(ship, base, true), px = VsPhysics.pointToWorld(ship, base.add(1, 0, 0), true), py = VsPhysics.pointToWorld(ship, base.add(0, 1, 0), true),
				pz = VsPhysics.pointToWorld(ship, base.add(0, 0, 1), true);
		if (o == null || px == null || py == null || pz == null) return false;
		M[0] = px.x - o.x;
		M[1] = py.x - o.x;
		M[2] = pz.x - o.x;
		M[3] = o.x - (M[0] * base.x + M[1] * base.y + M[2] * base.z);
		M[4] = px.y - o.y;
		M[5] = py.y - o.y;
		M[6] = pz.y - o.y;
		M[7] = o.y - (M[4] * base.x + M[5] * base.y + M[6] * base.z);
		M[8] = px.z - o.z;
		M[9] = py.z - o.z;
		M[10] = pz.z - o.z;
		M[11] = o.z - (M[8] * base.x + M[9] * base.y + M[10] * base.z);
		return true;
	}
}
