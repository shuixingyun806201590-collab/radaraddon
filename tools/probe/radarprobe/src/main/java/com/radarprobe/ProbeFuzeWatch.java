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
		for (String k : new String[] {"target_ship", "ai_target_ship", "radaraddon_irs_fsh"}) {
			long v = t.getLong(k);
			if (v != 0L) return v;
		}
		long tracked = seekerShip(t); // 1.1.6: the ship the IR seeker chases now, before the launch cue (11-04: cue != tracked)
		return tracked != 0L ? tracked : t.getLong("radaraddon_irs_cue_ship");
	}

	/** Ship id in the IR seeker's current key ("ship:123"), 0 = none / not a ship. */
	static long seekerShip(CompoundTag t) {
		String k = t.getString("radaraddon_irs_key");
		if (!k.startsWith("ship:")) return 0L;
		try { return Long.parseLong(k.substring(5)); } catch (NumberFormatException bad) { return 0L; }
	}

	/** 1.1.6 aim watch: whole-flight bookkeeping for any round that ever had a target (anti-ship "misses at range"). */
	static void aim(ServerLevel level, ProbeTrack tr, Entity e, long id, double dist) {
		CompoundTag t = e.getPersistentData();
		int age = e.tickCount;
		if (id != 0L) {
			if (tr.awTargets.size() < 8) tr.awTargets.add(id);
			if (tr.awLastTarget == 0L && tr.awLostAge >= 0) tr.awRegainAge = age;
			tr.awLastTarget = id;
		} else if (tr.awLastTarget != 0L && tr.awLostAge < 0) {
			tr.awLostAge = age;
			tr.awLastTarget = 0L;
		}
		if (Double.isFinite(dist)) {
			if (!Double.isFinite(tr.awFirst)) { tr.awFirst = dist; tr.awFirstAge = age; }
			if (dist < tr.awMin) { tr.awMin = dist; tr.awMinAge = age; }
			tr.awEnd = dist;
		}
		if (tr.awResetAge < 0 && t.contains("target_y") && t.getDouble("target_y") <= -60.0) {
			tr.awResetAge = age;
			tr.awResetPoint = new Vec3(t.getDouble("target_x"), t.getDouble("target_y"), t.getDouble("target_z"));
		}
		boolean guided = t.getBoolean("radaraddon_guided");
		if (tr.awGuidedSeen && !guided && tr.awGuidedOffAge < 0) tr.awGuidedOffAge = age;
		if (guided) tr.awGuidedSeen = true;
	}

	static String aimClass(ProbeTrack tr) {
		if (tr.awMin <= 8.0) return "REACHED";
		if (tr.awResetAge >= 0) return "TARGET_POINT_RESET";
		if (tr.awLostAge >= 0 && tr.awRegainAge < 0) return "TARGET_LOST";
		if (Double.isFinite(tr.awFirst) && tr.awMin > tr.awFirst - 10.0) return "NEVER_CLOSED";
		return tr.awMin <= HULL_WITHIN ? "NEAR_MISS" : "MISSED";
	}

	static void reportAim(ProbeTrack tr, Entity e, String verdict) {
		if (!ProbeConfig.fuzeWatch || tr.awTargets.isEmpty()) return;
		Json j = Json.of("aim_watch").n("t", ProbeEvents.tick).s("type", tr.type).n("id", tr.id).s("aim", aimClass(tr)).s("verdict", verdict)
				.raw("targets", tr.awTargets.toString()).d("launchDist", round(tr.awFirst)).n("firstSeenAge", tr.awFirstAge)
				.d("minDist", tr.awMin == Double.MAX_VALUE ? Double.NaN : round(tr.awMin)).n("minAge", tr.awMinAge)
				.d("endDist", round(tr.awEnd)).n("endAge", e.tickCount).n("lostAge", tr.awLostAge).n("regainAge", tr.awRegainAge)
				.n("guidedOffAge", tr.awGuidedOffAge).n("pointResetAge", tr.awResetAge)
				.d("flown", round(e.position().distanceTo(tr.spawnPos))).n("starts", tr.starts);
		if (tr.awResetPoint != null) j.xyz("resetPoint", tr.awResetPoint.x, tr.awResetPoint.y, tr.awResetPoint.z);
		ProbeWriter.emit(j);
	}

	/** Called once per server tick per live tracked round. */
	static void sample(ServerLevel level, ProbeTrack tr, Entity e) {
		if (!ProbeConfig.fuzeWatch || !resolve()) return;
		CompoundTag tag = e.getPersistentData();
		long id = target(tag);
		if (id == 0L) { if (!tr.awTargets.isEmpty()) aim(level, tr, e, 0L, Double.NaN); return; }
		if (id != tr.fwTarget) { tr.fwTarget = id; tr.fwPrevRel = null; }
		AABB box;
		try {
			Object ship = shipById.invoke(null, level, id);
			box = ship == null ? null : (AABB) worldBounds.invoke(null, ship);
		} catch (Throwable ex) {
			return;
		}
		if (box == null) { tr.fwPrevRel = null; aim(level, tr, e, id, Double.NaN); return; }
		Vec3 pos = e.position();
		Vec3 centre = box.getCenter();
		double d = boxDistance(box, pos);
		aim(level, tr, e, id, d);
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
		// 1.1.6 IR seeker state at this tick: outcome (0 search 1 track 2 memory 3 lost), fuze ship, seeker key, fuze min
		String key = tag.getString("radaraddon_irs_key");
		tr.fwSeeker.addLast(new String[] {String.valueOf(e.tickCount), String.valueOf(tag.getInt("radaraddon_irs_out")),
				String.valueOf(tag.getLong("radaraddon_irs_fsh")), key,
				tag.contains("radaraddon_irs_min") && tag.getDouble("radaraddon_irs_min") < 1.0e9 ? String.valueOf(round(tag.getDouble("radaraddon_irs_min"))) : "-"});
		while (tr.fwSeeker.size() > KEEP) tr.fwSeeker.pollFirst();
		if (!key.isEmpty() && tr.fwKeys.size() < 12) tr.fwKeys.add(key);
		if (key.startsWith("flare:") || key.equals("sun")) tr.fwDecoyTicks++;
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
				.raw("last", s.toString())
				.n("cueShip", e.getPersistentData().getLong("radaraddon_irs_cue_ship")).raw("seekerKeys", keys(tr)).n("decoyTicks", tr.fwDecoyTicks)
				.raw("seeker", seekerRows(tr)));
	}

	private static String keys(ProbeTrack tr) {
		StringBuilder b = new StringBuilder("[");
		for (String k : tr.fwKeys) { if (b.length() > 1) b.append(','); b.append(Json.quote(k)); }
		return b.append(']').toString();
	}

	/** [[age, out, fuzeShip, "key", fuzeMin or "-"], ...] for the last samples. */
	private static String seekerRows(ProbeTrack tr) {
		StringBuilder b = new StringBuilder("[");
		for (String[] r : tr.fwSeeker) {
			if (b.length() > 1) b.append(',');
			b.append('[').append(r[0]).append(',').append(r[1]).append(',').append(r[2]).append(',').append(Json.quote(r[3])).append(',')
					.append("-".equals(r[4]) ? "null" : r[4]).append(']');
		}
		return b.append(']').toString();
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
