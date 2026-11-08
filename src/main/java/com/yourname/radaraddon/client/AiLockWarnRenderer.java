package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiLockWarnSnap;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 锁定：飞机到目标船的红色光柱 + 目标细柱。自有 MESH，不碰 FAR_MESH。禁止内部类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class AiLockWarnRenderer {

	private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("aiLock", 24576);
	private static final double VIEW = 720.0;
	private static final boolean DRAW = false;

	private AiLockWarnRenderer() {}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		try {
			AiLockWarnClient.clear();
		} catch (Throwable ignored) {
		}
	}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
		if (!DRAW) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
		List<AiLockWarnSnap> list = AiLockWarnClient.visible();
		if (list.isEmpty()) return;

		Map<Long, AiLockWarnSnap> byKey = new HashMap<>();
		for (AiLockWarnSnap s : list) {
			long key = (s.shipId * 31L) ^ s.source.asLong();
			AiLockWarnSnap old = byKey.get(key);
			if (old == null || s.urgency() > old.urgency()) byKey.put(key, s);
		}
		if (byKey.isEmpty()) return;
		if (!MESH.tryEnter()) return;

		Vec3 cam = event.getCamera().getPosition();
		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		try {
			pose.translate(-cam.x, -cam.y, -cam.z);
			Matrix4f mat = pose.last().pose();

			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(false);
			RenderSystem.disableCull();
			RenderSystem.setShader(GameRenderer::getPositionColorShader);

			BufferBuilder buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
			int drawn = 0;
			double view2 = VIEW * VIEW;
			for (AiLockWarnSnap s : byKey.values()) {
				if (drawn >= 8) break;
				AABB box = worldBox(mc, s);
				if (box == null) continue;
				double mx = (box.minX + box.maxX) * 0.5;
				double mz = (box.minZ + box.maxZ) * 0.5;
				double my = (box.minY + box.maxY) * 0.5;
				Vec3 to = new Vec3(mx, my, mz);
				Vec3 from = sourceWorld(mc, s);
				double dFrom = cam.distanceToSqr(from);
				double dTo = cam.distanceToSqr(to);
				if (dFrom > view2 && dTo > view2) continue;
				float urgency = s.urgency();
				float periodMs = 1100f - urgency * 980f;
				if (periodMs < 90f) periodMs = 90f;
				float phase = (float) ((System.currentTimeMillis() % (long) periodMs) / periodMs);
				float breath = 0.5f + 0.5f * (float) Math.sin(phase * Math.PI * 2.0);
				float a = 0.10f + (0.16f + 0.42f * urgency) * breath;
				double hw = Math.max(0.55, Math.min(3.2, Math.max(box.getXsize(), box.getZsize()) * 0.06));
				double y0 = box.minY - 0.8;
				double y1 = box.maxY + 8.0 + urgency * 4.0;
				column(buf, mat, mx, mz, y0, y1, hw, 1.0f, 0.08f, 0.08f, a * 0.55f);
				column(buf, mat, mx, mz, y0, y1, hw * 0.38, 1.0f, 0.28f, 0.18f, Math.min(0.55f, a * 0.7f));
				float half = 0.28f + urgency * 0.42f;
				beam(buf, mat, from, to, half, 1.0f, 0.07f, 0.07f, a);
				beam(buf, mat, from, to, half * 0.38f, 1.0f, 0.32f, 0.18f, Math.min(0.90f, a + 0.18f));
				drawn++;
			}
			MESH.drawIfBuilding();
		} catch (Throwable t) {
			MESH.discardQuiet();
		} finally {
			try {
				RenderSystem.depthMask(true);
				RenderSystem.enableCull();
				RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
				pose.popPose();
			} catch (Throwable ignored) {
			}
			MESH.exit();
		}
	}

	private static Vec3 sourceWorld(Minecraft mc, AiLockWarnSnap s) {
		BlockPos src = s.source;
		if (mc.level != null && VS2ReflectionHelper.isVS2Present()) {
			Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, src);
			if (ship != null) {
				Vec3 v = VS2ReflectionHelper.shipyardPosToWorld(ship,
						src.getX() + 0.5, src.getY() + 0.5, src.getZ() + 0.5);
				if (v != null) {
					Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
					if (nose != null && nose.lengthSqr() > 1.0e-6) {
						return v.add(nose.normalize().scale(3.0));
					}
					return v;
				}
				BlockPos w = VS2ReflectionHelper.shipyardToWorld(ship, src);
				if (w != null) return Vec3.atCenterOf(w);
			}
		}
		return Vec3.atCenterOf(src);
	}

	private static AABB worldBox(Minecraft mc, AiLockWarnSnap s) {
		if (s.shipId != 0L && mc.level != null && VS2ReflectionHelper.isVS2Present()) {
			Object ship = VS2ReflectionHelper.getShipById(mc.level, s.shipId);
			if (ship != null) {
				AABB box = VS2ReflectionHelper.getShipAABB(ship);
				if (box != null) return box;
			}
		}
		double hx = Math.max(4.0, s.dx * 0.5);
		double hy = Math.max(3.0, s.dy * 0.5);
		double hz = Math.max(4.0, s.dz * 0.5);
		return new AABB(s.cx - hx, s.cy - hy, s.cz - hz, s.cx + hx, s.cy + hy, s.cz + hz);
	}

	private static void beam(BufferBuilder buf, Matrix4f m, Vec3 a, Vec3 b, float half,
							 float r, float g, float bl, float al) {
		double dx = b.x - a.x;
		double dy = b.y - a.y;
		double dz = b.z - a.z;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 0.5) return;
		double inv = 1.0 / len;
		dx *= inv;
		dy *= inv;
		dz *= inv;
		double sx = dz;
		double sy = 0.0;
		double sz = -dx;
		double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
		if (sl < 1.0e-6) {
			sx = 1.0;
			sy = 0.0;
			sz = 0.0;
			sl = 1.0;
		}
		double invs = half / sl;
		sx *= invs;
		sy *= invs;
		sz *= invs;
		double ux = dy * sz - dz * sy;
		double uy = dz * sx - dx * sz;
		double uz = dx * sy - dy * sx;
		double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
		if (ul < 1.0e-6) {
			ux = 0.0;
			uy = half;
			uz = 0.0;
		} else {
			double invu = half / ul;
			ux *= invu;
			uy *= invu;
			uz *= invu;
		}
		ribbon(buf, m, a, b, sx, sy, sz, r, g, bl, al);
		ribbon(buf, m, a, b, ux, uy, uz, r, g, bl, al);
	}

	private static void ribbon(BufferBuilder buf, Matrix4f m, Vec3 a, Vec3 b,
							   double ox, double oy, double oz,
							   float r, float g, float bl, float al) {
		float ax0 = (float) (a.x - ox), ay0 = (float) (a.y - oy), az0 = (float) (a.z - oz);
		float ax1 = (float) (a.x + ox), ay1 = (float) (a.y + oy), az1 = (float) (a.z + oz);
		float bx0 = (float) (b.x - ox), by0 = (float) (b.y - oy), bz0 = (float) (b.z - oz);
		float bx1 = (float) (b.x + ox), by1 = (float) (b.y + oy), bz1 = (float) (b.z + oz);
		quad(buf, m, ax0, ay0, az0, ax1, ay1, az1, bx1, by1, bz1, bx0, by0, bz0, r, g, bl, al);
	}

	private static void column(BufferBuilder buf, Matrix4f m, double cx, double cz,
							   double y0, double y1, double hw, float r, float g, float b, float a) {
		float x0 = (float) (cx - hw), x1 = (float) (cx + hw);
		float z0 = (float) (cz - hw), z1 = (float) (cz + hw);
		float ya = (float) y0, yb = (float) y1;
		quad(buf, m, x0, ya, z0, x1, ya, z0, x1, yb, z0, x0, yb, z0, r, g, b, a);
		quad(buf, m, x1, ya, z1, x0, ya, z1, x0, yb, z1, x1, yb, z1, r, g, b, a);
		quad(buf, m, x0, ya, z1, x0, ya, z0, x0, yb, z0, x0, yb, z1, r, g, b, a);
		quad(buf, m, x1, ya, z0, x1, ya, z1, x1, yb, z1, x1, yb, z0, r, g, b, a);
	}

	private static void quad(BufferBuilder buf, Matrix4f m,
							 float x0, float y0, float z0, float x1, float y1, float z1,
							 float x2, float y2, float z2, float x3, float y3, float z3,
							 float r, float g, float b, float a) {
		buf.vertex(m, x0, y0, z0).color(r, g, b, a).endVertex();
		buf.vertex(m, x1, y1, z1).color(r, g, b, a).endVertex();
		buf.vertex(m, x2, y2, z2).color(r, g, b, a).endVertex();
		buf.vertex(m, x3, y3, z3).color(r, g, b, a).endVertex();
	}
}
