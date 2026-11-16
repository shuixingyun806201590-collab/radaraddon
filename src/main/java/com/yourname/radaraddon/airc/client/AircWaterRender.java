package com.yourname.radaraddon.airc.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.airc.AircBox;
import com.yourname.radaraddon.airc.AircHydro;
import com.yourname.radaraddon.airc.AircPose;
import com.yourname.radaraddon.airc.AircTopology;
import com.yourname.radaraddon.airc.AircWaterline;
import com.yourname.radaraddon.airc.game.AircConfig;
import com.yourname.radaraddon.airc.game.AircShipView;
import com.yourname.radaraddon.airc.game.AircWorld;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * AIRC-4: what is seen of the water in ships' chambers.
 *
 * Before the translucent pass: the sea's surface is not drawn inside chambers whose own water stands lower. The world's water
 * is one sheet that knows nothing of ships, so it cuts through every hull that lies across the waterline; depth alone is
 * written on the part of that sheet's plane inside such chambers, a hair's breadth on the camera's side of it, and the sheet
 * fails the depth test there. (Skipped under a shader pack: its water is not drawn in this pass.)
 *
 * After the translucent blocks: each chamber's own water, a level surface cut out of the chamber's boxes at the height that
 * holds its volume as the ship is drawn this frame (so it stays level while the ship rolls, and runs to the low side), tiled
 * with the game's water texture cell by cell of the ship; and the water pouring through openings: the sheet standing in the
 * opening and its fall to the water or the floor below.
 *
 * Its own buffers; nothing is allocated per box in a frame.
 */
public final class AircWaterRender {
	/** The mask lies this far from the sea's surface, towards the camera; chambers whose water is this near it are left alone. */
	private static final double OFFSET = 0.004, LEVEL_WITH_SEA = 0.02;
	private static final ResourceLocation STILL = new ResourceLocation("block/water_still"), FLOWING = new ResourceLocation("block/water_flow");
	private static final BufferBuilder MASK = new BufferBuilder(1 << 14), WATER = new BufferBuilder(1 << 16);
	private static final double[] CORNER = new double[24], POLY = new double[18], ANGLE = new double[6], M = new double[12], SCRATCH = new double[8];
	private static final Long2ObjectOpenHashMap<double[]> GUESS = new Long2ObjectOpenHashMap<>();
	private static final AircLeakShape LEAK = new AircLeakShape();
	private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();
	private static double[] surface = new double[0];
	private static double[] inverse;

	private AircWaterRender() {
	}

