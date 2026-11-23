package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.perf.GpuProbe;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * VAPOR-1 entry point (card §3.4): client tick picks the nearest candidate ships, scans their wings, judges them; the world
 * render stage (AFTER_PARTICLES, own buffer, never in the shadow pass) draws the preview and the debug layer. Cleared on logout
 * and level change. Pure client, no packets.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class VaporClient {
	static final Map<Long, WingScanEntry> SCANS = new HashMap<>();
	static final Map<Long, VaporAircraft> AIRCRAFT = new HashMap<>();
	private static final List<VaporCandidate> CANDIDATES = new ArrayList<>();
	private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("vapor", 65536);
	private static final ImmediateMeshGuard DEBUG_MESH = new ImmediateMeshGuard("vaporDebug", 65536);
	private static final double DEBUG_RANGE = 192, DT = .05;
	static boolean debug;
	/** A ship {@code /radar_vapor here} asked about: always scanned, even standing still. */
	static long pinned;
	private static ClientLevel world;

	private VaporClient() {}

	@SubscribeEvent
	public static void tick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (!VaporConfig.enabled()) {
			if (!SCANS.isEmpty() || !AIRCRAFT.isEmpty()) clear();
			return;
		}
		if (mc.level != world) {
			clear();
			world = mc.level;
		}
		if (world == null || mc.isPaused() || !VsPhysics.isLiveLevel(world)) return;
		long now = world.getGameTime();
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		double speedOn = VaporConfig.speedOn();
		CANDIDATES.clear();
		for (Object ship : VsPhysics.allShips(world)) {
			long id = VsPhysics.shipId(ship);
			Vec3 pos = VsPhysics.worldPos(ship);
			if (id == 0 || pos == null) continue;
			Vec3 v = VsPhysics.linearVelocity(ship);
			double speed = v.length(), d2 = pos.distanceToSqr(cam);
			boolean keep = speed >= .5 * speedOn || id == pinned || (debug && d2 < DEBUG_RANGE * DEBUG_RANGE)
					|| AIRCRAFT.containsKey(id);
			if (keep) CANDIDATES.add(new VaporCandidate(ship, id, pos, v, speed, d2));
		}
		CANDIDATES.sort(VaporCandidate.NEAREST);
		int max = VaporConfig.maxAircraft();
		for (int i = 0; i < CANDIDATES.size(); i++) {
			VaporCandidate c = CANDIDATES.get(i);
			if (i >= max && c.id() != pinned) continue;
			WingScanEntry scan = SCANS.computeIfAbsent(c.id(), WingScanEntry::new);
			WingScan.track(c.ship(), scan, now);
			if (scan.geometry == null || scan.geometry.isEmpty()) continue;
			VaporAircraft a = AIRCRAFT.computeIfAbsent(c.id(), VaporAircraft::new);
			judge(a, c, scan, now, speedOn);
		}
		WingScan.work(world, SCANS.values(), now);
		Iterator<VaporAircraft> it = AIRCRAFT.values().iterator();
		while (it.hasNext()) {
			VaporAircraft a = it.next();
			if (a.seenTick != now) {
				// Dropped from the nearest set or gone: let the effect decay, forget it once nothing is left.
				VaporCondition.step(a.state, 1, 0, a.state.clearance, a.state.heightAboveSea, a.overworld, speedOn, VaporConfig.altitudeFade(), DT);
				a.active = false;
				for (VaporTrail t : a.trails) t.prune(now);
				if (!a.visible() || now - a.seenTick > 200) it.remove();
			}
		}
		SCANS.values().removeIf(s -> now - s.seenTick > 400);
	}

	private static void judge(VaporAircraft a, VaporCandidate c, WingScanEntry scan, long now, double speedOn) {
		a.ship = c.ship();
		a.scan = scan;
		a.seenTick = now;
		a.active = true;
		WingGeometry g = scan.geometry;
		Quaterniond rot = VsPhysics.rotation(c.ship());
		Vector3d up = rot.transform(unit(g.normalAxis)), chord = rot.transform(unit(g.chordAxis));
		Vec3 v = c.velocity(), w = VsPhysics.angularVelocity(c.ship());
		double along = v.x * chord.x + v.y * chord.y + v.z * chord.z;
		if (Math.abs(along) > 1) a.nose = along > 0 ? 1 : -1;
		// Card §7: a short, wide aircraft has its chord judged on the wrong axis; flying sideways for 2 s says so.
		Vector3d spanDir = rot.transform(unit(g.spanAxis));
		double sideways = Math.abs(v.x * spanDir.x + v.y * spanDir.y + v.z * spanDir.z);
		a.spanwiseTicks = c.speed() >= .5 * speedOn && sideways > Math.abs(along) ? a.spanwiseTicks + 1 : 0;
		if (a.spanwiseTicks >= 40 && !scan.swapPending) {
			scan.swapPending = true;
			a.spanwiseTicks = 0;
			WingScan.LOG.info("[VAPOR] ship {} flies along its span axis {}: re-extracting with chord and span exchanged", a.id, WingScan.axis(g.spanAxis));
		}
		a.ux = up.x; a.uy = up.y; a.uz = up.z;
		a.wx = w.x; a.wy = w.y; a.wz = w.z;
		double n = VaporCondition.loadFactor(v.x, v.y, v.z, w.x, w.y, w.z, up.x, up.y, up.z, VaporCondition.G);
		if (now - a.altitudeTick >= 10) {
			a.altitudeTick = now;
			VaporAltitude.sample(world, c.pos().x, c.pos().y, c.pos().z, a);
		}
		VaporCondition.step(a.state, n, c.speed(), a.state.clearance, a.state.heightAboveSea, a.overworld, speedOn,
				VaporConfig.altitudeFade(), DT);
		float[] p = new float[3];
		for (WingPanel panel : g.panels) {
			if (panel == null) continue;
			VaporTrail t = a.trails[panel.side];
			t.prune(now);
			if (a.state.tip <= .02) continue;
			g.local(panel.tip.top, panel.tip.chord(a.nose), panel.tip.span, p);
			Vec3 world = VsPhysics.pointToWorld(c.ship(), new Vec3(scan.minX + p[0], scan.minY + p[1], scan.minZ + p[2]), false);
			if (world == null) continue;
			float tip = (float) a.state.tip;
			t.push(world.x, world.y, world.z, now, (float) (.6 + (2.5 - .6) * tip), tip);
		}
	}

	static Vector3d unit(int axis) {
		return new Vector3d(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
	}

	@SubscribeEvent
	public static void render(RenderLevelStageEvent e) {
		if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || world == null || AIRCRAFT.isEmpty() && !debug) return;
		if (!VaporConfig.enabled() || ShaderPipelineCompat.shadowPass() || GpuProbe.off(GpuProbe.AB_VAPOR)) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != world) return;
		Vec3 cam = e.getCamera().getPosition();
		float partial = e.getPartialTick();
		double now = world.getGameTime() + partial;
		Matrix4f mat = e.getPoseStack().last().pose();
		boolean pack = ShaderPipelineCompat.packInUse();
		float gain = (float) VaporConfig.intensity();
		if (!AIRCRAFT.isEmpty() && MESH.tryEnter()) {
			try {
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				RenderSystem.enableDepthTest();
				RenderSystem.depthMask(false);
				RenderSystem.disableCull();
				RenderSystem.setShader(GameRenderer::getPositionColorShader);
				RenderSystem.setShaderColor(1, 1, 1, 1);
				var out = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
				VaporPreviewMesh mesh = VaporPreviewMesh.begin(out, mat, cam, pack);
				for (VaporAircraft a : AIRCRAFT.values()) {
					if (!a.visible() || a.scan == null || a.scan.geometry == null || a.scan.geometry.isEmpty()) continue;
					mesh.light(light(a, partial));
					boolean framed = a.active && (a.state.sheet > .005 || a.state.tip > .02) && mesh.frame(a.ship, a.scan);
					if (framed && a.state.sheet > .005) mesh.sheet(a.scan.geometry, a.nose, (float) a.state.sheet * gain);
					boolean head = framed && a.state.tip > .02;
					for (WingPanel panel : a.scan.geometry.panels) {
						if (panel != null) mesh.trail(a.trails[panel.side], head ? panel : null, a.scan.geometry, a.nose, now, gain);
					}
				}
				MESH.drawIfBuilding();
			} finally {
				RenderSystem.depthMask(true);
				RenderSystem.enableCull();
				RenderSystem.disableBlend();
				MESH.exit();
			}
		}
		if (debug && DEBUG_MESH.tryEnter()) {
			try {
				RenderSystem.enableDepthTest();
				RenderSystem.setShader(GameRenderer::getPositionColorShader);
				RenderSystem.lineWidth(2f);
				var out = DEBUG_MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
				VaporPreviewMesh mesh = VaporPreviewMesh.begin(out, mat, cam, false);
				for (Object ship : VsPhysics.allShips(world)) {
					WingScanEntry s = SCANS.get(VsPhysics.shipId(ship));
					if (s == null || s.geometry == null || s.geometry.isEmpty() || !mesh.frame(ship, s)) continue;
					VaporAircraft a = AIRCRAFT.get(s.id);
					mesh.debug(s.geometry, a == null ? 1 : a.nose);
				}
				DEBUG_MESH.drawIfBuilding();
			} finally {
				RenderSystem.lineWidth(1f);
				DEBUG_MESH.exit();
			}
		}
	}

	/** Brightness 0..1 of the air the aircraft is in: block light, or sky light dimmed by the time of day and weather. */
	private static float light(VaporAircraft a, float partial) {
		Vec3 p = a.ship == null ? null : VsPhysics.worldPos(a.ship);
		if (p == null) return 1f;
		int packed = LevelRenderer.getLightColor(world, BlockPos.containing(p));
		float block = LightTexture.block(packed) / 15f, sky = LightTexture.sky(packed) / 15f * world.getSkyDarken(partial);
		return Math.max(.12f, Math.max(block, sky));
	}

	@SubscribeEvent
	public static void hud(RenderGuiEvent.Post e) {
		if (!debug || world == null || !VaporConfig.enabled()) return;
		VaporAircraft a = focus();
		String line;
		if (a == null || a.scan == null || a.scan.geometry == null) {
			line = "[VAPOR] 无飞机";
		} else {
			VaporState s = a.state;
			line = String.format(Locale.ROOT, "V %.1f  n %.2f  离地 %s  雾幕 %.2f  翼尖 %.2f  翼面格 %d  扫描 %.2fms/%dt",
					s.speed, s.n, Double.isInfinite(s.clearance) ? "∞" : String.format(Locale.ROOT, "%.1f", s.clearance), s.sheet, s.tip,
					a.scan.geometry.totalArea(), a.scan.lastScanMs, a.scan.lastScanTicks);
		}
		e.getGuiGraphics().drawString(Minecraft.getInstance().font, line, 4, 4, 0xFFFFFF, true);
	}

	/** The aircraft the player rides or was asked about, else the nearest judged one. */
	static VaporAircraft focus() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			Object riding = VsPhysics.entityShip(mc.player);
			VaporAircraft a = riding == null ? null : AIRCRAFT.get(VsPhysics.shipId(riding));
			if (a != null) return a;
		}
		VaporAircraft p = AIRCRAFT.get(pinned);
		if (p != null) return p;
		VaporAircraft best = null;
		double bestD = Double.MAX_VALUE;
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		for (VaporAircraft a : AIRCRAFT.values()) {
			Vec3 pos = a.ship == null ? null : VsPhysics.worldPos(a.ship);
			if (pos == null) continue;
			double d = pos.distanceToSqr(cam);
			if (d < bestD) { bestD = d; best = a; }
		}
		return best;
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { clear(); }

	@SubscribeEvent
	public static void unload(LevelEvent.Unload e) {
		if (e.getLevel() == world) clear();
	}

	static void clear() {
		SCANS.clear();
		AIRCRAFT.clear();
		CANDIDATES.clear();
		pinned = 0;
		world = null;
	}
}
