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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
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
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * VAPOR-1 entry point (card §3.4): client tick picks the nearest candidate ships, groups touching ships that move together into
 * one aircraft with the Create contraptions riding them (VAPOR-1b), scans every part's wings and judges each aircraft; the world
 * render stage (AFTER_PARTICLES, own buffer, never in the shadow pass) draws the preview and the debug layer. Cleared on logout
 * and level change. Pure client, no packets.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class VaporClient {
	static final Map<Long, WingScanEntry> SCANS = new HashMap<>();
	static final Map<Long, VaporPart> PARTS = new HashMap<>();
	static final Map<Long, VaporAircraft> AIRCRAFT = new HashMap<>();
	private static final List<VaporCandidate> CANDIDATES = new ArrayList<>();
	private static final List<Entity> ENTITIES = new ArrayList<>();
	private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("vapor", 65536);
	private static final ImmediateMeshGuard CLOUD_MESH = ImmediateMeshGuard.worldColor("vaporCloud", 262144);
	private static final VaporCloudGlState CLOUD_GL = new VaporCloudGlState();
	private static final List<VaporAircraft> CLOUDS = new ArrayList<>();
	private static final ImmediateMeshGuard DEBUG_MESH = new ImmediateMeshGuard("vaporDebug", 65536);
	private static final double DEBUG_RANGE = 192, DT = .05, JOIN = 1.5;
	/** VAPOR-3D: ticks between aero jobs per aircraft; tip-vortex point life (s; the physics ends the tube sooner). */
	private static final int AERO_TICKS = 4;
	private static final float TUBE_LIFE = 4f;
	/** VAPOR-3D review 3D-2: iso-shell triangles drawn per frame, all aircraft together. */
	private static final int TRIANGLE_BUDGET = 60_000;
	/** Continuous volume: independent cap. Default 12 aircraft retain 20k each; unlike puffs, empty cells emit no geometry. */
	private static final int CLOUD_TRIANGLE_BUDGET = 240_000;
	/** VAPOR-2 distances (blocks): full sheet and puffs, one-layer sheet, tip vortices. */
	private static final double NEAR = 160, SHEET_RANGE = 600, TIP_RANGE = 1500;
	/** VAPOR-2: sheet opacity seen from inside the aircraft. */
	private static final float COCKPIT = .35f;
	private static final net.minecraft.resources.ResourceLocation NOISE = new net.minecraft.resources.ResourceLocation(RadarAddonMod.MOD_ID, "textures/misc/vapor_noise.png"),
			PUFF = new net.minecraft.resources.ResourceLocation(RadarAddonMod.MOD_ID, "textures/misc/vapor_puff.png");
	private static final int MAX_CANDIDATES = 64;
	private static final double[] RF = new double[12], P = new double[3];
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
			if (!SCANS.isEmpty() || !AIRCRAFT.isEmpty() || !PARTS.isEmpty()) clear();
			return;
		}
		if (mc.level != world) {
			clear();
			world = mc.level;
		}
		if (world == null || mc.isPaused() || !VsPhysics.isLiveLevel(world)) return;
		long now = world.getGameTime();
		for (VaporAircraft a : AIRCRAFT.values()) a.previousVis = a.vis;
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
					|| AIRCRAFT.containsKey(id) || PARTS.containsKey(id);
			if (keep) CANDIDATES.add(new VaporCandidate(ship, id, pos, v, speed, d2));
		}
		CANDIDATES.sort(VaporCandidate.NEAREST);
		while (CANDIDATES.size() > MAX_CANDIDATES) CANDIDATES.remove(CANDIDATES.size() - 1);
		int n = CANDIDATES.size();
		AABB[] box = new AABB[n];
		for (int i = 0; i < n; i++) {
			VaporCandidate c = CANDIDATES.get(i);
			WingScanEntry scan = SCANS.computeIfAbsent(c.id(), WingScanEntry::new);
			WingScan.track(c.ship(), scan, now);
			VaporPart part = PARTS.computeIfAbsent(c.id(), VaporPart::new);
			part.ship = c.ship();
			part.contraption = null;
			part.scan = scan;
			part.seenTick = now;
			AABB b = VsPhysics.worldBounds(c.ship());
			box[i] = b == null ? null : b.inflate(JOIN);
		}
		// VAPOR-1b: touching ships with about the same velocity are one aircraft (the client has no constraint data).
		int[] root = new int[n];
		for (int i = 0; i < n; i++) root[i] = i;
		for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
			if (box[i] == null || box[j] == null || !box[i].intersects(box[j])) continue;
			VaporCandidate a = CANDIDATES.get(i), b = CANDIDATES.get(j);
			double tolerance = Math.max(5, .2 * Math.max(a.speed(), b.speed()));
			if (a.velocity().distanceTo(b.velocity()) >= tolerance) continue;
			root[find(root, i)] = find(root, j);
		}
		int max = VaporConfig.maxAircraft(), judged = 0;
		boolean[] done = new boolean[n];
		for (int i = 0; i < n; i++) {
			int r = find(root, i);
			if (done[r]) continue;
			done[r] = true;
			boolean wanted = judged < max;
			for (int j = 0; j < n && !wanted; j++) if (find(root, j) == r && CANDIDATES.get(j).id() == pinned) wanted = true;
			if (!wanted) continue;
			VaporCandidate mainC = null;
			double mainSize = -1;
			List<VaporPart> parts = new ArrayList<>();
			for (int j = 0; j < n; j++) {
				if (find(root, j) != r) continue;
				VaporCandidate c = CANDIDATES.get(j);
				VaporPart p = PARTS.get(c.id());
				parts.add(p);
				double size = p.scan.lastBlocks > 0 ? p.scan.lastBlocks : box[j] == null ? 0 : box[j].getXsize() * box[j].getYsize() * box[j].getZsize() * 1e-6;
				// Review 1b: the main ship sticks while it stays in the group (an aircraft is keyed by it).
				if (AIRCRAFT.containsKey(c.id())) size += 1e9;
				if (size > mainSize) { mainSize = size; mainC = c; }
			}
			if (VaporFrames.createLoaded()) contraptions(parts, now);
			VaporAircraft a = AIRCRAFT.get(mainC.id());
			VaporAircraft fresh = a != null ? a : new VaporAircraft(mainC.id());
			fresh.parts.clear();
			fresh.parts.addAll(parts);
			fresh.main = PARTS.get(mainC.id());
			if (!arrange(fresh)) continue;
			if (a == null) {
				fresh.slot = freeSlot();
				AIRCRAFT.put(fresh.id, fresh);
			}
			judged++;
			judge(fresh, mainC, now, speedOn);
		}
		WingScan.work(world, SCANS.values(), now);
		VaporPuffs.prune(now - 1);
		Iterator<VaporAircraft> it = AIRCRAFT.values().iterator();
		while (it.hasNext()) {
			VaporAircraft a = it.next();
			if (a.seenTick != now) {
				// Dropped from the nearest set or gone: let the effect decay, forget it once nothing is left.
				VaporCondition.step(a.state, 1, 0, a.state.clearance, a.state.heightAboveSea, a.overworld, speedOn, VaporConfig.altitudeFade(), DT);
				a.active = false;
				a.vis = VaporCondition.smooth(a.vis, 0, DT);
				a.cloud.fadeOut(now - 1.0);
				for (VaporTrail t : a.trails) t.prune(now);
				if (!a.visible() || now - a.seenTick > 200) {
					VaporVolume.release(a.id); // review 3D-4
					VaporSlices.release(a.id);
					if (a.pending != null) a.pending.cancel(false);
					VaporPuffs.drop(a.slot);
					a.cloud.clear();
					it.remove();
				}
			}
		}
		PARTS.values().removeIf(p -> now - p.seenTick > 400);
		SCANS.values().removeIf(s -> now - s.seenTick > 400);
	}

	private static int freeSlot() {
		boolean[] used = new boolean[VaporPuffs.SLOTS];
		for (VaporAircraft a : AIRCRAFT.values()) if (a.slot >= 0) used[a.slot] = true;
		for (int s = 0; s < used.length; s++) if (!used[s]) return s;
		return -1;
	}

	private static int find(int[] root, int i) {
		while (root[i] != i) {
			root[i] = root[root[i]];
			i = root[i];
		}
		return i;
	}

	/**
	 * VAPOR-1b: adds the Create contraptions riding the aircraft's ships as parts, scanning them (block map, at once). Looked for
	 * in each ship's shipyard bounds (carried by the ship's transform) and in its world bounds (already in world coordinates).
	 */
	private static void contraptions(List<VaporPart> parts, long now) {
		int ships = parts.size();
		for (int i = 0; i < ships; i++) {
			VaporPart shipPart = parts.get(i);
			for (int pass = 0; pass < 2; pass++) {
				ENTITIES.clear();
				if (pass == 0) VaporContraptions.collect(world, shipPart.scan, ENTITIES);
				else {
					AABB b = VsPhysics.worldBounds(shipPart.ship);
					if (b != null) VaporContraptions.collect(world, b.inflate(2), ENTITIES);
				}
				for (Entity e : ENTITIES) {
					long key = -((long) e.getId() + 1);
					VaporPart p = PARTS.computeIfAbsent(key, VaporPart::new);
					if (p.seenTick == now) continue;
					WingScanEntry scan = SCANS.computeIfAbsent(key, WingScanEntry::new);
					VaporContraptions.track(e, scan, now);
					p.ship = pass == 0 ? shipPart.ship : null;
					p.contraption = e;
					p.scan = scan;
					p.seenTick = now;
					if (scan.geometry != null) parts.add(p);
				}
			}
		}
	}

	/**
	 * Picks each part's drawing geometry and the aircraft's axes. One part: its own extraction, exactly as VAPOR-1. Several
	 * (VAPOR-1b): up = the normal of the part with most wing cells; chord = the main ship's longer remaining extent; each part
	 * re-extracted with those axes, the main split at its own middle, every other part one side (its tip outwards). False when
	 * no part has wings yet.
	 */
	static boolean arrange(VaporAircraft a) {
		// Tick time can repeat while paused. Invalidate the old heads before any
		// early return, independently of the seenTick decay check. World-space
		// history stays attached to the aircraft and fades on its own clock.
		a.active = false;
		a.tipPart[0] = a.tipPart[1] = null;
		a.tipPanel[0] = a.tipPanel[1] = null;
		for (VaporPart p : a.parts) p.frameOk = VaporFrames.frame(p, false, 1f, p.frame);
		VaporPart main = a.main;
		if (main == null || !main.frameOk) return false;
		WingScanEntry ms = main.scan;
		VaporPart.apply(main.frame, ms.sx * .5, ms.sy * .5, ms.sz * .5, a.centre);
		if (a.parts.size() == 1) {
			WingGeometry g = ms.geometry;
			main.geometry = g;
			main.madeVersion = -1;
			if (g == null || g.isEmpty()) return false;
			unit(main.frame, g.normalAxis, a.up);
			unit(main.frame, g.chordAxis, a.chord);
			unit(main.frame, g.spanAxis, a.span);
			return true;
		}
		VaporPart ref = null;
		int refAxis = -1;
		float best = 0;
		for (VaporPart p : a.parts) {
			WingGeometry g = p.scan.geometry;
			if (g == null || !p.frameOk) continue;
			for (int ax = 0; ax < 3; ax++) {
				float score = g.wingCells[ax] * (ax == 1 ? WingExtract.Y_PREFERENCE : 1f);
				if (score > best) { best = score; ref = p; refAxis = ax; }
			}
		}
		if (ref == null || best < WingExtract.MIN_PANEL_CELLS) return false;
		unit(ref.frame, refAxis, a.up);
		int mn = nearest(main.frame, a.up, -1);
		int mc;
		WingGeometry mg = ms.geometry;
		if (mg != null && !mg.isEmpty() && mg.normalAxis == mn) {
			mc = mg.chordAxis;
		} else {
			int p = (mn + 1) % 3, q = (mn + 2) % 3;
			int[] size = {ms.sx, ms.sy, ms.sz};
			mc = (size[p] >= size[q]) != a.swapped ? p : q;
		}
		unit(main.frame, mc, a.chord);
		double d = dot(a.chord, a.up);
		for (int k = 0; k < 3; k++) a.chord[k] -= a.up[k] * d;
		normalise(a.chord);
		a.span[0] = a.up[1] * a.chord[2] - a.up[2] * a.chord[1];
		a.span[1] = a.up[2] * a.chord[0] - a.up[0] * a.chord[2];
		a.span[2] = a.up[0] * a.chord[1] - a.up[1] * a.chord[0];
		boolean any = false;
		double[] axis = new double[3], c = new double[3];
		for (VaporPart p : a.parts) {
			WingScanEntry s = p.scan;
			if (!p.frameOk || s.lastGrid == null) { p.geometry = null; continue; }
			int pn = nearest(p.frame, a.up, -1);
			unit(p.frame, pn, axis);
			if (dot(axis, a.up) < 0) { p.geometry = null; continue; } // built upside down relative to the aircraft: not handled
			int pc = nearest(p.frame, a.chord, pn), ps = 3 - pn - pc;
			int tipward = 0;
			if (p != main) {
				VaporPart.apply(p.frame, s.sx * .5, s.sy * .5, s.sz * .5, c);
				double side = (c[0] - a.centre[0]) * a.span[0] + (c[1] - a.centre[1]) * a.span[1] + (c[2] - a.centre[2]) * a.span[2];
				unit(p.frame, ps, axis);
				int outward = (side >= 0 ? 1 : -1) * (dot(axis, a.span) >= 0 ? 1 : -1);
				// Review 1b: a part across the centreline (a whole wing on one ship, an all-moving tailplane) is split at its own
				// middle. Hysteresis: centred below 1/4 of its span length, one-sided above 1/3, else as last tick.
				tipward = WingExtract.tipward(side, ps == 0 ? s.sx : ps == 1 ? s.sy : s.sz, outward, p.madeTipward);
			}
			if (p.madeVersion != s.version || p.madeNormal != pn || p.madeChord != pc || p.madeTipward != tipward) {
				p.geometry = WingExtract.extractPart(s.lastGrid, pn, pc, tipward);
				p.madeVersion = s.version;
				p.madeNormal = pn;
				p.madeChord = pc;
				p.madeTipward = tipward;
			}
		}
		// Tailplanes and canards are not done (card §3.6): with several parts nothing else drops them, so a panel under a third
		// of the largest one in the aircraft is left out.
		int largest = 0;
		for (VaporPart p : a.parts) if (p.geometry != null) for (WingPanel w : p.geometry.panels) if (w != null) largest = Math.max(largest, w.area());
		for (VaporPart p : a.parts) {
			WingGeometry g = p.geometry;
			if (g == null || g.isEmpty()) continue;
			WingPanel[] kept = g.panels.clone();
			boolean cut = false;
			for (int k = 0; k < 2; k++) if (kept[k] != null && kept[k].area() * 3 < largest) { kept[k] = null; cut = true; }
			if (cut) p.geometry = new WingGeometry(g.normalAxis, g.chordAxis, g.spanAxis, g.size, g.wingCells, kept);
			if (!p.geometry.isEmpty()) any = true;
		}
		return any;
	}

	/** Local axis of frame {@code f} closest (by |cos|) to world direction {@code dir}, skipping {@code except}. */
	private static int nearest(double[] f, double[] dir, int except) {
		int best = -1;
		double bestDot = -1;
		double[] u = new double[3];
		for (int a = 0; a < 3; a++) {
			if (a == except) continue;
			unit(f, a, u);
			double d = Math.abs(dot(u, dir));
			if (d > bestDot) { bestDot = d; best = a; }
		}
		return best;
	}

	private static void unit(double[] f, int a, double[] out) {
		for (int k = 0; k < 3; k++) out[k] = VaporPart.axis(f, a, k);
		normalise(out);
	}

	private static void normalise(double[] v) {
		double l = Math.sqrt(dot(v, v));
		if (l > 1e-9) for (int k = 0; k < 3; k++) v[k] /= l;
	}

	private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

	private static void judge(VaporAircraft a, VaporCandidate c, long now, double speedOn) {
		a.seenTick = now;
		a.active = true;
		Vec3 v = c.velocity(), w = VsPhysics.angularVelocity(c.ship());
		double along = v.x * a.chord[0] + v.y * a.chord[1] + v.z * a.chord[2];
		if (Math.abs(along) > 1) a.nose = along > 0 ? 1 : -1;
		// Card §7: a short, wide aircraft has its chord judged on the wrong axis; flying sideways for 2 s says so.
		double sideways = Math.abs(v.x * a.span[0] + v.y * a.span[1] + v.z * a.span[2]);
		a.spanwiseTicks = c.speed() >= .5 * speedOn && sideways > Math.abs(along) ? a.spanwiseTicks + 1 : 0;
		if (a.spanwiseTicks >= 40) {
			a.spanwiseTicks = 0;
			if (a.parts.size() == 1) a.main.scan.swapPending = true;
			else a.swapped = !a.swapped;
			WingScan.LOG.info("[VAPOR] aircraft {} flies along its span: re-extracting with chord and span exchanged", a.id);
		}
		a.wx = w.x; a.wy = w.y; a.wz = w.z;
		double n = VaporCondition.loadFactor(v.x, v.y, v.z, w.x, w.y, w.z, a.up[0], a.up[1], a.up[2], VaporCondition.G);
		if (now - a.altitudeTick >= 10) {
			a.altitudeTick = now;
			VaporAltitude.sample(world, c.pos().x, c.pos().y, c.pos().z, a);
		}
		VaporCondition.step(a.state, n, c.speed(), a.state.clearance, a.state.heightAboveSea, a.overworld, speedOn,
				VaporConfig.altitudeFade(), DT);
		boolean model = mode() != MODE_FLAT;
		if (model) {
			// VAPOR-3D: the aero model decides shape and onset; speed gate, altitude and "airborne" only scale visibility
			double airborne = a.overworld && a.state.clearance >= VaporCondition.MIN_CLEARANCE ? 1 : 0;
			double target = airborne * VaporCondition.speedGate(c.speed(), speedOn) * VaporCondition.altitudeFactor(a.state.heightAboveSea, VaporConfig.altitudeFade());
			a.vis = VaporCondition.smooth(a.vis, target, DT);
			a.nSmooth = VaporCondition.smooth(a.nSmooth, n, DT);
		}
		double[] axis = new double[3];
		for (VaporPart p : a.parts) {
			if (p.geometry == null || p.geometry.isEmpty()) continue;
			unit(p.frame, p.geometry.chordAxis, axis);
			p.nose = dot(axis, a.chord) >= 0 ? a.nose : -a.nose;
		}
		double[] far = {-1, -1};
		double[][] tipAt = new double[2][3];
		float[] local = new float[3];
		boolean single = a.parts.size() == 1;
		for (VaporPart p : a.parts) {
			WingGeometry g = p.geometry;
			if (g == null || g.isEmpty() || !p.frameOk) continue;
			for (WingPanel panel : g.panels) {
				if (panel == null) continue;
				g.local(panel.tip.top, panel.tip.chord(p.nose), panel.tip.span, local);
				VaporPart.apply(p.frame, local[0], local[1], local[2], P);
				double d = (P[0] - a.centre[0]) * a.span[0] + (P[1] - a.centre[1]) * a.span[1] + (P[2] - a.centre[2]) * a.span[2];
				int side = single ? panel.side : d < 0 ? 0 : 1;
				if (Math.abs(d) <= far[side]) continue;
				far[side] = Math.abs(d);
				a.tipPart[side] = p;
				a.tipPanel[side] = panel;
				System.arraycopy(P, 0, tipAt[side], 0, 3);
			}
		}
		if (model) {
			aero(a, c, now);
			VaporAeroResult r = a.aero;
			if (mode() == MODE_PARTICLES) {
				// sheet: puffs; tips: the VAPOR-2 ribbon below (user 11-24 preferred it to puff ropes)
				puffs(a, now);
			} else if (mode() != MODE_PUFFS) for (int side = 0; side < 2; side++) {
				VaporTrail t = a.trails[side];
				t.prune(now);
				if (r == null || a.tipPart[side] == null || a.vis <= .02) continue;
				double gamma = side == 0 ? r.field.tipGammaLeft : r.field.tipGammaRight;
				double core = VaporAero.tipCore(Math.max(1, (r.field.nz - 1) * r.field.h - 2) * .5);
				if (VaporAero.tubeRadius(gamma, core, 0) <= 0) continue;
				t.push(tipAt[side][0], tipAt[side][1], tipAt[side][2], now, TUBE_LIFE, (float) a.vis, (float) gamma, (float) core);
			}
			if (mode() != MODE_PUFFS && mode() != MODE_PARTICLES) return;
		}
		float tip = (float) a.state.tip;
		for (int side = 0; side < 2; side++) {
			VaporTrail t = a.trails[side];
			t.prune(now);
			if (tip <= .02 || a.tipPart[side] == null) continue;
			t.push(tipAt[side][0], tipAt[side][1], tipAt[side][2], now, (float) (.6 + (2.5 - .6) * tip), tip);
		}
	}

	/**
	 * VAPOR-3D: swaps in a finished aero job and, every {@link #AERO_TICKS} while there is anything to show, sends a new one: the
	 * wing strips of every part, in the aero frame (x = chord to the nose, y = up, z = x × y) laid in the main part's local
	 * coordinates. Main thread builds the pure snapshot; the worker does the rest.
	 */
	private static void aero(VaporAircraft a, VaporCandidate c, long now) {
		if (a.pending != null && a.pending.isDone()) {
			try {
				a.aero = a.pending.get();
				a.cloud.accept(a.aero, now - 1.0);
				aeroMillis += a.aero.millis;
				aeroJobs++;
			} catch (Exception ex) {
				WingScan.LOG.warn("[VAPOR] aero job failed for aircraft {}", a.id, ex);
			}
			a.pending = null;
		}
		if (a.vis <= .01 || a.nSmooth < 1.2) a.cloud.fadeOut(now - 1.0);
		if (a.pending != null || now - a.aeroTick < AERO_TICKS || a.vis <= .01 || a.nSmooth < 1.2) return;
		VaporPart main = a.main;
		if (main == null || !main.frameOk) return;
		double[] ex = toLocalDir(main.frame, a.chord[0] * a.nose, a.chord[1] * a.nose, a.chord[2] * a.nose);
		double[] ey = toLocalDir(main.frame, a.up[0], a.up[1], a.up[2]);
		double[] ez = {ex[1] * ey[2] - ex[2] * ey[1], ex[2] * ey[0] - ex[0] * ey[2], ex[0] * ey[1] - ex[1] * ey[0]};
		int count = 0;
		for (VaporPart p : a.parts) if (p.geometry != null && !p.geometry.isEmpty() && p.frameOk)
			for (WingPanel w : p.geometry.panels) if (w != null) count += w.strips.length;
		if (count == 0) return;
		VaporWing wing = new VaporWing(count);
		float[] l = new float[3];
		double[] lead = new double[3], trail = new double[3], tmp = new double[3];
		int i = 0;
		for (VaporPart p : a.parts) {
			WingGeometry g = p.geometry;
			if (g == null || g.isEmpty() || !p.frameOk) continue;
			for (WingPanel w : g.panels) {
				if (w == null) continue;
				for (WingStrip st : w.strips) {
					g.local(st.topLeading(p.nose), st.leading(p.nose), st.span, l);
					VaporPart.apply(p.frame, l[0], l[1], l[2], tmp);
					aeroPoint(main.frame, tmp, ex, ey, ez, lead);
					g.local(st.topTrailing(p.nose), st.trailing(p.nose), st.span, l);
					VaporPart.apply(p.frame, l[0], l[1], l[2], tmp);
					double d = (tmp[0] - a.centre[0]) * a.span[0] + (tmp[1] - a.centre[1]) * a.span[1] + (tmp[2] - a.centre[2]) * a.span[2];
					aeroPoint(main.frame, tmp, ex, ey, ez, trail);
					wing.set(i++, (lead[2] + trail[2]) * .5, .5, Math.max(lead[0], trail[0]), Math.min(lead[0], trail[0]),
							Math.max(lead[1], trail[1]), d < 0 ? 0 : 1);
				}
			}
		}
		a.aeroTick = now;
		a.pending = VaporAeroWorker.submit(new VaporAeroJob(wing, c.speed(), a.nSmooth, ex, ey, ez, main.key, main.scan.version, mode() == MODE_MESH));
	}

	/**
	 * VAPOR-P emission for one aircraft this tick: sheet puffs from the condensation cells, laid between last tick's pose and this
	 * tick's (birth time spread over the tick) so a fast aircraft leaves no gaps. The tips are not puffs: user 11-24 compared the
	 * stretched-puff ropes with the VAPOR-2 ribbon (thin at the tip, widening and fading, soft edges) and chose the ribbon.
	 */
	private static void puffs(VaporAircraft a, long now) {
		VaporAeroResult r = current(a);
		VaporPart main = a.main;
		java.util.Random rng = VaporPuffs.rng();
		float lit = light(a, 0);
		if (r != null && a.vis > .01 && main.frameOk && a.prevFrameOk && r.emitCumulative.length > 0) {
			float total = r.emitCumulative[r.emitCumulative.length - 1];
			int n = (int) Math.min(PUFFS_PER_TICK, PUFF_RATE * r.strength * a.vis);
			double[] l = new double[3], p0 = new double[3], p1 = new double[3];
			float h = r.emitSpacing;
			for (int k = 0; k < n; k++) {
				int idx = pick(r.emitCumulative, rng.nextFloat() * total);
				// Gaussian jitter of about a cell: no grid lines in the curtain's edges
				double ax = r.emitPoints[idx * 3] + rng.nextGaussian() * h * .8, ay = r.emitPoints[idx * 3 + 1] + rng.nextGaussian() * h * .5,
						az = r.emitPoints[idx * 3 + 2] + rng.nextGaussian() * h * .8;
				float dens = r.emitCumulative[idx] - (idx > 0 ? r.emitCumulative[idx - 1] : 0);
				for (int q = 0; q < 3; q++) l[q] = r.ex[q] * ax + r.ey[q] * ay + r.ez[q] * az;
				// patchy in span and time (gusts, uneven surface): streaks start and stop, so the curtain has no straight edges
				double f = rng.nextDouble();
				if (rng.nextFloat() > .5f + .5f * patch(az * .55 + a.seed, (now - 1 + f) * .35)) continue;
				float s0 = .3f + h * (.8f + 1.2f * rng.nextFloat()), st = .4f + .9f * rng.nextFloat();
				float al = (.08f + .45f * dens) * (.6f + .6f * rng.nextFloat()) * (float) a.vis;
				if (r.emitOver[idx] && a.slot >= 0) {
					// over the wing: rides with the aircraft (main part's local frame = aero frame through ex/ey/ez), streaming slowly
					// aft and a little sideways; the zone stays on the wing however fast the aircraft flies
					double sp = rng.nextGaussian() * .6, up = (rng.nextFloat() - .3f) * .8f;
					float life = .15f + .3f * rng.nextFloat();
					float[] v = new float[3], s = new float[3];
					for (int q = 0; q < 3; q++) {
						v[q] = (float) (-r.ex[q] * RIDE_DRIFT + r.ez[q] * sp + r.ey[q] * up);
						s[q] = (float) (r.ex[q] * st);
					}
					VaporPuffs.add(l[0], l[1], l[2], v[0], v[1], v[2], s[0], s[1], s[2], now - 1 + f, life, s0, s0 * (1.4f + .8f * rng.nextFloat()),
							al, lit, VaporPuffs.SHEET, a.slot);
					// height in the cloud: the top catches the light, the underside is in the cloud's own shadow
					VaporPuffs.shadeLast((float) ((ay - r.emitYMin) / Math.max(.3, r.emitYMax - r.emitYMin)));
					continue;
				}
				VaporPart.apply(a.prevFrame, l[0], l[1], l[2], p0);
				VaporPart.apply(main.frame, l[0], l[1], l[2], p1);
				// behind the trailing edge: left in the air, the curtain reaches about a chord back (F-15 reference)
				float life = .05f + .13f * rng.nextFloat() * (.4f + .8f * dens);
				// spanwise spread varies per puff, so the curtain's side edges fray instead of running straight
				double sp = rng.nextGaussian() * 1.5;
				VaporPuffs.add(p0[0] + (p1[0] - p0[0]) * f, p0[1] + (p1[1] - p0[1]) * f, p0[2] + (p1[2] - p0[2]) * f,
						(float) (a.chord[0] * a.nose * WAKE + a.span[0] * sp + (rng.nextFloat() - .5f) * 2f),
						(float) (a.chord[1] * a.nose * WAKE + a.span[1] * sp + (rng.nextFloat() - .5f) * 2f - .6f),
						(float) (a.chord[2] * a.nose * WAKE + a.span[2] * sp + (rng.nextFloat() - .5f) * 2f),
						(float) (a.chord[0] * st), (float) (a.chord[1] * st), (float) (a.chord[2] * st),
						now - 1 + f, life, s0, s0 * (1.5f + .9f * rng.nextFloat()), al, lit, VaporPuffs.SHEET);
			}
		}
		a.prevFrameOk = main != null && main.frameOk;
		if (a.prevFrameOk) System.arraycopy(main.frame, 0, a.prevFrame, 0, 12);
	}

	/** Smooth value noise 0..1 over (u, v), lattice 1. */
	static double patch(double u, double v) {
		int iu = (int) Math.floor(u), iv = (int) Math.floor(v);
		double fu = u - iu, fv = v - iv;
		fu = fu * fu * (3 - 2 * fu);
		fv = fv * fv * (3 - 2 * fv);
		double a = hash(iu, iv), b = hash(iu + 1, iv), c = hash(iu, iv + 1), d = hash(iu + 1, iv + 1);
		return a + (b - a) * fu + (c - a) * fv + (a - b - c + d) * fu * fv;
	}

	private static double hash(int u, int v) {
		int h = u * 374761393 + v * 668265263;
		h = (h ^ (h >>> 13)) * 1274126177;
		return ((h ^ (h >>> 16)) & 0xffff) / 65535.0;
	}

	/** Puffs mode: the tip vortices as VAPOR-2 ribbons (noise texture, soft edges), same as flat mode's tips. */
	private static void ribbons(Minecraft mc, Vec3 cam, float partial, double now, Matrix4f mat, boolean pack, float gain) {
		if (!MESH.tryEnter()) return;
		int oldTexture = RenderSystem.getShaderTexture(0);
		try {
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(false);
			RenderSystem.disableCull();
			RenderSystem.setShaderColor(1, 1, 1, 1);
			VaporPreviewMesh mesh;
			if (pack) {
				// soft edges by vertex alpha, untextured (the textured path loses them under a pack)
				RenderSystem.setShader(GameRenderer::getPositionColorShader);
				mesh = VaporPreviewMesh.beginColour(MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR), mat, cam);
			} else {
				RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
				RenderSystem.setShaderTexture(0, NOISE);
				mesh = VaporPreviewMesh.begin(MESH.beginWorldTexture(VertexFormat.Mode.QUADS), mat, cam, false);
			}
			for (VaporAircraft a : AIRCRAFT.values()) {
				if (!a.visible()) continue;
				if (cam.distanceTo(new Vec3(a.centre[0], a.centre[1], a.centre[2])) > TIP_RANGE) continue;
				mesh.light(light(a, partial) * (pack ? VaporPuffs.PACK_BRIGHT : 1f));
				for (int side = 0; side < 2; side++) {
					VaporPart tp = a.tipPart[side];
					boolean head = a.active && a.state.tip > .02 && tp != null && tp.geometry != null && tp.geometry.ownsTip(a.tipPanel[side]) && VaporFrames.frame(tp, true, partial, RF);
					if (head) mesh.setFrame(RF);
					mesh.trail(a.trails[side], head ? a.tipPanel[side] : null, head ? tp.geometry : null, head ? tp.nose : 1, now, gain);
				}
			}
			MESH.drawIfBuilding();
		} finally {
			RenderSystem.setShaderTexture(0, oldTexture);
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			RenderSystem.disableBlend();
			MESH.exit();
		}
	}

	private static int pick(float[] cumulative, float v) {
		int lo = 0, hi = cumulative.length - 1;
		while (lo < hi) {
			int mid = (lo + hi) >>> 1;
			if (cumulative[mid] < v) lo = mid + 1;
			else hi = mid;
		}
		return lo;
	}

	/** VAPOR-P budget: sheet puffs per aircraft per tick (cap), per block³ of cloud; tip puffs per side per tick. */
	static final int PUFFS_PER_TICK = 2600;
	static final double PUFF_RATE = 1700;
	/** m/s the wake drags fresh vapour along with the aircraft (air just behind a lifting wing moves with it a little). */
	static final double WAKE = 6;
	/** Blocks/s the puffs riding over the wing stream aft in the aircraft frame (the texture moves, the zone stays). */
	static final double RIDE_DRIFT = 9;

	/** World direction → main-part local direction (frames are orthonormal). */
	private static double[] toLocalDir(double[] f, double x, double y, double z) {
		double[] out = new double[3];
		for (int k = 0; k < 3; k++) out[k] = x * f[3 + k * 3] + y * f[4 + k * 3] + z * f[5 + k * 3];
		normalise(out);
		return out;
	}

	/** World point → aero coordinates (main-part local, then onto ex / ey / ez). */
	private static void aeroPoint(double[] f, double[] wpt, double[] ex, double[] ey, double[] ez, double[] out) {
		double dx = wpt[0] - f[0], dy = wpt[1] - f[1], dz = wpt[2] - f[2];
		double lx = dx * f[3] + dy * f[4] + dz * f[5], ly = dx * f[6] + dy * f[7] + dz * f[8], lz = dx * f[9] + dy * f[10] + dz * f[11];
		out[0] = lx * ex[0] + ly * ex[1] + lz * ex[2];
		out[1] = lx * ey[0] + ly * ey[1] + lz * ey[2];
		out[2] = lx * ez[0] + ly * ez[1] + lz * ez[2];
	}

	// Keep the saved 'puffs' selector as the default compatibility entry; 'particles' explicitly selects the old look.
	static final int MODE_FLAT = 0, MODE_MESH = 1, MODE_VOLUME = 2, MODE_HYBRID = 3, MODE_PUFFS = 4, MODE_PARTICLES = 5;
	/** Hybrid: the textured surface sheet's share on top of the volume. */
	static final float HYBRID_SURFACE = .55f;

	/**
	 * Turbulent flicker 0.7..1 (hybrid): a slow churn plus, about once a second, a brief dip where the vapour thins for a few
	 * frames, the way real overwing vapour breaks up. Per aircraft phase.
	 */
	static float flicker(VaporAircraft a, double tick) {
		double t = tick / 20.0, ph = (a.id % 97) * .37;
		double churn = .9 + .1 * Math.sin(t * 2.7 + ph) * Math.sin(t * 7.3 + ph * 1.7);
		double slot = Math.floor(t * 1.3 + ph), frac = t * 1.3 + ph - slot;
		double r = Math.abs(Math.sin(slot * 12.9898 + ph) * 43758.5453) % 1;
		double dip = r < .45 && frac < .12 ? .75 : 1;
		return (float) (churn * dip);
	}
	/** {@code /radar_vapor mode}: -1 = the config's. */
	static int modeOverride = -1;
	static double aeroMillis;
	static int aeroJobs;

	static int mode() {
		if (modeOverride >= 0) return modeOverride;
		String m = VaporConfig.renderMode();
		return "flat".equals(m) ? MODE_FLAT : "volume".equals(m) ? MODE_VOLUME : "hybrid".equals(m) ? MODE_HYBRID : "mesh".equals(m) ? MODE_MESH
				: "particles".equals(m) ? MODE_PARTICLES : MODE_PUFFS;
	}

	@SubscribeEvent
	public static void render(RenderLevelStageEvent e) {
		if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || world == null || AIRCRAFT.isEmpty() && !debug && VaporPuffs.count() == 0) return;
		if (!VaporConfig.enabled() || ShaderPipelineCompat.shadowPass() || GpuProbe.off(GpuProbe.AB_VAPOR)) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != world) return;
		Vec3 cam = e.getCamera().getPosition();
		float partial = e.getPartialTick();
		// Promote before addition: long + float otherwise rounds away partial ticks in long-running worlds.
		double now = world.getGameTime() + (double) partial;
		Matrix4f mat = e.getPoseStack().last().pose();
		boolean pack = ShaderPipelineCompat.packInUse();
		float gain = (float) VaporConfig.intensity();
		int mode = mode();
		if (mode == MODE_PUFFS) {
			clouds(e, mc, cam, partial, now - 1.0, mat, pack, gain);
			if (!AIRCRAFT.isEmpty()) ribbons(mc, cam, partial, now, mat, pack, gain);
		}
		if (mode == MODE_PARTICLES) {
			Vector3f r = new Vector3f(1, 0, 0).rotate(e.getCamera().rotation()), u = new Vector3f(0, 1, 0).rotate(e.getCamera().rotation());
			// puffs riding with an aircraft are placed through the same VS render transform the ship is drawn with
			VaporPuffs.clearFrames();
			for (VaporAircraft a : AIRCRAFT.values())
				if (a.slot >= 0 && a.main != null) VaporPuffs.frame(a.slot, VaporFrames.frame(a.main, true, partial, RF) ? RF : null);
			// the aircraft is drawn interpolated between the last two ticks: show puffs born by then
			VaporPuffs.draw(mat, cam, new Vec3(r.x, r.y, r.z), new Vec3(u.x, u.y, u.z), now - 1.0, pack, gain);
			if (!AIRCRAFT.isEmpty()) ribbons(mc, cam, partial, now, mat, pack, gain);
		}
		if (!AIRCRAFT.isEmpty() && mode != MODE_FLAT && mode != MODE_PUFFS && mode != MODE_PARTICLES) model(e, mc, cam, partial, now, mat, pack, gain);
		boolean hybrid = mode == MODE_HYBRID;
		// hybrid no longer paints the textured sheet on the wing (it read as a stained wing, user 11-24)
		if (!AIRCRAFT.isEmpty() && mode == MODE_FLAT && MESH.tryEnter()) {
			int oldTexture = RenderSystem.getShaderTexture(0);
			try {
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				RenderSystem.enableDepthTest();
				RenderSystem.depthMask(false);
				RenderSystem.disableCull();
				RenderSystem.setShaderColor(1, 1, 1, 1);
				Object riding = mc.player == null ? null : VsPhysics.entityShip(mc.player);
				long ridingId = riding == null ? 0 : VsPhysics.shipId(riding);
				double seconds = now / 20.0;
				// pass 1: sheets and tip vortices, noise texture
				RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
				RenderSystem.setShaderTexture(0, NOISE);
				var out = MESH.beginWorldTexture(VertexFormat.Mode.QUADS);
				VaporPreviewMesh mesh = VaporPreviewMesh.begin(out, mat, cam, pack);
				for (VaporAircraft a : AIRCRAFT.values()) {
					if (!a.visible()) continue;
					double d = cam.distanceTo(new Vec3(a.centre[0], a.centre[1], a.centre[2]));
					if (d > TIP_RANGE) continue;
					mesh.light(light(a, partial));
					int layers = d < NEAR ? 3 : 1;
					float sheet = (float) a.state.sheet * gain * (rides(a, ridingId) ? COCKPIT : 1f) * (hybrid ? HYBRID_SURFACE * flicker(a, now) : 1f);
					if (a.active && a.state.sheet > .005 && d < SHEET_RANGE) {
						for (VaporPart p : a.parts) {
							if (p.geometry == null || p.geometry.isEmpty() || !VaporFrames.frame(p, true, partial, RF)) continue;
							mesh.setFrame(RF);
							mesh.sheet(p.geometry, p.nose, sheet, seconds, layers);
						}
					}
					for (int side = 0; side < 2 && !hybrid; side++) {
						VaporPart tp = a.tipPart[side];
						boolean head = a.active && a.state.tip > .02 && tp != null && tp.geometry != null && tp.geometry.ownsTip(a.tipPanel[side]) && VaporFrames.frame(tp, true, partial, RF);
						if (head) mesh.setFrame(RF);
						mesh.trail(a.trails[side], head ? a.tipPanel[side] : null, head ? tp.geometry : null, head ? tp.nose : 1, now, gain);
					}
				}
				MESH.drawIfBuilding();
				// pass 2: trailing-edge puffs, puff texture, near aircraft only
				Vector3f r = new Vector3f(1, 0, 0).rotate(e.getCamera().rotation()), u = new Vector3f(0, 1, 0).rotate(e.getCamera().rotation());
				Vec3 right = new Vec3(r.x, r.y, r.z), up = new Vec3(u.x, u.y, u.z);
				RenderSystem.setShaderTexture(0, PUFF);
				out = MESH.beginWorldTexture(VertexFormat.Mode.QUADS);
				mesh = VaporPreviewMesh.begin(out, mat, cam, pack);
				for (VaporAircraft a : AIRCRAFT.values()) {
					if (!a.active || a.state.sheet <= .05) continue;
					if (cam.distanceTo(new Vec3(a.centre[0], a.centre[1], a.centre[2])) > NEAR) continue;
					mesh.light(light(a, partial));
					float sheet = (float) a.state.sheet * gain * (rides(a, ridingId) ? COCKPIT : 1f) * (hybrid ? HYBRID_SURFACE * flicker(a, now) : 1f);
					for (VaporPart p : a.parts) {
						if (p.geometry == null || p.geometry.isEmpty() || !VaporFrames.frame(p, true, partial, RF)) continue;
						mesh.setFrame(RF);
						mesh.puffs(p.geometry, p.nose, sheet, seconds, right, up);
					}
				}
				MESH.drawIfBuilding();
			} finally {
				RenderSystem.setShaderTexture(0, oldTexture);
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
				for (VaporPart p : PARTS.values()) {
					if (p.geometry == null || p.geometry.isEmpty() || !VaporFrames.frame(p, true, partial, RF)) continue;
					mesh.setFrame(RF);
					mesh.debug(p.geometry, p.nose);
				}
				DEBUG_MESH.drawIfBuilding();
			} finally {
				RenderSystem.lineWidth(1f);
				DEBUG_MESH.exit();
			}
		}
	}

	private static final VaporSolid SOLID = new VaporSolid();
	private static final double[] HEAD = new double[3];
	private static long drawNanos;
	private static int drawFrames;
	private static long drawReport;

	/** Default continuous cloud. View-aligned density slices share the same world-color path with and without shader packs. */
	private static void clouds(RenderLevelStageEvent e, Minecraft mc, Vec3 cam, float partial, double shownTick, Matrix4f mat, boolean pack, float gain) {
		CLOUDS.clear();
		for (VaporAircraft a : AIRCRAFT.values()) {
			if (current(a) == null || a.cloud.result() != a.aero || !a.cloud.visible(shownTick)) continue;
			if (Math.max(a.previousVis, a.vis) <= .001 || cam.distanceToSqr(a.centre[0], a.centre[1], a.centre[2]) >= SHEET_RANGE * SHEET_RANGE) continue;
			CLOUDS.add(a);
		}
		if (CLOUDS.isEmpty() || !CLOUD_MESH.tryEnter()) return;
		int limit = VaporConfig.maxAircraft();
		// Quotas are tied to the existing configured aircraft limit, not to how many clouds happen to be visible this
		// frame. Another aircraft beginning to condense must not rephase the current aircraft's sampling lattice.
		CLOUDS.sort((a, b) -> Double.compare(cam.distanceToSqr(a.centre[0], a.centre[1], a.centre[2]), cam.distanceToSqr(b.centre[0], b.centre[1], b.centre[2])));
		while (CLOUDS.size() > limit) CLOUDS.remove(CLOUDS.size() - 1);
		CLOUDS.sort((a, b) -> Double.compare(cam.distanceToSqr(b.centre[0], b.centre[1], b.centre[2]), cam.distanceToSqr(a.centre[0], a.centre[1], a.centre[2])));
		CLOUD_GL.save();
		try {
			CLOUD_GL.prepare();
			RenderSystem.setShaderColor(1, 1, 1, 1);
			RenderSystem.setShader(GameRenderer::getPositionColorShader);
			var out = CLOUD_MESH.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
			Vector3f cr = new Vector3f(1, 0, 0).rotate(e.getCamera().rotation()), cu = new Vector3f(0, 1, 0).rotate(e.getCamera().rotation());
			Vec3 right = new Vec3(cr.x, cr.y, cr.z), up = new Vec3(cu.x, cu.y, cu.z);
			Object riding = mc.player == null ? null : VsPhysics.entityShip(mc.player);
			long ridingId = riding == null ? 0 : VsPhysics.shipId(riding);
			int share = Math.min(VaporCloudMesh.MAX_TRIANGLES, CLOUD_TRIANGLE_BUDGET / limit);
			for (int i = 0; i < CLOUDS.size(); i++) {
				VaporAircraft a = CLOUDS.get(i);
				if (!VaporFrames.frame(a.main, true, partial, RF)) continue;
				double d = Math.sqrt(cam.distanceToSqr(a.centre[0], a.centre[1], a.centre[2]));
				double farFade = Math.max(0, Math.min(1, (SHEET_RANGE - d) / 100));
				farFade = farFade * farFade * (3 - 2 * farFade);
				float visibility = (float) (a.previousVis + (a.vis - a.previousVis) * Math.max(0, Math.min(1, partial)));
				float opacity = gain * visibility * (float) farFade * (rides(a, ridingId) ? COCKPIT : 1f) * (pack ? VaporPuffs.PACK_ALPHA : 1f);
				VaporCloudMesh.draw(out, mat, cam, right, up, RF, a.cloud, shownTick, opacity,
						light(a, partial) * (pack ? VaporPuffs.PACK_BRIGHT : 1f), share,
						pack ? VaporPuffs.PACK_R : .97f, pack ? VaporPuffs.PACK_G : .98f);
			}
			CLOUD_MESH.drawIfBuilding();
		} finally {
			CLOUD_MESH.discardQuiet();
			CLOUD_GL.restore();
			CLOUD_MESH.exit();
			CLOUDS.clear();
		}
	}

	/**
	 * VAPOR-3D draw: mesh mode (iso-shells) or volume mode (ray-marched field; under a shader pack or without the shader it
	 * falls back to mesh), and the tip-vortex tubes in both.
	 */
	private static void model(RenderLevelStageEvent e, Minecraft mc, Vec3 cam, float partial, double now, Matrix4f mat, boolean pack, float gain) {
		long t0 = System.nanoTime();
		Object riding = mc.player == null ? null : VsPhysics.entityShip(mc.player);
		long ridingId = riding == null ? 0 : VsPhysics.shipId(riding);
		boolean hybrid = mode() == MODE_HYBRID;
		boolean wantVolume = mode() == MODE_VOLUME || hybrid;
		boolean volume = wantVolume && !pack && VaporVolume.ready() && VaporVolume.beginFrame();
		// under a pack (or without the ray-march program) the volume is drawn as textured slices, not as glassy shells
		boolean slices = wantVolume && !volume;
		if (slices) {
			for (VaporAircraft a : AIRCRAFT.values()) {
				VaporAeroResult r = current(a);
				if (r == null || a.vis <= .005 || !VaporFrames.frame(a.main, true, partial, RF)) continue;
				float vis = (float) a.vis * gain * (rides(a, ridingId) ? COCKPIT : 1f) * (hybrid ? flicker(a, now) : 1f);
				VaporSlices.draw(r, RF, cam, mat, vis, light(a, partial), a.id, pack);
			}
		}
		if (volume) {
			for (VaporAircraft a : AIRCRAFT.values()) {
				VaporAeroResult r = current(a);
				if (r == null || a.vis <= .005 || !VaporFrames.frame(a.main, true, partial, RF)) continue;
				float vis = (float) a.vis * gain * (rides(a, ridingId) ? COCKPIT : 1f) * (hybrid ? flicker(a, now) : 1f);
				VaporVolume.draw(r, RF, cam, mat, vis, light(a, partial), a.id, (float) (now / 20.0 % 1000.0), hybrid ? 1f : 0f);
			}
		}
		if (!MESH.tryEnter()) return;
		int oldTexture = RenderSystem.getShaderTexture(0);
		try {
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(false);
			RenderSystem.disableCull();
			RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
			RenderSystem.setShaderColor(1, 1, 1, 1);
			RenderSystem.setShaderTexture(0, NOISE);
			var out = MESH.beginWorldTexture(VertexFormat.Mode.TRIANGLES);
			VaporSolid solid = SOLID.begin(out, mat, gain, (float) (now / 20.0 % 1000));
			float[] l = new float[3];
			java.util.List<VaporAircraft> order = new ArrayList<>(AIRCRAFT.values());
			order.sort(java.util.Comparator.comparingDouble(a -> cam.distanceToSqr(a.centre[0], a.centre[1], a.centre[2])));
			int budget = TRIANGLE_BUDGET;
			for (VaporAircraft a : order) {
				if (!a.visible()) continue;
				if (cam.distanceTo(new Vec3(a.centre[0], a.centre[1], a.centre[2])) > TIP_RANGE) continue;
				solid.light(light(a, partial));
				VaporAeroResult r = current(a);
				if (!volume && !slices && r != null && a.vis > .005 && VaporFrames.frame(a.main, true, partial, RF)) {
					solid.frame(RF, r, cam);
					budget -= solid.shells(r, (float) a.vis * (rides(a, ridingId) ? COCKPIT : 1f), budget);
				}
				for (int side = 0; side < 2; side++) {
					VaporPart tp = a.tipPart[side];
					WingPanel panel = a.tipPanel[side];
					double[] head = null;
					if (a.active && a.vis > .02 && tp != null && tp.geometry != null && tp.geometry.ownsTip(panel) && VaporFrames.frame(tp, true, partial, RF)) {
						tp.geometry.local(panel.tip.top, panel.tip.chord(tp.nose), panel.tip.span, l);
						VaporPart.apply(RF, l[0], l[1], l[2], HEAD);
						HEAD[0] -= cam.x; HEAD[1] -= cam.y; HEAD[2] -= cam.z;
						head = HEAD;
					}
					solid.tube(a.trails[side], head, cam, now, 1f);
				}
			}
			MESH.drawIfBuilding();
		} finally {
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			RenderSystem.disableBlend();
			RenderSystem.setShaderTexture(0, oldTexture);
			MESH.exit();
		}
		drawNanos += System.nanoTime() - t0;
		drawFrames++;
		long wall = System.currentTimeMillis();
		if (wall - drawReport > 10_000 && drawFrames > 0) {
			WingScan.LOG.info("[VAPOR] 3d mode {}: draw {} ms/frame over {} frames; aero {} ms/job over {} jobs (worker thread)",
					volume ? "volume" : slices ? "slices" : "mesh", String.format(Locale.ROOT, "%.3f", drawNanos / 1e6 / drawFrames), drawFrames,
					String.format(Locale.ROOT, "%.2f", aeroJobs == 0 ? 0 : aeroMillis / aeroJobs), aeroJobs);
			drawReport = wall;
			drawNanos = 0;
			drawFrames = 0;
			aeroMillis = 0;
			aeroJobs = 0;
		}
	}

	/** The aircraft's aero result if it still belongs to its current main part and scan (else its frame would be off). */
	static VaporAeroResult current(VaporAircraft a) {
		VaporAeroResult r = a.aero;
		if (r == null || a.main == null || r.mainKey != a.main.key || r.mainVersion != a.main.scan.version) return null;
		return r;
	}

	private static boolean rides(VaporAircraft a, long shipId) {
		if (shipId == 0) return false;
		for (VaporPart p : a.parts) if (p.key == shipId) return true;
		return false;
	}

	/** Brightness 0..1 of the air the aircraft is in: block light, or sky light dimmed by the time of day and weather. */
	private static float light(VaporAircraft a, float partial) {
		int packed = LevelRenderer.getLightColor(world, BlockPos.containing(a.centre[0], a.centre[1], a.centre[2]));
		float block = LightTexture.block(packed) / 15f, sky = LightTexture.sky(packed) / 15f * world.getSkyDarken(partial);
		return Math.max(.12f, Math.max(block, sky));
	}

	@SubscribeEvent
	public static void hud(RenderGuiEvent.Post e) {
		if (!debug || world == null || !VaporConfig.enabled()) return;
		VaporAircraft a = focus();
		String line;
		if (a == null || a.main == null) {
			line = "[VAPOR] 无飞机";
		} else {
			VaporState s = a.state;
			line = String.format(Locale.ROOT, "V %.1f  n %.2f  离地 %s  雾幕 %.2f  翼尖 %.2f  翼面格 %d  部件 %d  扫描 %.2fms/%dt",
					s.speed, s.n, Double.isInfinite(s.clearance) ? "∞" : String.format(Locale.ROOT, "%.1f", s.clearance), s.sheet, s.tip,
					a.area(), a.parts.size(), a.main.scan.lastScanMs, a.main.scan.lastScanTicks);
		}
		e.getGuiGraphics().drawString(Minecraft.getInstance().font, line, 4, 4, 0xFFFFFF, true);
	}

	/** The aircraft the player rides or was asked about, else the nearest judged one. */
	static VaporAircraft focus() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			Object riding = VsPhysics.entityShip(mc.player);
			VaporAircraft a = riding == null ? null : of(VsPhysics.shipId(riding));
			if (a != null) return a;
		}
		VaporAircraft p = of(pinned);
		if (p != null) return p;
		VaporAircraft best = null;
		double bestD = Double.MAX_VALUE;
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		for (VaporAircraft a : AIRCRAFT.values()) {
			double d = cam.distanceToSqr(a.centre[0], a.centre[1], a.centre[2]);
			if (d < bestD) { bestD = d; best = a; }
		}
		return best;
	}

	/** The aircraft a ship belongs to (as its main ship or as one of its parts), or null. */
	static VaporAircraft of(long shipId) {
		VaporAircraft a = AIRCRAFT.get(shipId);
		if (a != null) return a;
		for (VaporAircraft x : AIRCRAFT.values()) for (VaporPart p : x.parts) if (p.key == shipId) return x;
		return null;
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { clear(); }

	@SubscribeEvent
	public static void unload(LevelEvent.Unload e) {
		if (e.getLevel() == world) clear();
	}

	static void clear() {
		for (VaporAircraft a : AIRCRAFT.values()) if (a.pending != null) a.pending.cancel(false);
		VaporVolume.clear();
		VaporSlices.clear();
		VaporPuffs.clear();
		SCANS.clear();
		PARTS.clear();
		AIRCRAFT.clear();
		CLOUDS.clear();
		CANDIDATES.clear();
		ENTITIES.clear();
		pinned = 0;
		world = null;
	}
}
