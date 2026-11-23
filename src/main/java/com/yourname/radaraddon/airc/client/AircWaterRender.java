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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * AIRC-4: what is seen of the water in ships' chambers.
 *
 * The sea's surface is not drawn inside chambers whose own water stands lower. The world's water
 * is one sheet that knows nothing of ships, so it cuts through every hull that lies across the waterline; depth alone is
 * written on the part of that sheet's plane inside such chambers, a hair's breadth on the camera's side of it, and the sheet
 * fails the depth test there. (Under a shader pack: skipped unless maskWithShaders = depth, a trial, AIRC-VIS-1; never in
 * its shadow pass.)
 *
 * Before that mask, in the same stage (after the solid world and the block entities, before the world's translucent blocks;
 * were it after the mask, a hold's water under the sea's plane would be hidden from a deck above it): each chamber's own
 * water, a level surface cut out of the chamber's boxes at the height that holds its volume as the ship is drawn this frame
 * (so it stays level while the ship rolls, and runs to the low side), tiled with the game's water texture cell by cell of the
 * ship and lit cell by cell with the ship's own light; the water pouring through openings (a stream thrown from the opening,
 * see {@link AircLeakShape}), the foam where it lands, and its spray ({@link AircLeakEffects}).
 *
 * Its own buffers; nothing is allocated per box in a frame. Ships out of sight or far off are passed over, and a surface is
 * drawn on the one side the camera is on.
 */
