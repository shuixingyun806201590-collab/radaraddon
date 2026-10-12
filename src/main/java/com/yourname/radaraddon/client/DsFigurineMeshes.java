package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.deadlystrike.DsFigurineBlockEntity;
import com.yourname.radaraddon.deadlystrike.DsFigurineChannel;
import com.yourname.radaraddon.deadlystrike.DsFigurineShape;
import com.yourname.radaraddon.deadlystrike.DsFigurineYawPacket;
import com.yourname.radaraddon.deadlystrike.DsFigurineZoomPacket;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.mojang.blaze3d.vertex.PoseStack;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 手办用自己的 VertexBuffer。不碰全局 Tesselator，不碰 FAR_MESH。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DsFigurineMeshes {

	private static final Map<Long, DsFigurineMesh> LIVE = new HashMap<>();
	/** 手持、掉落物、物品栏。不跟世界方块共用格子键。 */
	private static final LinkedHashMap<Long, DsFigurineMesh> CARRIED = new LinkedHashMap<>(8, 0.75f, true);
	private static final int CARRIED_CAP = 6;
	/** 相对世界里 100% 拓印的放大。用户要大约 260%。 */
	public static final float CARRIED_ZOOM = 2.6f;
	private static final java.util.HashSet<Long> DRAW_FAIL = new java.util.HashSet<>();
	private static final java.util.HashSet<Long> SHADER_LOG = new java.util.HashSet<>();
	private static Level bound;

	private DsFigurineMeshes() {
	}

	public static void draw(PoseStack pose, float partial, DsFigurineBlockEntity be,
			MultiBufferSource buffers, int light) {
		if (be == null || be.count <= 0 || be.xs == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Level level = mc.level;
		if (level == null) {
			return;
		}
		if (bound != level) {
			clear();
			bound = level;
		}
		long key = be.getBlockPos().asLong();
		DsFigurineMesh mesh = LIVE.get(key);
		if (mesh == null || mesh.revision != be.revision) {
			if (mesh != null) {
				mesh.close();
			}
			mesh = upload(be);
			if (mesh == null) {
				LIVE.remove(key);
				return;
			}
			LIVE.put(key, mesh);
		}
		if (mesh.buffer == null) {
			return;
		}
		float spin = be.displayMode == 1 ? ((level.getGameTime() + partial) % 3600.0f) * 0.35f : 0f;
		float zoom = DsFigurineZoomPacket.clamp(be.zoom) / 100.0f;
		pose.pushPose();
		pose.translate(0.5 + be.nudgeX / 16.0, 0.28 + be.nudgeY / 16.0, 0.5 + be.nudgeZ / 16.0);
		pose.scale(zoom, zoom, zoom);
		pose.mulPose(Axis.YP.rotationDegrees(be.yawDeg + spin));
		if (ShaderPipelineCompat.packInUse()) {
			int lit = brighter(level, be.getBlockPos(), light);
			if (mesh.lit == null || !mesh.lit.draw(pose, lit)) {
				RenderSystem.setShader(GameRenderer::getPositionColorShader);
				mesh.buffer.bind();
				try {
					mesh.buffer.drawWithShader(pose.last().pose(), RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
				} catch (Throwable ignored) {
				} finally {
					VertexBuffer.unbind();
				}
			}
			if (buffers != null) {
				DsFigurineCrew.drawLit(pose, buffers, light, be);
			}
			// #region agent log
			if (SHADER_LOG.add(key)) {
				int quads = mesh.lit == null ? 0 : mesh.lit.quads;
				com.yourname.radaraddon.deadlystrike.DsNdjson.log("S", "DsFigurineMeshes.draw", "shader",
						"{\"quads\":" + quads + ",\"light\":" + light + "}");
			}
			// #endregion
			pose.popPose();
			return;
		}
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		RenderSystem.disableCull();
		RenderSystem.disableBlend();
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		mesh.buffer.bind();
		try {
			mesh.buffer.drawWithShader(pose.last().pose(), RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
		} catch (Throwable ex) {
			// #region agent log
			if (DRAW_FAIL.add(key)) {
				com.yourname.radaraddon.deadlystrike.DsNdjson.log("E", "DsFigurineMeshes.draw", "draw-fail",
						"{\"err\":\"" + ex.getClass().getSimpleName() + "\"}");
			}
			// #endregion
		} finally {
			VertexBuffer.unbind();
			RenderSystem.enableCull();
		}
		DsFigurineCrew.draw(pose, be);
		castShadow(pose, mesh);
		pose.popPose();
	}

	/** 手办这一格往往比四周暗。取自身和六个邻居里最亮的天空光、方块光。 */
	private static int brighter(Level level, BlockPos pos, int light) {
		if (level == null || pos == null) {
			return light;
		}
		int block = (light >> 4) & 15;
		int sky = (light >> 20) & 15;
		try {
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (Direction dir : Direction.values()) {
				int packed = level.getRawBrightness(at.setWithOffset(pos, dir), 0);
				int b = (packed >> 4) & 15;
				int s = (packed >> 20) & 15;
				if (b > block) {
					block = b;
				}
				if (s > sky) {
					sky = s;
				}
			}
		} catch (Throwable ignored) {
		}
		return (block << 4) | (sky << 20);
	}

	private static BlockPos figurineAt(Minecraft mc, BlockHitResult hit) {
		BlockPos direct = hit.getBlockPos();
		if (mc.level.getBlockState(direct).getBlock() == RadarAddonMod.DS_FIGURINE_BLOCK.get()) {
			return direct;
		}
		BlockPos best = null;
		double bestDist = 4.0;
		Vec3 at = hit.getLocation();
		for (int dy = -2; dy <= 2; dy++) {
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					BlockPos p = direct.offset(dx, dy, dz);
					if (mc.level.getBlockState(p).getBlock() != RadarAddonMod.DS_FIGURINE_BLOCK.get()) {
						continue;
					}
					double d = at.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
					if (d < bestDist) {
						bestDist = d;
						best = p;
					}
				}
			}
		}
		return best;
	}

	public static void drop(long key) {
		DsFigurineMesh mesh = LIVE.remove(key);
		if (mesh != null) {
			mesh.close();
		}
		DsFigurineCrew.drop(key);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onScroll(InputEvent.MouseScrollingEvent event) {
		if (event.isCanceled()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.screen != null || !mc.player.isShiftKeyDown()) {
			return;
		}
		if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return;
		}
		BlockPos pos = figurineAt(mc, hit);
		if (pos == null) {
			return;
		}
		event.setCanceled(true);
		BlockEntity raw = ExistingBlockEntities.get(mc.level, pos);
		if (SensorDisplayWrench.held(mc.player)) {
			int curYaw = raw instanceof DsFigurineBlockEntity fig ? fig.yawDeg : 0;
			int nextYaw = DsFigurineYawPacket.step(curYaw, event.getScrollDelta());
			if (raw instanceof DsFigurineBlockEntity fig) {
				fig.yawDeg = nextYaw;
			}
			mc.player.displayClientMessage(Component.literal("手办：朝向 " + nextYaw + "°"), true);
			DsFigurineChannel.sendToServer(new DsFigurineYawPacket(pos, nextYaw));
			// #region agent log
			com.yourname.radaraddon.deadlystrike.DsNdjson.log("G", "DsFigurineMeshes.onScroll", "yaw-send",
					"{\"yaw\":" + nextYaw + ",\"x\":" + pos.getX() + ",\"y\":" + pos.getY() + ",\"z\":" + pos.getZ() + "}");
			// #endregion
			return;
		}
		int cur = raw instanceof DsFigurineBlockEntity fig ? fig.zoom : DsFigurineZoomPacket.NORMAL;
		int next = DsFigurineZoomPacket.step(cur, event.getScrollDelta());
		if (raw instanceof DsFigurineBlockEntity fig) {
			fig.zoom = next;
		}
		mc.player.displayClientMessage(Component.literal("手办：" + next + "%"), true);
		DsFigurineChannel.sendToServer(new DsFigurineZoomPacket(pos, next));
		// #region agent log
		com.yourname.radaraddon.deadlystrike.DsNdjson.log("G", "DsFigurineMeshes.onScroll", "zoom-send",
				"{\"zoom\":" + next + ",\"hasBe\":" + (raw instanceof DsFigurineBlockEntity)
						+ ",\"x\":" + pos.getX() + ",\"y\":" + pos.getY() + ",\"z\":" + pos.getZ() + "}");
		// #endregion
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		clear();
		bound = null;
	}

	private static void clear() {
		for (DsFigurineMesh mesh : LIVE.values()) {
			if (mesh != null) {
				mesh.close();
			}
		}
		LIVE.clear();
		for (DsFigurineMesh mesh : CARRIED.values()) {
			if (mesh != null) {
				mesh.close();
			}
		}
		CARRIED.clear();
		DRAW_FAIL.clear();
		SHADER_LOG.clear();
		DsFigurineCrew.clear();
	}

	/**
	 * 物品栏、手持、掉落物上的船体。调用前把姿态原点放在底座中心的甲板高度。
	 * 网格按世界里 100% 的尺寸烘焙，这里再放大到大约 260%。
	 */
	public static void drawCarried(PoseStack pose, DsFigurineBlockEntity be, int light) {
		if (pose == null || be == null || be.count <= 0 || be.xs == null) {
			return;
		}
		long key = carriedKey(be);
		DsFigurineMesh mesh;
		if (CARRIED.containsKey(key)) {
			mesh = CARRIED.get(key);
		} else {
			mesh = upload(be);
			CARRIED.put(key, mesh);
			trimCarried();
		}
		if (mesh == null || mesh.buffer == null) {
			return;
		}
		pose.pushPose();
		pose.mulPose(Axis.YP.rotationDegrees(be.yawDeg));
		pose.scale(CARRIED_ZOOM, CARRIED_ZOOM, CARRIED_ZOOM);
		if (mesh.lit == null || !mesh.lit.draw(pose, light)) {
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(true);
			RenderSystem.disableCull();
			RenderSystem.disableBlend();
			RenderSystem.setShader(GameRenderer::getPositionColorShader);
			mesh.buffer.bind();
			try {
				mesh.buffer.drawWithShader(pose.last().pose(), RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
			} catch (Throwable ignored) {
			} finally {
				VertexBuffer.unbind();
				RenderSystem.enableCull();
			}
		}
		pose.popPose();
	}

	private static long carriedKey(DsFigurineBlockEntity be) {
		long h = be.sourceShip;
		h = h * 31L + be.count;
		h = h * 31L + be.spanX;
		h = h * 31L + be.spanY;
		h = h * 31L + be.spanZ;
		h = h * 31L + be.gen;
		if (be.xs != null && be.count > 0) {
			int last = Math.min(be.count, be.xs.length) - 1;
			h = h * 31L + be.xs[0];
			h = h * 31L + be.zs[0];
			h = h * 31L + be.xs[last];
			h = h * 31L + (be.zs != null && last < be.zs.length ? be.zs[last] : 0);
		}
		return h;
	}

	private static void trimCarried() {
		while (CARRIED.size() > CARRIED_CAP) {
			var it = CARRIED.entrySet().iterator();
			if (!it.hasNext()) {
				return;
			}
			DsFigurineMesh old = it.next().getValue();
			it.remove();
			if (old != null) {
				old.close();
			}
		}
	}

	private static DsFigurineMesh upload(DsFigurineBlockEntity be) {
		DsFigurineLit.begin();
		int n = be.count;
		if (n <= 0 || be.xs == null || be.ys == null || be.zs == null) {
			DsFigurineLit.abort();
			return null;
		}
		if (!be.modeled && be.rgb == null) {
			DsFigurineLit.abort();
			return null;
		}
		int span = Math.max(be.spanX, Math.max(be.spanY, be.spanZ));
		if (span < 1) {
			span = 1;
		}
		float pix = 0.70f / span;
		float ox = (be.spanX - 1) * 0.5f;
		float oz = (be.spanZ - 1) * 0.5f;
		if (be.modeled) {
			return uploadModel(be, n, span, pix, ox, oz);
		}
		int bytes = Math.max(1024, n * 6 * 4 * 16);
		BufferBuilder buf = new BufferBuilder(bytes);
		try {
			buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
			int draw = Math.min(n, be.xs.length);
			float unit = 1.0f / DsFigurineShape.UNIT;
			for (int i = 0; i < draw; i++) {
				int e = be.ext != null && i < be.ext.length ? be.ext[i] : DsFigurineShape.FULL;
				float x = (be.xs[i] + DsFigurineShape.ox(e) * unit - ox) * pix;
				float y = (be.ys[i] + DsFigurineShape.oy(e) * unit) * pix;
				float z = (be.zs[i] + DsFigurineShape.oz(e) * unit - oz) * pix;
				float sx = DsFigurineShape.sx(e) * unit * pix;
				float sy = DsFigurineShape.sy(e) * unit * pix;
				float sz = DsFigurineShape.sz(e) * unit * pix;
				int c = be.rgb[i];
				box(buf, x, y, z, sx, sy, sz, (c >> 16) & 255, (c >> 8) & 255, c & 255);
			}
			VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
			vb.bind();
			vb.upload(buf.end());
			VertexBuffer.unbind();
			// #region agent log
			com.yourname.radaraddon.deadlystrike.DsNdjson.log("D", "DsFigurineMeshes.upload", "mesh-ok",
					"{\"n\":" + draw + ",\"span\":" + span + ",\"rev\":" + be.revision + "}");
			// #endregion
			VertexBuffer shadow = buildShadow(be, pix, ox, oz);
			return new DsFigurineMesh(vb, shadow, DsFigurineLit.end(), be.revision);
		} catch (Throwable ex) {
			DsFigurineLit.abort();
			try {
				buf.discard();
			} catch (Throwable ignored) {
			}
			VertexBuffer.unbind();
			// #region agent log
			com.yourname.radaraddon.deadlystrike.DsNdjson.log("D", "DsFigurineMeshes.upload", "mesh-fail",
					"{\"err\":\"" + (ex.getClass().getSimpleName()) + "\"}");
			// #endregion
			return null;
		}
	}

	private static DsFigurineMesh uploadModel(DsFigurineBlockEntity be, int n, int span, float pix, float ox, float oz) {
		int bytes = Math.max(1024, n * 12 * 4 * 16);
		BufferBuilder buf = new BufferBuilder(bytes);
		try {
			buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
			java.util.HashSet<Long> fill = new java.util.HashSet<>();
			int[] stats = DsFigurineModelRaster.fill(buf, fill, be, pix, ox, oz);
			if (stats[2] <= 0) {
				buf.discard();
				DsFigurineLit.abort();
				return null;
			}
			VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
			vb.bind();
			vb.upload(buf.end());
			VertexBuffer.unbind();
			// #region agent log
			com.yourname.radaraddon.deadlystrike.DsNdjson.log("D", "DsFigurineMeshes.upload", "mesh-ok",
					"{\"n\":" + n + ",\"span\":" + span + ",\"rev\":" + be.revision
							+ ",\"model\":" + stats[0] + ",\"fall\":" + stats[1] + "}");
			// #endregion
			return new DsFigurineMesh(vb, shadowOf(fill, pix, ox, oz), DsFigurineLit.end(), be.revision);
		} catch (Throwable ex) {
			DsFigurineLit.abort();
			try {
				buf.discard();
			} catch (Throwable ignored) {
			}
			VertexBuffer.unbind();
			// #region agent log
			com.yourname.radaraddon.deadlystrike.DsNdjson.log("D", "DsFigurineMeshes.upload", "mesh-fail",
					"{\"err\":\"" + ex.getClass().getSimpleName() + "\"}");
			// #endregion
			return null;
		}
	}

	static void box(BufferBuilder b, float x, float y, float z, float sx, float sy, float sz, int r, int g, int bl) {
		float x2 = x + sx;
		float y2 = y + sy;
		float z2 = z + sz;
		quad(b, x, y, z2, x2, y, z2, x2, y, z, x, y, z, shade(r, 0.50f), shade(g, 0.50f), shade(bl, 0.50f));
		quad(b, x, y2, z, x2, y2, z, x2, y2, z2, x, y2, z2, r, g, bl);
		quad(b, x2, y, z, x2, y2, z, x, y2, z, x, y, z, shade(r, 0.80f), shade(g, 0.80f), shade(bl, 0.80f));
		quad(b, x, y, z2, x, y2, z2, x2, y2, z2, x2, y, z2, shade(r, 0.80f), shade(g, 0.80f), shade(bl, 0.80f));
		quad(b, x, y, z, x, y2, z, x, y2, z2, x, y, z2, shade(r, 0.60f), shade(g, 0.60f), shade(bl, 0.60f));
		quad(b, x2, y, z2, x2, y2, z2, x2, y2, z, x2, y, z, shade(r, 0.60f), shade(g, 0.60f), shade(bl, 0.60f));
	}

	static int shade(int channel, float mul) {
		int v = (int) (channel * mul);
		if (v < 0) {
			return 0;
		}
		return v > 255 ? 255 : v;
	}

	private static VertexBuffer buildShadow(DsFigurineBlockEntity be, float pix, float ox, float oz) {
		int n = Math.min(be.count, be.xs.length);
		java.util.HashSet<Long> fill = new java.util.HashSet<>();
		float unit = 1.0f / DsFigurineShape.UNIT;
		int quart = 4;
		for (int i = 0; i < n && fill.size() < 90000; i++) {
			int e = be.ext != null && i < be.ext.length ? be.ext[i] : DsFigurineShape.FULL;
			float x0 = be.xs[i] + DsFigurineShape.ox(e) * unit;
			float z0 = be.zs[i] + DsFigurineShape.oz(e) * unit;
			float x1 = x0 + DsFigurineShape.sx(e) * unit;
			float z1 = z0 + DsFigurineShape.sz(e) * unit;
			int ix0 = (int) Math.floor(x0 * quart);
			int iz0 = (int) Math.floor(z0 * quart);
			int ix1 = (int) Math.ceil(x1 * quart) - 1;
			int iz1 = (int) Math.ceil(z1 * quart) - 1;
			if (ix1 < ix0) {
				ix1 = ix0;
			}
			if (iz1 < iz0) {
				iz1 = iz0;
			}
			for (int ix = ix0; ix <= ix1 && fill.size() < 90000; ix++) {
				for (int iz = iz0; iz <= iz1 && fill.size() < 90000; iz++) {
					fill.add((((long) ix) << 32) ^ (iz & 0xffffffffL));
				}
			}
		}
		return shadowOf(fill, pix, ox, oz);
	}

	static void coverShadow(java.util.HashSet<Long> fill, float x0, float z0, float x1, float z1) {
		if (fill == null || fill.size() >= 90000) {
			return;
		}
		if (x1 < x0) {
			float t = x0;
			x0 = x1;
			x1 = t;
		}
		if (z1 < z0) {
			float t = z0;
			z0 = z1;
			z1 = t;
		}
		int quart = 4;
		int ix0 = (int) Math.floor(x0 * quart);
		int iz0 = (int) Math.floor(z0 * quart);
		int ix1 = (int) Math.ceil(x1 * quart) - 1;
		int iz1 = (int) Math.ceil(z1 * quart) - 1;
		if (ix1 < ix0) {
			ix1 = ix0;
		}
		if (iz1 < iz0) {
			iz1 = iz0;
		}
		for (int ix = ix0; ix <= ix1 && fill.size() < 90000; ix++) {
			for (int iz = iz0; iz <= iz1 && fill.size() < 90000; iz++) {
				fill.add(cellKey(ix, iz));
			}
		}
	}

	private static VertexBuffer shadowOf(java.util.HashSet<Long> fill, float pix, float ox, float oz) {
		if (fill == null || fill.isEmpty()) {
			return null;
		}
		java.util.HashSet<Long> edge = new java.util.HashSet<>();
		if (fill.size() < 24000) {
			for (Long key : fill) {
				int ix = (int) (key >> 32);
				int iz = (int) (key & 0xffffffffL);
				if (!fill.contains(cellKey(ix - 1, iz)) || !fill.contains(cellKey(ix + 1, iz))
						|| !fill.contains(cellKey(ix, iz - 1)) || !fill.contains(cellKey(ix, iz + 1))) {
					stampEdge(edge, fill, ix, iz);
				}
			}
		}
		int quads = fill.size() + edge.size();
		BufferBuilder buf = new BufferBuilder(Math.max(1024, quads * 4 * 16));
		try {
			buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
			float cell = pix / 4.0f;
			for (Long key : fill) {
				shadowCell(buf, key, cell, ox, oz, 96);
			}
			for (Long key : edge) {
				shadowCell(buf, key, cell, ox, oz, 32);
			}
			VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
			vb.bind();
			vb.upload(buf.end());
			VertexBuffer.unbind();
			// #region agent log
			com.yourname.radaraddon.deadlystrike.DsNdjson.log("J", "DsFigurineMeshes.upload", "shadow",
					"{\"quads\":" + quads + ",\"core\":" + fill.size() + "}");
			// #endregion
			return vb;
		} catch (Throwable ex) {
			try {
				buf.discard();
			} catch (Throwable ignored) {
			}
			VertexBuffer.unbind();
			return null;
		}
	}

	private static void stampEdge(java.util.HashSet<Long> edge, java.util.HashSet<Long> fill, int ix, int iz) {
		addEdge(edge, fill, ix - 1, iz);
		addEdge(edge, fill, ix + 1, iz);
		addEdge(edge, fill, ix, iz - 1);
		addEdge(edge, fill, ix, iz + 1);
	}

	private static void addEdge(java.util.HashSet<Long> edge, java.util.HashSet<Long> fill, int ix, int iz) {
		long key = cellKey(ix, iz);
		if (!fill.contains(key)) {
			edge.add(key);
		}
	}

	private static long cellKey(int ix, int iz) {
		return (((long) ix) << 32) ^ (iz & 0xffffffffL);
	}

	private static void shadowCell(BufferBuilder b, long key, float cell, float ox, float oz, int alpha) {
		int ix = (int) (key >> 32);
		int iz = (int) (key & 0xffffffffL);
		float x = ix * cell - ox * cell * 4.0f;
		float z = iz * cell - oz * cell * 4.0f;
		float y = -0.02f;
		b.vertex(x, y, z).color(12, 10, 10, alpha).endVertex();
		b.vertex(x, y, z + cell).color(12, 10, 10, alpha).endVertex();
		b.vertex(x + cell, y, z + cell).color(12, 10, 10, alpha).endVertex();
		b.vertex(x + cell, y, z).color(12, 10, 10, alpha).endVertex();
	}

	private static void castShadow(PoseStack pose, DsFigurineMesh mesh) {
		if (mesh == null || mesh.shadow == null) {
			return;
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableCull();
		RenderSystem.depthMask(false);
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		mesh.shadow.bind();
		try {
			mesh.shadow.drawWithShader(pose.last().pose(), RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
		} catch (Throwable ignored) {
		} finally {
			VertexBuffer.unbind();
			RenderSystem.depthMask(true);
			RenderSystem.disableBlend();
			RenderSystem.enableCull();
		}
	}

	static void quad(BufferBuilder b,
			float x1, float y1, float z1,
			float x2, float y2, float z2,
			float x3, float y3, float z3,
			float x4, float y4, float z4,
			int r, int g, int bl) {
		DsFigurineLit.capture(x1, y1, z1, x2, y2, z2, x3, y3, z3, x4, y4, z4, r, g, bl);
		b.vertex(x1, y1, z1).color(r, g, bl, 255).endVertex();
		b.vertex(x2, y2, z2).color(r, g, bl, 255).endVertex();
		b.vertex(x3, y3, z3).color(r, g, bl, 255).endVertex();
		b.vertex(x4, y4, z4).color(r, g, bl, 255).endVertex();
	}
}
