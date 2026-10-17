package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.deadlystrike.FoxGuideLog;
import com.yourname.radaraddon.munition.MissileSmokeBudget;
import com.yourname.radaraddon.munition.runtime.net.MunitionTrailHint;
import com.yourname.radaraddon.munition.runtime.net.MunitionTrailPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Detached missile exhaust. Same AFTER_ENTITIES path as {@link MunitionDisplay}:
 * does not need the projectile entity or a loaded chunk.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class MissileFarTrail {
	private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("missileFarTrail", 65536);
	private static final Map<UUID, MissileFarTrailTrack> TRACKS = new HashMap<>();
	private static final double VIEW = 2000.0;
	private static ClientLevel world;
	private static long lastLog;

	private MissileFarTrail() {}

	public static void clear() {
		TRACKS.clear();
		world = null;
	}

	private static boolean ensureWorld() {
		ClientLevel now = Minecraft.getInstance().level;
		if (now != world) {
			clear();
			world = now;
		}
		return world != null;
	}

	public static void accept(MunitionTrailPacket packet) {
		if (!ensureWorld() || packet == null) {
			return;
		}
		if (!world.dimension().location().equals(packet.dimension())) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Vec3 cam = mc.gameRenderer == null ? Vec3.ZERO : mc.gameRenderer.getMainCamera().getPosition();
		int far = 0;
		int near = 0;
		for (MunitionTrailHint hint : packet.hints()) {
			if (hint == null || !hint.valid()) {
				continue;
			}
			double dist = cam.distanceTo(new Vec3(hint.x(), hint.y(), hint.z()));
			if (dist > VIEW) {
				continue;
			}
			MissileFarTrailTrack track = TRACKS.get(hint.id());
			if (track == null) {
				track = new MissileFarTrailTrack();
				track.id = hint.id();
				TRACKS.put(hint.id(), track);
			}
			track.push(hint.x(), hint.y(), hint.z(), hint.powered(), world.getGameTime());
			if (dist > 96.0) {
				far++;
			} else {
				near++;
			}
			puff(track, dist);
		}
		// #region agent log
		long now = System.currentTimeMillis();
		if ((far > 0 || near > 0) && now - lastLog >= 1500L) {
			lastLog = now;
			FoxGuideLog.emit("H5", "MissileFarTrail.accept", "tracks",
					"{\"n\":" + TRACKS.size() + ",\"far\":" + far + ",\"near\":" + near + "}");
		}
		// #endregion
	}

	private static void puff(MissileFarTrailTrack track, double dist) {
		if (world == null || !track.powered) {
			return;
		}
		if (!MissileSmokeBudget.tryReserve(world, world.getGameTime(), track.id,
				track.lastX(), track.lastY(), track.lastZ(), 2, MissileSmokeBudget.NEWSMOKE2_LIFETIME)) {
			return;
		}
		var rng = world.getRandom();
		world.addAlwaysVisibleParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(),
				true, track.lastX(), track.lastY(), track.lastZ(), 0, 0, 0);
		if (dist > 32.0 || (world.getGameTime() & 1L) == 0L) {
			world.addAlwaysVisibleParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),
					true, track.lastX(), track.lastY(), track.lastZ(),
					Mth.nextDouble(rng, -0.35, 0.35),
					Mth.nextDouble(rng, -0.35, 0.35),
					Mth.nextDouble(rng, -0.35, 0.35));
		}
	}

	@SubscribeEvent
	public static void onTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END || !ensureWorld()) {
			return;
		}
		if (Minecraft.getInstance().isPaused()) {
			return;
		}
		long now = world.getGameTime();
		Iterator<Map.Entry<UUID, MissileFarTrailTrack>> it = TRACKS.entrySet().iterator();
		while (it.hasNext()) {
			if (now - it.next().getValue().receivedTick > 40L) {
				it.remove();
			}
		}
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		clear();
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		if (event.getLevel() == world) {
			clear();
		}
	}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			return;
		}
		if (!ensureWorld() || TRACKS.isEmpty()) {
			return;
		}
		if (!MESH.tryEnter()) {
			return;
		}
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
			double view2 = VIEW * VIEW;
			for (MissileFarTrailTrack track : TRACKS.values()) {
				if (!track.powered || track.count < 2) {
					continue;
				}
				drawRibbon(buf, mat, track, cam, view2);
			}
			MESH.drawIfBuilding();
		} catch (Throwable ignored) {
			MESH.discardQuiet();
		} finally {
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			pose.popPose();
			MESH.exit();
		}
	}

	private static void drawRibbon(BufferBuilder buf, Matrix4f mat, MissileFarTrailTrack track,
			Vec3 cam, double view2) {
		int n = track.count;
		for (int age = 0; age < n - 1; age++) {
			int i0 = track.prev(age);
			int i1 = track.prev(age + 1);
			double ax = track.x[i0];
			double ay = track.y[i0];
			double az = track.z[i0];
			double bx = track.x[i1];
			double by = track.y[i1];
			double bz = track.z[i1];
			double mx = (ax + bx) * 0.5 - cam.x;
			double my = (ay + by) * 0.5 - cam.y;
			double mz = (az + bz) * 0.5 - cam.z;
			if (mx * mx + my * my + mz * mz > view2) {
				continue;
			}
			double dx = bx - ax;
			double dy = by - ay;
			double dz = bz - az;
			double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (len < 0.15) {
				continue;
			}
			double dist = Math.sqrt(mx * mx + my * my + mz * mz);
			float half = (float) Math.min(14.0, 1.1 + dist / 90.0);
			float fade = 1.0f - age / (float) n;
			float a = 0.08f + 0.28f * fade;
			float r = 0.78f;
			float g = 0.80f;
			float bl = 0.82f;
			if (age < 3) {
				r = 1.0f;
				g = 0.62f;
				bl = 0.28f;
				a = 0.42f;
			}
			crossRibbon(buf, mat, ax, ay, az, bx, by, bz, dx / len, dy / len, dz / len, half, r, g, bl, a);
		}
	}

	private static void crossRibbon(BufferBuilder buf, Matrix4f mat,
			double ax, double ay, double az, double bx, double by, double bz,
			double dx, double dy, double dz, float half,
			float r, float g, float bl, float al) {
		double ux = 0.0;
		double uy = 1.0;
		double uz = 0.0;
		double sx = uy * dz - uz * dy;
		double sy = uz * dx - ux * dz;
		double sz = ux * dy - uy * dx;
		double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
		if (sl < 1.0e-6) {
			sx = half;
			sy = 0.0;
			sz = 0.0;
		} else {
			double inv = half / sl;
			sx *= inv;
			sy *= inv;
			sz *= inv;
		}
		double vx = dy * sz - dz * sy;
		double vy = dz * sx - dx * sz;
		double vz = dx * sy - dy * sx;
		double vl = Math.sqrt(vx * vx + vy * vy + vz * vz);
		if (vl < 1.0e-6) {
			vx = 0.0;
			vy = half;
			vz = 0.0;
		} else {
			double inv = half / vl;
			vx *= inv;
			vy *= inv;
			vz *= inv;
		}
		quad(buf, mat, ax - sx, ay - sy, az - sz, ax + sx, ay + sy, az + sz,
				bx + sx, by + sy, bz + sz, bx - sx, by - sy, bz - sz, r, g, bl, al);
		quad(buf, mat, ax - vx, ay - vy, az - vz, ax + vx, ay + vy, az + vz,
				bx + vx, by + vy, bz + vz, bx - vx, by - vy, bz - vz, r, g, bl, al);
	}

	private static void quad(BufferBuilder buf, Matrix4f m,
			double x0, double y0, double z0, double x1, double y1, double z1,
			double x2, double y2, double z2, double x3, double y3, double z3,
			float r, float g, float b, float a) {
		buf.vertex(m, (float) x0, (float) y0, (float) z0).color(r, g, b, a).endVertex();
		buf.vertex(m, (float) x1, (float) y1, (float) z1).color(r, g, b, a).endVertex();
		buf.vertex(m, (float) x2, (float) y2, (float) z2).color(r, g, b, a).endVertex();
		buf.vertex(m, (float) x3, (float) y3, (float) z3).color(r, g, b, a).endVertex();
	}
}