public final class AircWaterRender {
	/** The mask lies this far from the sea's surface, towards the camera; chambers whose water is this near it are left alone. */
	private static final double OFFSET = 0.004, LEVEL_WITH_SEA = 0.02;
	/** Ships farther than this from the camera are not drawn. */
	private static final double FAR = 160.0;
	private static final ResourceLocation STILL = new ResourceLocation("block/water_still"), FLOWING = new ResourceLocation("block/water_flow"), OVERLAY = new ResourceLocation("block/water_overlay");
	private static final double[] FACE = new double[12], CUT = new double[24];
	private static final BufferBuilder MASK = new BufferBuilder(1 << 14), WATER = new BufferBuilder(1 << 16), SPRAY = new BufferBuilder(1 << 16);
	/** The buffer in hand: the standing water (surfaces, faces) first, then what lies on and over it (streams, foam, drops), each sorted in itself. A translucent face writes depth even where it is clear, so foam drawn before the surface under it would cut a hole in the water. */
	private static BufferBuilder into = WATER;
	private static final double[] CORNER = new double[24], POLY = new double[18], ANGLE = new double[6], M = new double[12], SCRATCH = new double[8];
	private static final Long2ObjectOpenHashMap<double[]> GUESS = new Long2ObjectOpenHashMap<>();
	private static final AircLeakShape LEAK = new AircLeakShape();
	private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();
	private static final double[] RING = new double[AircLeakShape.MOST * 24];
	private static final int[] RING_LIGHT = new int[AircLeakShape.MOST];
	private static final double[] MID = new double[AircLeakShape.MOST * 3];
	private static final int[] CORNERS = new int[4];
	/** The GL state the mask and the water came in with (AIRC-VIS-1). */
	private static final AircGlState MASK_STATE = new AircGlState(), WATER_STATE = new AircGlState();
	/** How often the mask or the water was passed over because a shader pack was drawing its shadow map (AIRC-VIS-1, for the tests). */
	static long shadowSkips;
	/**
	 * AIRC-VIS-1 A2: how far the mask lies off the sea's surface under a shader pack. The pack moves the sea's vertices up and
	 * down with its waves, past a mask a hair's breadth off; on the bench (BSL v8.4) 0.004 left sheets of sea in the cabin,
	 * 0.05 and 0.15 none, 0.3 a band of its own: the least that cleared it, half as much again.
	 */
	static final double SHADER_OFFSET = 0.075;
	/** The same, as /radar_airc mask offset set it for this run of the client (not in the file). */
	static volatile double shaderOffset = SHADER_OFFSET;
	private static double[] surface = new double[0];
	private static double[] inverse;
	/** The ship whose water is being drawn (for the light: inside its hull or outside it). */
	private static AircTopology lit;
	// the frame in hand
	private static Matrix4f pose;
	private static Matrix3f normal;
	private static double camX, camY, camZ;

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
	private static boolean[] running = new boolean[0];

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
			if (pose == null) {
				pose = new AircPose(M[4], M[5], M[6], height);
				// the pools something is flowing into or out of
				if (running.length < pools) running = new boolean[pools];
				java.util.Arrays.fill(running, 0, pools, false);
				AircWorld world = AircWorld.peek(Minecraft.getInstance().level);
				if (world != null) for (int open : world.flowPortals(v.shipId)) {
					if (open < 0 || open >= t.portals.length) continue;
					int a = t.poolA(t.portals[open]), b = t.poolB(t.portals[open]);
					if (a >= 0 && a < pools) running[a] = true;
					if (b >= 0 && b < pools) running[b] = true;
				}
			}
			double eta = AircHydro.poolLevel(t, q, pose, v.water[q], guess[q], SCRATCH);
			guess[q] = eta;
			surface[q] = eta + height;
			// A film of water is drawn three hundredths of a block deep at least. Thinner, it lies in the floor's own depth and
			// is not seen: a passage water runs through in a thin sheet looked dry between the room it came from and the
			// stream it left by (seen in the user's game).
			// Water less than a centimetre deep: a film that is running (the pool has an opening something flows through) is
			// drawn three hundredths deep, so it is seen; one that only lies there is not drawn at all. (Drawn where it lay,
			// in the floor's own depth, it showed only where the floor's face was missing: as a square of water under a model
			// block standing in a dry cabin, seen in the user's game.)
			double floor = AircHydro.poolBottom(t, q, pose) + height;
			if (surface[q] < floor + 0.01) surface[q] = q < running.length && running[q] ? floor + 0.03 : Double.NEGATIVE_INFINITY;
		}
	}

	// ---------------------------------------------------------------- the sea's surface, masked

	static void mask(RenderLevelStageEvent e) {
		if (!AircConfig.enabled() || !AircConfig.mask()) return;
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) return;
		// (a shader pack's shadow map is no place for it; under a pack itself, only on trial: AIRC-VIS-1, maskWithShaders)
		if (ShaderPipelineCompat.shadowPass()) {
			shadowSkips++;
			return;
		}
		if (ShaderPipelineCompat.packInUse() && !AircConfig.maskWithShaders()) return;
		AircWorld world = AircWorld.peek(level);
		if (world == null) return;
		AircShipView[] views = world.views();
		if (views.length == 0) return;
		// (under a shader pack, on trial, the mask may lie farther off the sea: /radar_airc mask offset, AIRC-VIS-1 A2)
		double offset = ShaderPipelineCompat.packInUse() ? shaderOffset : OFFSET;
		Vec3 cam = e.getCamera().getPosition();
		Matrix4f pose = e.getPoseStack().last().pose();
		boolean any = false;
		for (AircShipView v : views) {
			double sea = v.seaY;
			if (Double.isNaN(sea) || v.minY > sea || v.maxY < sea || !inSight(e, v, cam)) continue;
			if (!frameMap(level, v)) continue;
			frameSurface(v);
			double plane = cam.y >= sea ? sea + offset : sea - offset;
			AircTopology t = v.topology;
			for (int u = 0; u < t.units.length; u++) {
				// The sea's sheet is taken out of every chamber whose own water does not stand at the sea's level: lower, and
				// also higher (a hull lifted or heeled with water left in it: the sea's sheet lay in the cabin as a second
				// water under the cabin's own, seen in the user's game). A chamber full to its top keeps it.
				double own = surface[t.unitPool[u]];
				if (own == Double.POSITIVE_INFINITY || Math.abs(own - sea) < LEVEL_WITH_SEA) continue;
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
			// ... and out of the hull's see-through blocks themselves (a pane of glass at the waterline is no chamber, and the
			// sea's sheet lay inside it: seen in the user's game)
			int[] f = v.faces;
			for (int i = 0; i + 5 < f.length; i += 6) {
				if (f[i + 5] >= 0 || (i >= 6 && f[i] == f[i - 6] && f[i + 1] == f[i - 5] && f[i + 2] == f[i - 4])) continue;
				double x0 = t.ox + f[i], y0 = t.oy + f[i + 1], z0 = t.oz + f[i + 2];
				int n = AircWaterline.cut(M, x0, y0, z0, x0 + 1, y0 + 1, z0 + 1, sea, POLY, CORNER, ANGLE);
				if (n < 3) continue;
				if (!any) {
					MASK.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
					any = true;
				}
				for (int k = 1; k + 1 < n; k++) {
					MASK.vertex(pose, (float) (POLY[0] - cam.x), (float) (plane - cam.y), (float) (POLY[2] - cam.z)).endVertex();
					MASK.vertex(pose, (float) (POLY[3 * k] - cam.x), (float) (plane - cam.y), (float) (POLY[3 * k + 2] - cam.z)).endVertex();
					MASK.vertex(pose, (float) (POLY[3 * k + 3] - cam.x), (float) (plane - cam.y), (float) (POLY[3 * k + 5] - cam.z)).endVertex();
				}
			}
		}
		if (!any) return;
		// (the five pieces of GL state it changes are put back as they came, not to their defaults: AIRC-VIS-1)
		MASK_STATE.take();
		RenderSystem.setShader(GameRenderer::getPositionShader);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		RenderSystem.disableCull();
		RenderSystem.colorMask(false, false, false, false);
		try {
			BufferUploader.drawWithShader(MASK.end());
		} finally {
			MASK_STATE.put();
		}
	}

	/** Is the ship near enough and in the camera's view? */
	private static boolean inSight(RenderLevelStageEvent e, AircShipView v, Vec3 cam) {
		if (cam.x < v.minX - FAR || cam.x > v.maxX + FAR || cam.y < v.minY - FAR || cam.y > v.maxY + FAR || cam.z < v.minZ - FAR || cam.z > v.maxZ + FAR) return false;
		return e.getFrustum() == null || e.getFrustum().isVisible(new AABB(v.minX - 2, v.minY - 2, v.minZ - 2, v.maxX + 2, v.maxY + 2, v.maxZ + 2));
	}

	// ---------------------------------------------------------------- the chambers' own water

	/**
	 * Which part of the streams is being drawn: false, the part inside the hull (with all the rest of the chambers' water,
	 * before the world's translucent blocks); true, the part outside it, after them. Outside, the stream falls before the sea:
	 * drawn before the sea without depth, the sea was then laid over it, and the stream looked as if it ran on under the sea's
	 * surface, seen through it (the user's game: water pouring out of the bottom of a ship held over the sea).
	 */
	private static boolean outer;

	static void water(RenderLevelStageEvent e) {
		water(e, false);
	}

	/** The streams' part outside the hull: to be called once the world's translucent blocks are drawn. */
	static void outside(RenderLevelStageEvent e) {
		if (AircConfig.effects()) water(e, true);
	}

	private static void water(RenderLevelStageEvent e, boolean outside) {
		outer = outside;
		if (!AircConfig.enabled() || !AircConfig.drawWater()) return;
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) return;
		if (ShaderPipelineCompat.shadowPass()) {
			shadowSkips++;
			return;
		}
		AircWorld world = AircWorld.peek(level);
		if (world == null) return;
		AircShipView[] views = world.views();
		if (views.length == 0 && AircLeakEffects.count == 0) return;
		Vec3 cam = e.getCamera().getPosition();
		pose = e.getPoseStack().last().pose();
		normal = e.getPoseStack().last().normal();
		camX = cam.x;
		camY = cam.y;
		camZ = cam.z;
		TextureAtlasSprite still = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(STILL), flowing = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(FLOWING);
		RenderType type = RenderType.translucent();
		int tint = 0x3F76E4;
		WATER.begin(type.mode(), type.format());
		SPRAY.begin(type.mode(), type.format());
		// (the translucent type's set-up and clean-up leave blending, culling and depth writes at their defaults; they are put
		// back as they came instead: AIRC-VIS-1)
		WATER_STATE.take();
		try {
			for (AircShipView v : views) {
				AircTopology t = v.topology;
				int[] flowing0 = world.flowPortals(v.shipId);
				boolean wet = flowing0.length > 0 || v.faces.length > 0;
				for (int q = 0; q < t.pools() && !wet; q++) wet = v.surfaceY[q] != Double.NEGATIVE_INFINITY && v.surfaceY[q] != Double.POSITIVE_INFINITY;
				if (!wet || !inSight(e, v, cam) || !frameMap(level, v)) continue;
				inverse = AircWorld.inverse(M);
				if (inverse == null) continue;
				frameSurface(v);
				tint = BiomeColors.getAverageWaterColor(level, AT.set((int) Math.floor(0.5 * (v.minX + v.maxX)), (int) Math.floor(0.5 * (v.minY + v.maxY)), (int) Math.floor(0.5 * (v.minZ + v.maxZ))));
				lit = t;
				into = WATER;
				if (!outside) surfaces(level, v, t, still, tint);
				// (only for a camera that is not in the sea itself: from out in the water these faces showed as pale sheets
				// on the hull, seen in the user's game)
				if (!outside && e.getCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.WATER) faces(level, v, t, mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(OVERLAY), tint);
				into = SPRAY;
				if (AircConfig.effects()) streams(level, world, v, t, flowing, still, tint, (level.getGameTime() % 24000L + e.getPartialTick()) * 0.05);
			}
			into = SPRAY;
			if (!outside && AircLeakEffects.count > 0) drops(e, still, tint);
		} finally {
			into = WATER;
			try {
				draw(type, WATER);
				draw(type, SPRAY);
			} finally {
				WATER_STATE.put();
			}
		}
	}

	/**
	 * Draws one of the buffers as the game's translucent blocks are drawn, but without writing depth. This water comes before
	 * the world's own translucent blocks; had it written depth, every such block behind it would have failed against it and
	 * vanished (seen in the user's game: blocks whose models are drawn in the translucent layer showed only the water's surface
	 * where they stood under it).
	 */
	private static void draw(RenderType type, BufferBuilder buffer) {
		// (not sorted back to front: sorting every quad every frame was more than half of what this drawing cost, by the
		// user's own profile: 4.7% of the render thread out of 8.7%. Nothing here writes depth, so an order that is not back
		// to front only shifts a tint where two sheets of water lie over each other; it opens no holes.)
		BufferBuilder.RenderedBuffer built = buffer.end();
		type.setupRenderState();
		try {
			RenderSystem.depthMask(false);
			BufferUploader.drawWithShader(built);
		} finally {
			RenderSystem.depthMask(true);
			type.clearRenderState();
		}
	}

	private static void put(double x, double y, double z, int r, int g, int b, int a, float u, float v, int light, float nx, float ny, float nz) {
		into.vertex(pose, (float) (x - camX), (float) (y - camY), (float) (z - camZ)).color(r, g, b, a).uv(u, v).uv2(light).normal(normal, nx, ny, nz).endVertex();
	}

	/**
	 * Each wet pool's surface: its boxes cut at its level, a column of the ship at a time (the texture is laid, and the light
	 * taken, by the ship's cells). Seen from one side only: from over it, or from under it.
	 */
	private static void surfaces(ClientLevel level, AircShipView v, AircTopology t, TextureAtlasSprite sprite, int tint) {
		// the ship's axis that stands most upright now: the columns run along it
		int up = Math.abs(M[4]) >= Math.abs(M[5]) && Math.abs(M[4]) >= Math.abs(M[6]) ? 0 : Math.abs(M[5]) >= Math.abs(M[6]) ? 1 : 2;
		int ua = up == 0 ? 1 : 0, va = up == 2 ? 1 : 2;
		int r = tint >> 16 & 255, g = tint >> 8 & 255, bl = tint & 255;
		for (int u = 0; u < t.units.length; u++) {
			int q = t.unitPool[u];
			double y = surface[q];
			if (Double.isInfinite(y)) continue;
			// a pool level with the sea shows the sea's own surface
			if (!Double.isNaN(v.seaY) && Math.abs(y - v.seaY) < LEVEL_WITH_SEA) continue;
			AircBox b = t.units[u];
			if (AircWaterline.cut(M, t.ox, t.oy, t.oz, b, y, POLY, CORNER, ANGLE) < 3) continue;
			boolean above = camY >= y;
			float ny = above ? 1 : -1;
			int a0 = ua == 0 ? b.x0 : ua == 1 ? b.y0 : b.z0, a1 = ua == 0 ? b.x1 : ua == 1 ? b.y1 : b.z1;
			int c0 = va == 0 ? b.x0 : va == 1 ? b.y0 : b.z0, c1 = va == 0 ? b.x1 : va == 1 ? b.y1 : b.z1;
			for (int i = a0; i < a1; i++) for (int j = c0; j < c1; j++) {
				double x0 = t.ox + (up == 0 ? b.x0 : ua == 0 ? i : j), y0 = t.oy + (up == 1 ? b.y0 : ua == 1 ? i : j), z0 = t.oz + (up == 2 ? b.z0 : va == 2 ? j : i);
				double x1 = up == 0 ? t.ox + b.x1 : x0 + 1, y1 = up == 1 ? t.oy + b.y1 : y0 + 1, z1 = up == 2 ? t.oz + b.z1 : z0 + 1;
				int n = AircWaterline.cut(M, x0, y0, z0, x1, y1, z1, y, POLY, CORNER, ANGLE);
				if (n < 3) continue;
				double cu = (ua == 0 ? t.ox : ua == 1 ? t.oy : t.oz) + i, cv = (va == 0 ? t.ox : va == 1 ? t.oy : t.oz) + j;
				// its middle (the light is the ship's there) and which way round its corners run
				double sx = 0, sz = 0, turn = 0;
				for (int k = 0; k < n; k++) {
					int k1 = (k + 1) % n;
					sx += POLY[3 * k];
					sz += POLY[3 * k + 2];
					turn += POLY[3 * k] * POLY[3 * k1 + 2] - POLY[3 * k1] * POLY[3 * k + 2];
				}
				// (the brighter of the light at the surface and just over it: a cell cut thin against a wall is not left dark)
				int la = light(level, sx / n, y, sz / n), lb = light(level, sx / n, y + 0.6, sz / n);
				int light = Math.max(la & 0xFFFF, lb & 0xFFFF) | Math.max(la >>> 16, lb >>> 16) << 16;
				// Both ways round: whichever faces the camera is drawn, the other is culled. (Choosing one by which way the
				// corners ran left pieces of a heeled ship's water undrawn: seen in the user's game.)
				for (int way = 0; way < 2; way++) {
					boolean reverse = way == 1;
					for (int k = 1; k + 1 < n; k += 2) {
						CORNERS[0] = 0;
						CORNERS[1] = k;
						CORNERS[2] = k + 1;
						CORNERS[3] = Math.min(k + 2, n - 1);
						for (int c = 0; c < 4; c++) {
							int at = CORNERS[reverse ? 3 - c : c];
							double x = POLY[3 * at], z = POLY[3 * at + 2];
							// where the corner lies in its cell of the ship: the texture's place
							double lu = inverse[4 * ua] * x + inverse[4 * ua + 1] * y + inverse[4 * ua + 2] * z + inverse[4 * ua + 3] - cu;
							double lv = inverse[4 * va] * x + inverse[4 * va + 1] * y + inverse[4 * va + 2] * z + inverse[4 * va + 3] - cv;
							lu = lu < 0 ? 0 : lu > 1 ? 1 : lu;
							lv = lv < 0 ? 0 : lv > 1 ? 1 : lv;
							put(x, y, z, r, g, bl, 255, sprite.getU(lu * 16), sprite.getV(lv * 16), light, 0, ny, 0);
						}
					}
				}
			}
		}
		// the water of a room, drawn on into the near half of the cell of a block beside it that does not fill its cell (a
		// shut door, a slab on edge, a panel); the block itself hides what of it lies behind it
		int[] part = v.part;
		for (int i = 0; i + 2 < part.length; i += 3) {
			int gx = part[i], gy = part[i + 1], gz = part[i + 2];
			if (t.unitAt(gx, gy, gz) != AircTopology.CELL_SOLID) continue;
			boolean drawn = false;
			for (int pass = 0; pass < 3 && !drawn; pass++) {
				int axis = pass == 0 ? 0 : pass == 1 ? 2 : 1;
				for (int d = -1; d <= 1; d += 2) {
					int near = t.unitAt(gx + (axis == 0 ? d : 0), gy + (axis == 1 ? d : 0), gz + (axis == 2 ? d : 0));
					if (near < 0) continue;
					double y = surface[t.unitPool[near]];
					if (Double.isInfinite(y) || (!Double.isNaN(v.seaY) && Math.abs(y - v.seaY) < LEVEL_WITH_SEA)) continue;
					double lo = d < 0 ? 0.0 : 0.5, hi = lo + 0.5;
					double x0 = t.ox + gx + (axis == 0 ? lo : 0), y0 = t.oy + gy + (axis == 1 ? lo : 0), z0 = t.oz + gz + (axis == 2 ? lo : 0);
					double x1 = t.ox + gx + (axis == 0 ? hi : 1), y1 = t.oy + gy + (axis == 1 ? hi : 1), z1 = t.oz + gz + (axis == 2 ? hi : 1);
					int n = AircWaterline.cut(M, x0, y0, z0, x1, y1, z1, y, POLY, CORNER, ANGLE);
					if (n < 3) continue;
					drawn = true;
					double sx = 0, sz = 0;
					for (int k = 0; k < n; k++) {
						sx += POLY[3 * k];
						sz += POLY[3 * k + 2];
					}
					// (lit as the room's water beside it is)
					int light = light(level, sx / n - M[axis] * d * 0.75, y + 0.3, sz / n - M[8 + axis] * d * 0.75);
					double cu = (ua == 0 ? t.ox + gx : ua == 1 ? t.oy + gy : t.oz + gz), cv = (va == 0 ? t.ox + gx : va == 1 ? t.oy + gy : t.oz + gz);
					for (int way = 0; way < 2; way++) {
						for (int k = 1; k + 1 < n; k += 2) {
							CORNERS[0] = 0;
							CORNERS[1] = k;
							CORNERS[2] = k + 1;
							CORNERS[3] = Math.min(k + 2, n - 1);
							for (int c = 0; c < 4; c++) {
								int at = CORNERS[way == 1 ? 3 - c : c];
								double x = POLY[3 * at], z = POLY[3 * at + 2];
								double lu = inverse[4 * ua] * x + inverse[4 * ua + 1] * y + inverse[4 * ua + 2] * z + inverse[4 * ua + 3] - cu;
								double lv = inverse[4 * va] * x + inverse[4 * va + 1] * y + inverse[4 * va + 2] * z + inverse[4 * va + 3] - cv;
								lu = lu < 0 ? 0 : lu > 1 ? 1 : lu;
								lv = lv < 0 ? 0 : lv > 1 ? 1 : lv;
								put(x, y, z, r, g, bl, 255, sprite.getU(lu * 16), sprite.getV(lv * 16), light, 0, way == 0 ? 1 : -1, 0);
							}
						}
					}
				}
			}
		}
	}

	/**
	 * The water seen through the hull: behind every pane of glass (or other see-through watertight block) and in every
	 * opening to the outside, the face of the water beyond (the sea, or the water of the room on the other side) up to where
	 * that water stands, turned towards the viewer on the dry side, as the game itself draws water against glass. The world's
	 * water has no face there (its neighbours are all water), and without this a window under the waterline looks out on air.
	 */
	private static void faces(ClientLevel level, AircShipView v, AircTopology t, TextureAtlasSprite sprite, int tint) {
		int[] f = v.faces;
		int r = tint >> 16 & 255, g = tint >> 8 & 255, b = tint & 255;
		int[] pouring = AircWorld.peek(level) == null ? new int[0] : AircWorld.peek(level).flowPortals(v.shipId);
		faces:
		for (int i = 0; i + 5 < f.length; i += 6) {
			int pool = f[i + 4];
			// an opening water is pouring through shows its stream, not a wall of standing water (seen in the user's game)
			if (f[i + 5] >= 0) for (int open : pouring) if (open == f[i + 5]) continue faces;
			double water = pool < 0 ? v.seaY : pool < surface.length ? surface[pool] : Double.NaN;
			if (Double.isNaN(water) || water == Double.NEGATIVE_INFINITY) continue;
			int side = f[i + 3], axis = side >> 1, ua = (axis + 1) % 3, va = (axis + 2) % 3;
			boolean positive = (side & 1) == 1;
			// the face, a hair's breadth on the water's side; its corners run so that it faces back into the cell
			double plane = f[i + axis] + (positive ? 1.004 : -0.004);
			double low = Double.POSITIVE_INFINITY;
			for (int c = 0; c < 4; c++) {
				int corner = positive ? 3 - c : c;
				double pu = f[i + ua] + (corner == 1 || corner == 2 ? 1 : 0), pv = f[i + va] + (corner >= 2 ? 1 : 0);
				double lx = (axis == 0 ? plane : ua == 0 ? pu : pv) + t.ox, ly = (axis == 1 ? plane : ua == 1 ? pu : pv) + t.oy, lz = (axis == 2 ? plane : ua == 2 ? pu : pv) + t.oz;
				FACE[3 * c] = M[0] * lx + M[1] * ly + M[2] * lz + M[3];
				FACE[3 * c + 1] = M[4] * lx + M[5] * ly + M[6] * lz + M[7];
				FACE[3 * c + 2] = M[8] * lx + M[9] * ly + M[10] * lz + M[11];
				low = Math.min(low, FACE[3 * c + 1]);
			}
			if (low >= water) continue;
			int n = under(FACE, 4, CUT, water);
			if (n < 3) continue;
			// the light of the water there: the world's for the sea, the ship's for a room
			double mx = 0, my = 0, mz = 0;
			for (int k = 0; k < n; k++) {
				mx += CUT[3 * k];
				my += CUT[3 * k + 1];
				mz += CUT[3 * k + 2];
			}
			double out = positive ? 0.5 : -0.5, ox = M[axis] * out, oy = M[4 + axis] * out, oz = M[8 + axis] * out;
			int light = pool < 0 ? LevelRenderer.getLightColor(level, AT.set((int) Math.floor(mx / n + ox), (int) Math.floor(my / n + oy), (int) Math.floor(mz / n + oz))) : light(level, mx / n + ox, my / n + oy, mz / n + oz);
			float nx = (float) (positive ? -M[axis] : M[axis]), ny = (float) (positive ? -M[4 + axis] : M[4 + axis]), nz = (float) (positive ? -M[8 + axis] : M[8 + axis]);
			for (int k = 1; k + 1 < n; k += 2) {
				for (int c = 0; c < 4; c++) {
					int at = c == 0 ? 0 : c == 1 ? k : c == 2 ? k + 1 : Math.min(k + 2, n - 1);
					double x = CUT[3 * at], y = CUT[3 * at + 1], z = CUT[3 * at + 2];
					// where the corner lies on the block's face: the texture's place (upright faces have the texture's top upwards)
					double fu = inverse[4 * ua] * x + inverse[4 * ua + 1] * y + inverse[4 * ua + 2] * z + inverse[4 * ua + 3] - t.ox * (ua == 0 ? 1 : 0) - t.oy * (ua == 1 ? 1 : 0) - t.oz * (ua == 2 ? 1 : 0) - f[i + ua];
					double fv = inverse[4 * va] * x + inverse[4 * va + 1] * y + inverse[4 * va + 2] * z + inverse[4 * va + 3] - t.ox * (va == 0 ? 1 : 0) - t.oy * (va == 1 ? 1 : 0) - t.oz * (va == 2 ? 1 : 0) - f[i + va];
					fu = fu < 0 ? 0 : fu > 1 ? 1 : fu;
					fv = fv < 0 ? 0 : fv > 1 ? 1 : fv;
					double tu = ua == 1 ? fv : fu, tv = ua == 1 ? 1 - fu : va == 1 ? 1 - fv : fv;
					put(x, y, z, r, g, b, 255, sprite.getU(tu * 16), sprite.getV(tv * 16), light, nx, ny, nz);
				}
			}
		}
	}

	/** Keeps of a polygon (x y z a corner) the part under the height y; returns its corners (eight at most). */
	private static int under(double[] in, int n, double[] out, double y) {
		if (y == Double.POSITIVE_INFINITY) {
			System.arraycopy(in, 0, out, 0, 3 * n);
			return n;
		}
		int count = 0;
		for (int k = 0; k < n && count < 8; k++) {
			int j = (k + 1) % n;
			double ya = in[3 * k + 1], yb = in[3 * j + 1];
			boolean ia = ya <= y, ib = yb <= y;
			if (ia) {
				out[3 * count] = in[3 * k];
				out[3 * count + 1] = ya;
				out[3 * count++ + 2] = in[3 * k + 2];
			}
			if (ia != ib && count < 8) {
				double q = (y - ya) / (yb - ya);
				out[3 * count] = in[3 * k] + q * (in[3 * j] - in[3 * k]);
				out[3 * count + 1] = y;
				out[3 * count++ + 2] = in[3 * k + 2] + q * (in[3 * j + 2] - in[3 * k + 2]);
			}
		}
		return count;
	}

	/**
	 * The light at a world point: inside the hull the ship's own (its blocks hold it, not the sea round it); outside the hull
	 * the world's (water pouring out of a ship in daylight was lit with the dark of the shipyard: seen in game).
	 */
	private static int light(ClientLevel level, double x, double y, double z) {
		double lx = inverse[0] * x + inverse[1] * y + inverse[2] * z + inverse[3], ly = inverse[4] * x + inverse[5] * y + inverse[6] * z + inverse[7], lz = inverse[8] * x + inverse[9] * y + inverse[10] * z + inverse[11];
		AircTopology t = lit;
		if (t != null && t.unitAt((int) Math.floor(lx) - t.ox, (int) Math.floor(ly) - t.oy, (int) Math.floor(lz) - t.oz) < 0) return LevelRenderer.getLightColor(level, AT.set((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)));
		return LevelRenderer.getLightColor(level, AT.set((int) Math.floor(lx), (int) Math.floor(ly), (int) Math.floor(lz)));
	}

	/** The water pouring through openings: for each a stream from the opening to where it lands, and the foam there. */
	private static void streams(ClientLevel level, AircWorld world, AircShipView v, AircTopology t, TextureAtlasSprite sprite, TextureAtlasSprite still, int tint, double seconds) {
		int[] portals = world.flowPortals(v.shipId);
		float[] flows = world.flowWater(v.shipId);
		int tr = tint >> 16 & 255, tg = tint >> 8 & 255, tb = tint & 255;
		final AircLeakShape s = LEAK;
		for (int i = 0; i < portals.length && i < flows.length; i++) {
			if (!s.compute(t, portals[i], flows[i], M, inverse, surface, v.seaY)) continue;
			int n = s.corners, count = s.sections;
			// a hatch in a floor with only a little water running to it is not full of water: the water goes over its rim and
			// falls as a curtain round the hole. (Drawn as a full hatch narrowing to its stream, a flat sheet of water lay across
			// the whole opening with a thin column under its middle: seen in the user's game, at a stairwell.)
			boolean curtain = s.curtain();
			int thin = curtain ? (int) (80 + 155 * Math.min(1.0, s.scale[1] / 0.6)) : 235;
			// (water that runs into water at nearly its own height is a current on it, not a fall: drawn fainter)
			double faint = 0.45 + 0.55 * s.force();
			// every section's corners: the opening's shape, shrunk, set square to the way the water goes there
			for (int c = 0; c < count; c++) {
				double bx = s.ty[c] * s.az - s.tz[c] * s.ay, by = s.tz[c] * s.ax - s.tx[c] * s.az, bz = s.tx[c] * s.ay - s.ty[c] * s.ax;
				// the stream is not a rod: it wavers, the more the farther from the opening, and its skin swells and thins
				double sway = Math.min(c * 0.006, 0.04), wa = sway * Math.sin(seconds * 9.0 + c * 0.35 + i), wb = sway * Math.cos(seconds * 7.1 + c * 0.45 + i * 2.1);
				double cx = s.px[c] + wa * s.ax + wb * bx, cy = s.py[c] + wa * s.ay + wb * by, cz = s.pz[c] + wa * s.az + wb * bz;
				// the water fills the opening it comes through and spreads as it goes: the stream is as wide as the opening
				// where it comes in and widens steadily from there (to nearly twice that), breaking up as it does
				// ... but only as much water as really flows: the section the flow needs at the speed it has there (a trickle over
				// a sill is a thin sheet however big the opening; drawn as wide as the opening it looked like a torrent while
				// the room behind it took minutes to drain: seen in the user's game), widened by the spreading
				double sa = s.across(c), su = s.thick(c);
				MID[3 * c] = cx;
				MID[3 * c + 1] = cy;
				MID[3 * c + 2] = cz;
				for (int k = 0; k < n; k++) {
					int o = (c * 8 + k) * 3;
					RING[o] = cx + sa * s.along[k] * s.ax + su * s.up[k] * bx;
					RING[o + 1] = cy + sa * s.along[k] * s.ay + su * s.up[k] * by;
					RING[o + 2] = cz + sa * s.along[k] * s.az + su * s.up[k] * bz;
				}
				RING_LIGHT[c] = light(level, s.px[c], s.py[c], s.pz[c]);
			}
			// the water standing in the opening itself, seen from both sides
			int w0 = white(tr, s.speed[0]), w1 = white(tg, s.speed[0]), w2 = white(tb, s.speed[0]);
			// (not a hatch's seen from above: the water over the hatch is there to be seen, and this lay in it as a pale sheet)
			for (int k = 1; k + 1 < n && !curtain && !outer && !(s.floor && camY > s.midY); k += 2) {
				int k3 = Math.min(k + 2, n - 1);
				for (int side = 0; side < 2; side++) {
					for (int c = 0; c < 4; c++) {
						int at = c == 0 ? 0 : c == 1 ? k : c == 2 ? k + 1 : k3;
						if (side == 1) at = c == 0 ? k3 : c == 1 ? k + 1 : c == 2 ? k : 0;
						float u = (float) Math.min(Math.max(s.along[at] + 0.5, 0), 1), w = (float) Math.min(Math.max(0.5 - s.up[at], 0), 1);
						put(RING[3 * at], RING[3 * at + 1], RING[3 * at + 2], w0, w1, w2, 235, sprite.getU(u * 8), sprite.getV(w * 8), RING_LIGHT[0], (float) (side == 0 ? s.nx : -s.nx), (float) (side == 0 ? s.ny : -s.ny), (float) (side == 0 ? s.nz : -s.nz));
					}
				}
			}
			// the stream: a skin from section to section, half a metre of the flowing texture a time (it tiles every metre)
			if (curtain) curtain(level, t, s, sprite, tr, tg, tb, thin);
			for (int c = 0; c + 1 < count && !curtain; c++) {
				double dx = s.px[c + 1] - s.px[c], dy = s.py[c + 1] - s.py[c], dz = s.pz[c + 1] - s.pz[c], length = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (length < 1.0e-4 || AircLeakShape.outsideAt(t, inverse, s.px[c] + 0.5 * dx, s.py[c] + 0.5 * dy, s.pz[c] + 0.5 * dz) != outer) continue;
				float v0 = (c & 1) * 0.5f, v1 = v0 + (float) Math.min(length, 0.5);
				int r0 = white(tr, s.speed[c]), g0 = white(tg, s.speed[c]), b0 = white(tb, s.speed[c]), r1 = white(tr, s.speed[c + 1]), g1 = white(tg, s.speed[c + 1]), b1 = white(tb, s.speed[c + 1]);
				// (thinner to the eye the wider it has spread)
				int fade0 = curtain ? thin : (int) (235 * faint / Math.sqrt(AircLeakShape.spread(c))), fade1 = curtain ? thin : (int) (235 * faint / Math.sqrt(AircLeakShape.spread(c + 1)));
				for (int k = 0; k < n; k++) {
					int k1 = (k + 1) % n, a = (c * 8 + k) * 3, b = (c * 8 + k1) * 3, a2 = a + 24, b2 = b + 24;
					double ex = RING[b] - RING[a], ey = RING[b + 1] - RING[a + 1], ez = RING[b + 2] - RING[a + 2];
					float u1 = (float) Math.min(Math.sqrt(ex * ex + ey * ey + ez * ez), 1.0);
					if (u1 < 0.01f) continue;
					// outwards: from the section's middle to the edge's
					double ox = 0.5 * (RING[a] + RING[b]) - s.px[c], oy = 0.5 * (RING[a + 1] + RING[b + 1]) - s.py[c], oz = 0.5 * (RING[a + 2] + RING[b + 2]) - s.pz[c], ol = Math.sqrt(ox * ox + oy * oy + oz * oz);
					float fx = ol > 1.0e-6 ? (float) (ox / ol) : 0, fy = ol > 1.0e-6 ? (float) (oy / ol) : 1, fz = ol > 1.0e-6 ? (float) (oz / ol) : 0;
					put(RING[a], RING[a + 1], RING[a + 2], r0, g0, b0, fade0, sprite.getU(0), sprite.getV(v0 * 8), RING_LIGHT[c], fx, fy, fz);
					put(RING[a2], RING[a2 + 1], RING[a2 + 2], r1, g1, b1, fade1, sprite.getU(0), sprite.getV(v1 * 8), RING_LIGHT[c + 1], fx, fy, fz);
					put(RING[b2], RING[b2 + 1], RING[b2 + 2], r1, g1, b1, fade1, sprite.getU(u1 * 8), sprite.getV(v1 * 8), RING_LIGHT[c + 1], fx, fy, fz);
					put(RING[b], RING[b + 1], RING[b + 2], r0, g0, b0, fade0, sprite.getU(u1 * 8), sprite.getV(v0 * 8), RING_LIGHT[c], fx, fy, fz);
					put(RING[b], RING[b + 1], RING[b + 2], r0, g0, b0, fade0, sprite.getU(u1 * 8), sprite.getV(v0 * 8), RING_LIGHT[c], -fx, -fy, -fz);
					put(RING[b2], RING[b2 + 1], RING[b2 + 2], r1, g1, b1, fade1, sprite.getU(u1 * 8), sprite.getV(v1 * 8), RING_LIGHT[c + 1], -fx, -fy, -fz);
					put(RING[a2], RING[a2 + 1], RING[a2 + 2], r1, g1, b1, fade1, sprite.getU(0), sprite.getV(v1 * 8), RING_LIGHT[c + 1], -fx, -fy, -fz);
					put(RING[a], RING[a + 1], RING[a + 2], r0, g0, b0, fade0, sprite.getU(0), sprite.getV(v0 * 8), RING_LIGHT[c], -fx, -fy, -fz);
				}
			}
			// (lit from just over where it lands: the place itself may be a block of the world's water, or the floor)
			if (s.landing != 0 && s.force() > 0.25 && AircLeakShape.outsideAt(t, inverse, s.landX, s.landY + 0.1, s.landZ) == outer) foam(t, s, still, tr, tg, tb, light(level, s.landX, s.landY + 0.6, s.landZ), seconds + i * 1.7);
		}
	}

	/**
	 * The curtain round a hatch (see AircLeakShape.curtain), from the rings already made: every side of the hole in pieces of
	 * a metre at most, each falling by itself. No piece where a wall stands on the floor above (no water comes from there),
	 * and a piece ends where something stands in its way that is not hull: a stair, a machine. (It fell through the stairs of
	 * a stairwell to the floor below.)
	 */
	private static void curtain(ClientLevel level, AircTopology t, AircLeakShape s, TextureAtlasSprite sprite, int tr, int tg, int tb, int alpha) {
		int n = s.corners, count = s.sections;
		for (int k = 0; k < n; k++) {
			int k1 = (k + 1) % n, a = k * 3, b = k1 * 3;
			double ex = RING[b] - RING[a], ey = RING[b + 1] - RING[a + 1], ez = RING[b + 2] - RING[a + 2], length = Math.sqrt(ex * ex + ey * ey + ez * ez);
			if (length < 0.01) continue;
			int pieces = (int) Math.min(Math.max(Math.ceil(length - 0.05), 1), 16);
			// outwards: from the hole's middle to this side's
			double ox = 0.5 * (RING[a] + RING[b]) - MID[0], oy = 0.5 * (RING[a + 1] + RING[b + 1]) - MID[1], oz = 0.5 * (RING[a + 2] + RING[b + 2]) - MID[2], ol = Math.sqrt(ox * ox + oy * oy + oz * oz);
			if (ol < 1.0e-6) continue;
			float fx = (float) (ox / ol), fy = (float) (oy / ol), fz = (float) (oz / ol);
			for (int j = 0; j < pieces; j++) {
				double f0 = (double) j / pieces, f1 = (double) (j + 1) / pieces, fm = 0.5 * (f0 + f1);
				if (AircLeakShape.solidAt(t, inverse, RING[a] + ex * fm + 0.55 * fx - 0.5 * s.nx, RING[a + 1] + ey * fm + 0.55 * fy - 0.5 * s.ny, RING[a + 2] + ez * fm + 0.55 * fz - 0.5 * s.nz)) continue;
				float u1 = (float) Math.min(length / pieces, 1.0);
				for (int c = 0; c + 1 < count; c++) {
					int a1 = (c * 8 + k) * 3, b1 = (c * 8 + k1) * 3, a2 = a1 + 24, b2 = b1 + 24;
					double x0 = RING[a1] + (RING[b1] - RING[a1]) * f0, y0 = RING[a1 + 1] + (RING[b1 + 1] - RING[a1 + 1]) * f0, z0 = RING[a1 + 2] + (RING[b1 + 2] - RING[a1 + 2]) * f0;
					double x1 = RING[a1] + (RING[b1] - RING[a1]) * f1, y1 = RING[a1 + 1] + (RING[b1 + 1] - RING[a1 + 1]) * f1, z1 = RING[a1 + 2] + (RING[b1 + 2] - RING[a1 + 2]) * f1;
					double x2 = RING[a2] + (RING[b2] - RING[a2]) * f0, y2 = RING[a2 + 1] + (RING[b2 + 1] - RING[a2 + 1]) * f0, z2 = RING[a2 + 2] + (RING[b2 + 2] - RING[a2 + 2]) * f0;
					double x3 = RING[a2] + (RING[b2] - RING[a2]) * f1, y3 = RING[a2 + 1] + (RING[b2 + 1] - RING[a2 + 1]) * f1, z3 = RING[a2 + 2] + (RING[b2 + 2] - RING[a2 + 2]) * f1;
					double fall = Math.sqrt((x2 - x0) * (x2 - x0) + (y2 - y0) * (y2 - y0) + (z2 - z0) * (z2 - z0));
					if (fall < 1.0e-4) continue;
					boolean stop = inTheWay(level, 0.5 * (x2 + x3), 0.5 * (y2 + y3), 0.5 * (z2 + z3));
					if (AircLeakShape.outsideAt(t, inverse, 0.25 * (x0 + x1 + x2 + x3), 0.25 * (y0 + y1 + y2 + y3), 0.25 * (z0 + z1 + z2 + z3)) != outer) {
						if (stop) break;
						continue;
					}
					float v0 = (c & 1) * 0.5f, v1 = v0 + (float) Math.min(fall, 0.5);
					int r0 = white(tr, s.speed[c]), g0 = white(tg, s.speed[c]), b0 = white(tb, s.speed[c]), r1 = white(tr, s.speed[c + 1]), g1 = white(tg, s.speed[c + 1]), bl1 = white(tb, s.speed[c + 1]);
					for (int side = 0; side < 2; side++) {
						float gx = side == 0 ? fx : -fx, gy = side == 0 ? fy : -fy, gz = side == 0 ? fz : -fz;
						if (side == 0) {
							put(x0, y0, z0, r0, g0, b0, alpha, sprite.getU(0), sprite.getV(v0 * 8), RING_LIGHT[c], gx, gy, gz);
							put(x2, y2, z2, r1, g1, bl1, alpha, sprite.getU(0), sprite.getV(v1 * 8), RING_LIGHT[c + 1], gx, gy, gz);
							put(x3, y3, z3, r1, g1, bl1, alpha, sprite.getU(u1 * 8), sprite.getV(v1 * 8), RING_LIGHT[c + 1], gx, gy, gz);
							put(x1, y1, z1, r0, g0, b0, alpha, sprite.getU(u1 * 8), sprite.getV(v0 * 8), RING_LIGHT[c], gx, gy, gz);
						} else {
							put(x1, y1, z1, r0, g0, b0, alpha, sprite.getU(u1 * 8), sprite.getV(v0 * 8), RING_LIGHT[c], gx, gy, gz);
							put(x3, y3, z3, r1, g1, bl1, alpha, sprite.getU(u1 * 8), sprite.getV(v1 * 8), RING_LIGHT[c + 1], gx, gy, gz);
							put(x2, y2, z2, r1, g1, bl1, alpha, sprite.getU(0), sprite.getV(v1 * 8), RING_LIGHT[c + 1], gx, gy, gz);
							put(x0, y0, z0, r0, g0, b0, alpha, sprite.getU(0), sprite.getV(v0 * 8), RING_LIGHT[c], gx, gy, gz);
						}
					}
					if (stop) break;
				}
			}
		}
	}

	/** Something that is not air stands at a world point of a ship, with a body there (its collision shape holds the point). */
	private static boolean inTheWay(ClientLevel level, double x, double y, double z) {
		double lx = inverse[0] * x + inverse[1] * y + inverse[2] * z + inverse[3], ly = inverse[4] * x + inverse[5] * y + inverse[6] * z + inverse[7], lz = inverse[8] * x + inverse[9] * y + inverse[10] * z + inverse[11];
		BlockPos at = BlockPos.containing(lx, ly, lz);
		net.minecraft.world.level.block.state.BlockState state = level.getBlockState(at);
		if (state.isAir()) return false;
		net.minecraft.world.phys.shapes.VoxelShape shape = state.getCollisionShape(level, at);
		if (shape.isEmpty()) return false;
		for (AABB box : shape.toAabbs()) if (box.contains(lx - at.getX(), ly - at.getY(), lz - at.getZ())) return true;
		return false;
	}

	/** A colour of the water made whiter the faster the water goes (it is broken and full of air). */
	private static int white(int c, double speed) {
		double w = Math.min(Math.max(0.12 + speed * 0.035, 0.12), 0.5);
		return (int) (c + (255 - c) * w);
	}

	/** Where a stream lands: a patch of white water round the place, fading outwards, kept out of the walls; it breathes a little. */
	private static void foam(AircTopology t, AircLeakShape s, TextureAtlasSprite sprite, int tr, int tg, int tb, int light, double seconds) {
		boolean onWater = s.landing == 1;
		double radius = Math.min(Math.max(0.4 + 0.5 * Math.sqrt(s.area) + 0.05 * s.landSpeed, 0.5), 1.5) * (onWater ? 1.0 : 0.75) * (1 + 0.07 * Math.sin(seconds * 9.0));
		double y = s.landY + (onWater ? 0.012 : 0.02);
		int centre = onWater ? 105 : 60, r = (tr + 3 * 255) / 4, g = (tg + 3 * 255) / 4, b = (tb + 3 * 255) / 4;
		boolean above = camY >= y;
		float ny = above ? 1 : -1, mu = sprite.getU(8), mv = sprite.getV(8);
		double px = 0, pz = 0;
		for (int k = 0; k <= 8; k++) {
			double angle = (k % 8) * Math.PI / 4 + seconds * 0.6, cos = Math.cos(angle), sin = Math.sin(angle), reach = radius * (0.85 + 0.15 * Math.sin(seconds * 5.0 + k * 2.4));
			if (AircLeakShape.solidAt(t, inverse, s.landX + cos * reach, y + 0.1, s.landZ + sin * reach)) {
				reach *= 0.5;
				if (AircLeakShape.solidAt(t, inverse, s.landX + cos * reach, y + 0.1, s.landZ + sin * reach)) reach = 0.12;
			}
			double x = s.landX + cos * reach, z = s.landZ + sin * reach;
			if (onWater && above) for (int ring = 0; ring < 3; ring++) {
				// rings running out over the water from where it lands, fading as they go
				double phase = (seconds * 0.9 + ring / 3.0) % 1.0, r0 = radius * (0.6 + 2.6 * phase), r1 = r0 + 0.22, next = (k + 1) * Math.PI / 4 + seconds * 0.6;
				if (k == 8 || AircLeakShape.solidAt(t, inverse, s.landX + cos * r1, y + 0.1, s.landZ + sin * r1) || AircLeakShape.solidAt(t, inverse, s.landX + Math.cos(next) * r1, y + 0.1, s.landZ + Math.sin(next) * r1)) continue;
				int fade = (int) (80 * (1 - phase) * Math.min(phase * 5, 1));
				put(s.landX + cos * r0, y, s.landZ + sin * r0, 255, 255, 255, fade, mu, mv, light, 0, 1, 0);
				put(s.landX + cos * r1, y, s.landZ + sin * r1, 255, 255, 255, 0, mu, mv, light, 0, 1, 0);
				put(s.landX + Math.cos(next) * r1, y, s.landZ + Math.sin(next) * r1, 255, 255, 255, 0, mu, mv, light, 0, 1, 0);
				put(s.landX + Math.cos(next) * r0, y, s.landZ + Math.sin(next) * r0, 255, 255, 255, fade, mu, mv, light, 0, 1, 0);
			}
			if (k > 0) {
				// a three-cornered piece from the middle (white) to two points of the rim (clear); the other way round from under
				double ax = above ? px : x, az = above ? pz : z, bx = above ? x : px, bz = above ? z : pz;
				put(s.landX, y, s.landZ, r, g, b, centre, mu, mv, light, 0, ny, 0);
				put(bx, y, bz, r, g, b, 0, sprite.getU(8 + 8 * (bx - s.landX) / 2.6), sprite.getV(8 + 8 * (bz - s.landZ) / 2.6), light, 0, ny, 0);
				put(ax, y, az, r, g, b, 0, sprite.getU(8 + 8 * (ax - s.landX) / 2.6), sprite.getV(8 + 8 * (az - s.landZ) / 2.6), light, 0, ny, 0);
				put(ax, y, az, r, g, b, 0, sprite.getU(8 + 8 * (ax - s.landX) / 2.6), sprite.getV(8 + 8 * (az - s.landZ) / 2.6), light, 0, ny, 0);
			}
			px = x;
			pz = z;
		}
	}

	/** The spray: every drop a small square turned to the camera, where it is between the last tick and this. */
	private static void drops(RenderLevelStageEvent e, TextureAtlasSprite sprite, int tint) {
		Vector3f left = e.getCamera().getLeftVector(), up = e.getCamera().getUpVector(), look = e.getCamera().getLookVector();
		float partial = e.getPartialTick();
		int r = ((tint >> 16 & 255) + 2 * 255) / 3, g = ((tint >> 8 & 255) + 2 * 255) / 3, b = ((tint & 255) + 2 * 255) / 3;
		float u0 = sprite.getU(6), u1 = sprite.getU(8), v0 = sprite.getV(6), v1 = sprite.getV(8);
		for (int i = 0; i < AircLeakEffects.count; i++) {
			double x = AircLeakEffects.X0[i] + (AircLeakEffects.X[i] - AircLeakEffects.X0[i]) * partial, y = AircLeakEffects.Y0[i] + (AircLeakEffects.Y[i] - AircLeakEffects.Y0[i]) * partial,
					z = AircLeakEffects.Z0[i] + (AircLeakEffects.Z[i] - AircLeakEffects.Z0[i]) * partial;
			float age = Math.min((AircLeakEffects.AGE[i] + partial) / AircLeakEffects.LIFE[i], 1), size = AircLeakEffects.SIZE[i];
			int alpha;
			if (AircLeakEffects.MIST[i]) {
				size *= 1 + 1.2f * age;
				alpha = (int) (120 * (1 - age) * Math.min(age * 6, 1));
			} else alpha = (int) (235 * Math.min((1 - age) * 2.5f, 1));
			if (alpha <= 2) continue;
			int rr = AircLeakEffects.MIST[i] ? 255 : r, gg = AircLeakEffects.MIST[i] ? 255 : g, bb = AircLeakEffects.MIST[i] ? 255 : b, light = AircLeakEffects.LIGHT[i];
			double lx = left.x() * size, ly = left.y() * size, lz = left.z() * size, ux = up.x() * size, uy = up.y() * size, uz = up.z() * size;
			if (!AircLeakEffects.MIST[i]) {
				// a drop is a thin line of water along its flight, never a square: at least three times as long as wide
				double fx = AircLeakEffects.X[i] - AircLeakEffects.X0[i], fy = AircLeakEffects.Y[i] - AircLeakEffects.Y0[i], fz = AircLeakEffects.Z[i] - AircLeakEffects.Z0[i], fl = Math.sqrt(fx * fx + fy * fy + fz * fz);
				double wide = size * 0.3, half = Math.max(wide * 3, Math.min(size + fl * 0.3, 0.16));
				if (fl > 1.0e-4) {
					ux = fx / fl * half;
					uy = fy / fl * half;
					uz = fz / fl * half;
					// across: square to the flight and to the line of sight
					double cx = uy * look.z() - uz * look.y(), cy = uz * look.x() - ux * look.z(), cz = ux * look.y() - uy * look.x(), cl = Math.sqrt(cx * cx + cy * cy + cz * cz);
					if (cl > 1.0e-6) {
						lx = cx / cl * wide;
						ly = cy / cl * wide;
						lz = cz / cl * wide;
					}
				} else {
					lx *= 0.38;
					ly *= 0.38;
					lz *= 0.38;
					ux *= 1.2;
					uy *= 1.2;
					uz *= 1.2;
				}
			}
			put(x - lx - ux, y - ly - uy, z - lz - uz, rr, gg, bb, alpha, u1, v1, light, -look.x(), -look.y(), -look.z());
			put(x - lx + ux, y - ly + uy, z - lz + uz, rr, gg, bb, alpha, u1, v0, light, -look.x(), -look.y(), -look.z());
			put(x + lx + ux, y + ly + uy, z + lz + uz, rr, gg, bb, alpha, u0, v0, light, -look.x(), -look.y(), -look.z());
			put(x + lx - ux, y + ly - uy, z + lz - uz, rr, gg, bb, alpha, u0, v1, light, -look.x(), -look.y(), -look.z());
			if (!AircLeakEffects.MIST[i]) {
				put(x + lx - ux, y + ly - uy, z + lz - uz, rr, gg, bb, alpha, u0, v1, light, -look.x(), -look.y(), -look.z());
				put(x + lx + ux, y + ly + uy, z + lz + uz, rr, gg, bb, alpha, u0, v0, light, -look.x(), -look.y(), -look.z());
				put(x - lx + ux, y - ly + uy, z - lz + uz, rr, gg, bb, alpha, u1, v0, light, -look.x(), -look.y(), -look.z());
				put(x - lx - ux, y - ly - uy, z - lz - uz, rr, gg, bb, alpha, u1, v1, light, -look.x(), -look.y(), -look.z());
			}
		}
	}
}
