package com.radarprobe;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

/**
 * FW-1 (1.1.3, user 11-03 "锁上了也像是和目标擦肩而过 不知道是安全距离还是近炸有问题"): for a round with a VS target ship,
 * every tick within {@code fuzeWatchRadius} of that ship's world box, record the distance to the box (also swept between
 * ticks in the ship's frame, since a round moves 10-15 blocks a tick) and, inside 24 blocks, to the real hull (Early
 * Warning's ShipHullRange ray toward the ship centre). At removal one {@code fuze_watch} line: closest approach and when,
 * where it burst relative to that, and a class: NEVER_CLOSE / PASS_NO_BURST / BURST_AFTER_PASS / BURST_FAR / BURST_OFF_HULL / BURST_CLOSE.
 * Read only. Target = target_ship, ai_target_ship, the IR fuze ship, the IR cue ship (first non-zero).
 */
public final class ProbeFuzeWatch {
	public static final double HULL_WITHIN = 24.0, CLOSE = 12.0;
	static final int KEEP = 30, SWEEP_STEPS = 8;
	private static volatile boolean resolved;
	private static volatile Method shipById, worldBounds, toHull;

	private ProbeFuzeWatch() {}

	static long target(CompoundTag t) {
		for (String k : new String[] {"target_ship", "ai_target_ship", "radaraddon_irs_fsh", "radaraddon_irs_cue_ship"}) {
			long v = t.getLong(k);
			if (v != 0L) return v;
		}
		return 0L;
	}

	/** Called once per server tick per live tracked round. */
	static void sample(ServerLevel level, ProbeTrack tr, Entity e) {
		if (!ProbeConfig.fuzeWatch || !resolve()) return;
		long id = target(e.getPersistentData());
		if (id == 0L) return;
		if (id != tr.fwTarget) { tr.fwTarget = id; tr.fwPrevRel = null; }
		AABB box;
		try {
			Object ship = shipById.invoke(null, level, id);
			box = ship == null ? null : (AABB) worldBounds.invoke(null, ship);
		} catch (Throwable ex) {
			return;
		}
		if (box == null) { tr.fwPrevRel = null; return; }
		Vec3 pos = e.position();
		Vec3 centre = box.getCenter();
		double d = boxDistance(box, pos);
		Vec3 rel = pos.subtract(centre);
		double swept = d;
		if (tr.fwPrevRel != null) {
			for (int i = 1; i < SWEEP_STEPS; i++) { // the segment since last tick, in the ship's frame, measured to today's box
				Vec3 p = centre.add(tr.fwPrevRel.lerp(rel, i / (double) SWEEP_STEPS));
				swept = Math.min(swept, boxDistance(box, p));
			}
		}
		tr.fwPrevRel = rel;
		if (d > ProbeConfig.fuzeWatchRadius && swept > ProbeConfig.fuzeWatchRadius) return;
		double hull = Double.NaN;
		if (d <= HULL_WITHIN) {
			try {
				Object h = toHull.invoke(null, level, id, pos, HULL_WITHIN * 2);
				if (h instanceof Double v && v < Double.MAX_VALUE) hull = v;
			} catch (Throwable ignored) {
				// hull distance unknown this tick
			}
		}
		tr.fwSeen = true;
		if (swept < tr.fwMinSwept) { tr.fwMinSwept = swept; tr.fwMinAge = e.tickCount; }
		if (Double.isFinite(hull) && hull < tr.fwMinHull) tr.fwMinHull = hull;
		tr.fwLastBox = d;
		tr.fwLastHull = hull;
		tr.fwSamples.addLast(new double[] {e.tickCount, round(d), round(swept), Double.isFinite(hull) ? round(hull) : -1});
		while (tr.fwSamples.size() > KEEP) tr.fwSamples.pollFirst();
	}

	/** At an explosion start of this round: where it went off, relative to the target box. */
	static void burst(ServerLevel level, ProbeTrack tr, Vec3 at, int age) {
		if (!ProbeConfig.fuzeWatch || tr.fwTarget == 0L || tr.fwBurstAge >= 0 || !resolve()) return;
		try {
			Object ship = shipById.invoke(null, level, tr.fwTarget);
			AABB box = ship == null ? null : (AABB) worldBounds.invoke(null, ship);
			if (box == null) return;
			tr.fwBurstBox = boxDistance(box, at);
			tr.fwBurstAge = age;
			tr.fwSeen = true; // a round that hit between two samples (11-03 #19482: 24.6 -> burst on the box)
			Object h = tr.fwBurstBox <= HULL_WITHIN ? toHull.invoke(null, level, tr.fwTarget, at, HULL_WITHIN * 2) : null;
			if (h instanceof Double v && v < Double.MAX_VALUE) tr.fwBurstHull = v;
		} catch (Throwable ignored) {
			// burst distance unknown
		}
	}