	static void forget() {
		GUESS.clear();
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

	/**
	 * The world height of every pool's water surface as the ship is drawn this frame (into `surface`): the level that holds the
	 * pool's volume in the frame's pose, not the last tick's.
	 */
	private static void frameSurface(AircShipView v) {
		AircTopology t = v.topology;
		int pools = t.pools();
		if (surface.length < pools) surface = new double[pools];
		double[] guess = GUESS.get(v.shipId);
		if (guess == null || guess.length != pools) {
			if (GUESS.size() > 256) GUESS.clear();
			guess = new double[pools];
			java.util.Arrays.fill(guess, Double.NaN);
			GUESS.put(v.shipId, guess);
		}
		double height = M[4] * t.ox + M[5] * t.oy + M[6] * t.oz + M[7];
		AircPose pose = null;
		for (int q = 0; q < pools; q++) {
			double s = v.surfaceY[q];
			if (Double.isInfinite(s)) {
				surface[q] = s;
				continue;
			}
			if (pose == null) pose = new AircPose(M[4], M[5], M[6], height);
			double eta = AircHydro.poolLevel(t, q, pose, v.water[q], guess[q], SCRATCH);
			guess[q] = eta;
			surface[q] = eta + height;
		}
	}

	// ---------------------------------------------------------------- the sea's surface, masked

	static void mask(RenderLevelStageEvent e) {
		if (!AircConfig.enabled() || !AircConfig.mask()) return;
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || ShaderPipelineCompat.packInUse() || ShaderPipelineCompat.shadowPass()) return;
		AircWorld world = AircWorld.peek(level);
		if (world == null) return;
		AircShipView[] views = world.views();
		if (views.length == 0) return;
		Vec3 cam = e.getCamera().getPosition();
		Matrix4f pose = e.getPoseStack().last().pose();
		boolean any = false;
		for (AircShipView v : views) {
			double sea = v.seaY;
			if (Double.isNaN(sea) || v.minY > sea || v.maxY < sea) continue;
			if (!frameMap(level, v)) continue;
			frameSurface(v);
			double plane = cam.y >= sea ? sea + OFFSET : sea - OFFSET;
			AircTopology t = v.topology;
			for (int u = 0; u < t.units.length; u++) {
				if (surface[t.unitPool[u]] >= sea - LEVEL_WITH_SEA) continue;
				int n = AircWaterline.cut(M, t.ox, t.oy, t.oz, t.units[u], sea, POLY, CORNER, ANGLE);
				if (n < 3) continue;
				if (!any) {
					MASK.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
					any = true;
				}
				// a fan round the first corner
				for (int k = 1; k + 1 < n; k++) {
					MASK.vertex(pose, (float) (POLY[0] - cam.x), (float) (plane - cam.y), (float) (POLY[2] - cam.z)).endVertex();
					MASK.vertex(pose, (float) (POLY[3 * k] - cam.x), (float) (plane - cam.y), (float) (POLY[3 * k + 2] - cam.z)).endVertex();
					MASK.vertex(pose, (float) (POLY[3 * k + 3] - cam.x), (float) (plane - cam.y), (float) (POLY[3 * k + 5] - cam.z)).endVertex();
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
			BufferUploader.drawWithShader(MASK.end());
		} finally {
			RenderSystem.colorMask(true, true, true, true);
			RenderSystem.enableCull();
		}
	}

	// ---------------------------------------------------------------- the chambers' own water

	static void water(RenderLevelStageEvent e) {
		if (!AircConfig.enabled() || !AircConfig.drawWater()) return;
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || ShaderPipelineCompat.shadowPass()) return;
		AircWorld world = AircWorld.peek(level);
		if (world == null) return;
		AircShipView[] views = world.views();
		if (views.length == 0) return;
		Vec3 cam = e.getCamera().getPosition();
		Matrix4f pose = e.getPoseStack().last().pose();
		TextureAtlasSprite still = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(STILL), flowing = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(FLOWING);
		RenderType type = RenderType.translucent();
		boolean any = false;
		for (AircShipView v : views) {
			AircTopology t = v.topology;
			int[] flowing0 = world.flowPortals(v.shipId);
			boolean wet = flowing0.length > 0;
			for (int q = 0; q < t.pools() && !wet; q++) wet = v.surfaceY[q] != Double.NEGATIVE_INFINITY && v.surfaceY[q] != Double.POSITIVE_INFINITY;
			if (!wet || !frameMap(level, v)) continue;
			inverse = AircWorld.inverse(M);
			if (inverse == null) continue;
			frameSurface(v);
			if (!any) {
				WATER.begin(type.mode(), type.format());
				any = true;
			}
			int tint = BiomeColors.getAverageWaterColor(level, AT.set((int) Math.floor(0.5 * (v.minX + v.maxX)), (int) Math.floor(0.5 * (v.minY + v.maxY)), (int) Math.floor(0.5 * (v.minZ + v.maxZ))));
			surfaces(level, v, t, pose, cam, still, tint);
			if (AircConfig.effects()) falls(level, world, v, t, pose, cam, flowing, tint);
		}
		if (!any) return;
		type.end(WATER, RenderSystem.getVertexSorting());
	}

	/** Each wet pool's surface: its boxes cut at its level, a column of the ship at a time (the texture is laid by the ship's cells). */
	private static void surfaces(ClientLevel level, AircShipView v, AircTopology t, Matrix4f pose, Vec3 cam, TextureAtlasSprite sprite, int tint) {
		// the ship's axis that stands most upright now: the columns run along it
		int up = Math.abs(M[4]) >= Math.abs(M[5]) && Math.abs(M[4]) >= Math.abs(M[6]) ? 0 : Math.abs(M[5]) >= Math.abs(M[6]) ? 1 : 2;
		int ua = up == 0 ? 1 : 0, va = up == 2 ? 1 : 2;
		for (int u = 0; u < t.units.length; u++) {
			int q = t.unitPool[u];
			double y = surface[q];
			if (Double.isInfinite(y)) continue;
			// a pool level with the sea shows the sea's own surface
			if (!Double.isNaN(v.seaY) && Math.abs(y - v.seaY) < LEVEL_WITH_SEA) continue;
			AircBox b = t.units[u];
			if (AircWaterline.cut(M, t.ox, t.oy, t.oz, b, y, POLY, CORNER, ANGLE) < 3) continue;
			int light = light(level, POLY[0], y + 0.05, POLY[2]);
			int a0 = ua == 0 ? b.x0 : ua == 1 ? b.y0 : b.z0, a1 = ua == 0 ? b.x1 : ua == 1 ? b.y1 : b.z1;
			int c0 = va == 0 ? b.x0 : va == 1 ? b.y0 : b.z0, c1 = va == 0 ? b.x1 : va == 1 ? b.y1 : b.z1;
			for (int i = a0; i < a1; i++) for (int j = c0; j < c1; j++) {
				double x0 = t.ox + (up == 0 ? b.x0 : ua == 0 ? i : j), y0 = t.oy + (up == 1 ? b.y0 : ua == 1 ? i : j), z0 = t.oz + (up == 2 ? b.z0 : va == 2 ? j : i);
				double x1 = up == 0 ? t.ox + b.x1 : x0 + 1, y1 = up == 1 ? t.oy + b.y1 : y0 + 1, z1 = up == 2 ? t.oz + b.z1 : z0 + 1;
				int n = AircWaterline.cut(M, x0, y0, z0, x1, y1, z1, y, POLY, CORNER, ANGLE);
				if (n < 3) continue;
				double cu = (ua == 0 ? t.ox : ua == 1 ? t.oy : t.oz) + i, cv = (va == 0 ? t.ox : va == 1 ? t.oy : t.oz) + j;
				for (int k = 1; k + 1 < n; k++) {
					// both faces: the surface is seen from under it too
					top(pose, cam, 0, y, sprite, tint, light, ua, va, cu, cv, 1);
					top(pose, cam, k, y, sprite, tint, light, ua, va, cu, cv, 1);
					top(pose, cam, k + 1, y, sprite, tint, light, ua, va, cu, cv, 1);
					top(pose, cam, k + 1, y, sprite, tint, light, ua, va, cu, cv, 1);
					top(pose, cam, k + 1, y, sprite, tint, light, ua, va, cu, cv, -1);
					top(pose, cam, k + 1, y, sprite, tint, light, ua, va, cu, cv, -1);
					top(pose, cam, k, y, sprite, tint, light, ua, va, cu, cv, -1);
					top(pose, cam, 0, y, sprite, tint, light, ua, va, cu, cv, -1);
				}
			}
		}
	}

	private static void top(Matrix4f pose, Vec3 cam, int k, double y, TextureAtlasSprite sprite, int tint, int light, int ua, int va, double cu, double cv, int normal) {
		double x = POLY[3 * k], z = POLY[3 * k + 2];
		// where the corner lies in its cell of the ship: the texture's place
		double lu = inverse[4 * ua] * x + inverse[4 * ua + 1] * y + inverse[4 * ua + 2] * z + inverse[4 * ua + 3] - cu;
		double lv = inverse[4 * va] * x + inverse[4 * va + 1] * y + inverse[4 * va + 2] * z + inverse[4 * va + 3] - cv;
		lu = lu < 0 ? 0 : lu > 1 ? 1 : lu;
		lv = lv < 0 ? 0 : lv > 1 ? 1 : lv;
		WATER.vertex(pose, (float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z)).color(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255).uv(sprite.getU(lu * 16), sprite.getV(lv * 16)).uv2(light).normal(0, normal, 0)
				.endVertex();
	}

	/** The light where a world point lies in the ship (the ship's own blocks hold it, not the sea round it). */
	private static int light(ClientLevel level, double x, double y, double z) {
		double lx = inverse[0] * x + inverse[1] * y + inverse[2] * z + inverse[3], ly = inverse[4] * x + inverse[5] * y + inverse[6] * z + inverse[7], lz = inverse[8] * x + inverse[9] * y + inverse[10] * z + inverse[11];
		return LevelRenderer.getLightColor(level, AT.set((int) Math.floor(lx), (int) Math.floor(ly), (int) Math.floor(lz)));
	}

	/** The water pouring through openings: the sheet in the opening, and its fall. */
	private static void falls(ClientLevel level, AircWorld world, AircShipView v, AircTopology t, Matrix4f pose, Vec3 cam, TextureAtlasSprite sprite, int tint) {
		int[] portals = world.flowPortals(v.shipId);
		float[] flows = world.flowWater(v.shipId);
		// lighter than the standing water: it is broken and full of air
		int r = Math.min(255, (tint >> 16 & 255) + 60), g = Math.min(255, (tint >> 8 & 255) + 60), b = Math.min(255, (tint & 255) + 40);
		for (int i = 0; i < portals.length && i < flows.length; i++) {
			if (!LEAK.compute(t, portals[i], flows[i], M, surface, v.seaY)) continue;
			int light = LevelRenderer.getLightColor(level, AT.set(LEAK.cellX, LEAK.cellY, LEAK.cellZ));
			double[] w = LEAK.wet;
			int n = LEAK.corners;
			// a little way into the side the water goes to, clear of the wall
			double ox = LEAK.nx * 0.06, oy = LEAK.ny * 0.06, oz = LEAK.nz * 0.06;
			double top = Double.NEGATIVE_INFINITY, low = LEAK.lowY;
			for (int k = 0; k < n; k++) top = Math.max(top, w[3 * k + 1]);
			double span = Math.max(top - low, 1.0e-3);
			if (!LEAK.floor) {
				// the sheet standing in the opening
				for (int k = 1; k + 1 < n; k++) {
					for (int side = 0; side < 2; side++) {
						int a = side == 0 ? k : k + 1, c = side == 0 ? k + 1 : k;
						flow(pose, cam, w[0] + ox, w[1] + oy, w[2] + oz, sprite, r, g, b, light, 0, (top - w[1]) / span);
						flow(pose, cam, w[3 * a] + ox, w[3 * a + 1] + oy, w[3 * a + 2] + oz, sprite, r, g, b, light, a == k ? 0.5 : 1, (top - w[3 * a + 1]) / span);
						flow(pose, cam, w[3 * c] + ox, w[3 * c + 1] + oy, w[3 * c + 2] + oz, sprite, r, g, b, light, c == k ? 0.5 : 1, (top - w[3 * c + 1]) / span);
						flow(pose, cam, w[3 * c] + ox, w[3 * c + 1] + oy, w[3 * c + 2] + oz, sprite, r, g, b, light, c == k ? 0.5 : 1, (top - w[3 * c + 1]) / span);
					}
				}
			}
			if (!(LEAK.landY < low - 0.02)) continue;
			if (LEAK.floor) {
				// a column under the hatch, drawn in towards its middle the less water there is for the hatch's size
				double mx = 0, my = 0, mz = 0, area = 0;
				for (int k = 0; k < n; k++) {
					int j = (k + 1) % n;
					mx += w[3 * k];
					my += w[3 * k + 1];
					mz += w[3 * k + 2];
					area += w[3 * k] * w[3 * j + 2] - w[3 * j] * w[3 * k + 2];
				}
				mx /= n;
				my /= n;
				mz /= n;
				area = Math.abs(area) * 0.5;
				double full = Math.abs(flows[i]) / Math.max(area * 3.0, 1.0e-3), shrink = Math.sqrt(Math.min(Math.max(full, 0.08), 1.0));
				for (int k = 0; k < n; k++) {
					int j = (k + 1) % n;
					curtain(pose, cam, mx + (w[3 * k] - mx) * shrink, my + (w[3 * k + 1] - my) * shrink, mz + (w[3 * k + 2] - mz) * shrink, mx + (w[3 * j] - mx) * shrink, my + (w[3 * j + 1] - my) * shrink,
							mz + (w[3 * j + 2] - mz) * shrink, LEAK.landY, sprite, r, g, b, light);
				}
			} else {
				// from the sheet's lower edge: its two lowest corners
				int first = 0, second = -1;
				for (int k = 1; k < n; k++) if (w[3 * k + 1] < w[3 * first + 1]) first = k;
				for (int k = 0; k < n; k++) if (k != first && (second < 0 || w[3 * k + 1] < w[3 * second + 1])) second = k;
				curtain(pose, cam, w[3 * first] + ox, w[3 * first + 1], w[3 * first + 2] + oz, w[3 * second] + ox, Math.min(w[3 * second + 1], w[3 * first + 1] + 0.25), w[3 * second + 2] + oz, LEAK.landY, sprite, r, g, b, light);
			}
		}
	}

	/** A sheet of falling water from the edge a-b straight down to the height `land`, a metre of texture a time, seen from both sides. */
	private static void curtain(Matrix4f pose, Vec3 cam, double ax, double ay, double az, double bx, double by, double bz, double land, TextureAtlasSprite sprite, int r, int g, int b, int light) {
		double width = Math.sqrt((bx - ax) * (bx - ax) + (bz - az) * (bz - az));
		if (width < 1.0e-3) return;
		int across = Math.max(1, (int) Math.ceil(width - 1.0e-6));
		for (int i = 0; i < across; i++) {
			double f0 = i / (double) across, f1 = (i + 1) / (double) across;
			double x0 = ax + (bx - ax) * f0, z0 = az + (bz - az) * f0, y0 = ay + (by - ay) * f0, x1 = ax + (bx - ax) * f1, z1 = az + (bz - az) * f1, y1 = ay + (by - ay) * f1;
			double u1 = Math.min(1.0, width / across);
			for (double t0 = 0; t0 < 64; t0 += 1) {
				double ya0 = y0 - t0, yb0 = y1 - t0, ya1 = Math.max(ya0 - 1, land), yb1 = Math.max(yb0 - 1, land);
				if (ya0 <= land && yb0 <= land) break;
				ya0 = Math.max(ya0, land);
				yb0 = Math.max(yb0, land);
				double va = ya0 - ya1, vb = yb0 - yb1;
				for (int side = 0; side < 2; side++) {
					if (side == 0) {
						flow(pose, cam, x0, ya0, z0, sprite, r, g, b, light, 0, 0);
						flow(pose, cam, x0, ya1, z0, sprite, r, g, b, light, 0, va);
						flow(pose, cam, x1, yb1, z1, sprite, r, g, b, light, u1, vb);
						flow(pose, cam, x1, yb0, z1, sprite, r, g, b, light, u1, 0);
					} else {
						flow(pose, cam, x1, yb0, z1, sprite, r, g, b, light, u1, 0);
						flow(pose, cam, x1, yb1, z1, sprite, r, g, b, light, u1, vb);
						flow(pose, cam, x0, ya1, z0, sprite, r, g, b, light, 0, va);
						flow(pose, cam, x0, ya0, z0, sprite, r, g, b, light, 0, 0);
					}
				}
			}
		}
	}

	/** A corner of flowing water; u, v in metres (the flowing texture is two blocks wide: half of it a metre). */
	private static void flow(Matrix4f pose, Vec3 cam, double x, double y, double z, TextureAtlasSprite sprite, int r, int g, int b, int light, double u, double v) {
		WATER.vertex(pose, (float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z)).color(r, g, b, 235).uv(sprite.getU(Math.min(Math.max(u, 0), 1) * 8), sprite.getV(Math.min(Math.max(v, 0), 1) * 8)).uv2(light)
				.normal((float) LEAK.nx, (float) LEAK.ny, (float) LEAK.nz).endVertex();
	}
}