	static String classify(ProbeTrack tr) {
		boolean burst = tr.starts > tr.startsCancelled;
		if (tr.fwMinSwept > HULL_WITHIN && !(burst && tr.fwBurstAge >= 0 && tr.fwBurstBox <= HULL_WITHIN)) return burst ? "BURST_FAR" : "NEVER_CLOSE";
		if (!burst) return tr.fwMinSwept <= CLOSE ? "PASS_NO_BURST" : "NEVER_CLOSE";
		if (tr.fwBurstAge < 0) return "BURST_UNMEASURED";
		if (Double.isFinite(tr.fwBurstHull) && tr.fwBurstHull > 8.0) return "BURST_OFF_HULL"; // inside / at the box, blocks far (11-03 P-800 hull 11-17)
		if (tr.fwBurstBox <= 2.0) return "BURST_CLOSE";
		if (tr.fwBurstAge > tr.fwMinAge && tr.fwBurstBox > tr.fwMinSwept + 4.0) return "BURST_AFTER_PASS";
		return tr.fwBurstBox > 8.0 ? "BURST_FAR" : "BURST_CLOSE";
	}

	static void report(ProbeTrack tr, Entity e, String verdict) {
		if (!ProbeConfig.fuzeWatch || !tr.fwSeen) return;
		StringBuilder s = new StringBuilder("[");
		for (double[] x : tr.fwSamples) {
			if (s.length() > 1) s.append(',');
			s.append('[').append((int) x[0]).append(',').append(x[1]).append(',').append(x[2]).append(',').append(x[3]).append(']');
		}
		s.append(']');
		ProbeWriter.emit(Json.of("fuze_watch").n("t", ProbeEvents.tick).s("type", tr.type).n("id", tr.id).n("target", tr.fwTarget)
				.s("fuze", classify(tr)).s("verdict", verdict).d("minBoxSwept", tr.fwMinSwept == Double.MAX_VALUE ? Double.NaN : round(tr.fwMinSwept)).n("minAge", tr.fwMinAge)
				.d("minHull", tr.fwMinHull == Double.MAX_VALUE ? Double.NaN : round(tr.fwMinHull))
				.n("burstAge", tr.fwBurstAge).d("burstBox", round(tr.fwBurstBox)).d("burstHull", round(tr.fwBurstHull))
				.n("endAge", e.tickCount).d("endBox", round(tr.fwLastBox)).d("endHull", round(tr.fwLastHull))
				.n("starts", tr.starts).n("startsCancelled", tr.startsCancelled).n("impacts", tr.impacts)
				.raw("last", s.toString()));
	}

	static double boxDistance(AABB b, Vec3 p) {
		double dx = Math.max(Math.max(b.minX - p.x, 0.0), p.x - b.maxX);
		double dy = Math.max(Math.max(b.minY - p.y, 0.0), p.y - b.maxY);
		double dz = Math.max(Math.max(b.minZ - p.z, 0.0), p.z - b.maxZ);
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private static double round(double v) {
		return Double.isFinite(v) ? Math.round(v * 10.0) / 10.0 : v;
	}

	private static synchronized boolean resolve() {
		if (resolved) return toHull != null;
		resolved = true;
		try {
			ClassLoader cl = ModList.get().getModContainerById("radaraddon").map(c -> c.getMod().getClass().getClassLoader()).orElse(null);
			if (cl == null) return false;
			Class<?> vs = Class.forName("com.yourname.radaraddon.vs2.VsPhysics", true, cl);
			shipById = vs.getMethod("shipById", Level.class, long.class);
			worldBounds = vs.getMethod("worldBounds", Object.class);
			toHull = Class.forName("com.yourname.radaraddon.vs2.ShipHullRange", true, cl)
					.getMethod("toHull", ServerLevel.class, long.class, Vec3.class, double.class);
			return true;
		} catch (Throwable ex) {
			toHull = null;
			RadarProbe.LOGGER.warn("[radarprobe] fuze watch off: Early Warning VsPhysics/ShipHullRange not found ({})", ex.toString());
			return false;
		}
	}
}
