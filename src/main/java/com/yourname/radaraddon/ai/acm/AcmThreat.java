package com.yourname.radaraddon.ai.acm;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Inbound-missile picture for one aircraft. Two fair inputs only:
 * <ul>
 *   <li>RWR: an active radar seeker on me gives the "missile" warning (bearing, no range); an FCR lock
 *   without that warning only means a semi-active missile MAY be on its way ({@link #spiked}).</li>
 *   <li>Eyes: a missile within {@link #VISUAL_RANGE} with clear line of sight whose motor plume is burning.
 *   A coasting missile (IR in particular) is not seen. Whether it comes at me is inferred from its velocity
 *   versus my position (closing + miss distance), never from guidance data.</li>
 * </ul>
 * Remaining energy / time-to-go come from {@link AcmMissileModel} with an age estimated from what is seen.
 * Pure.
 */
public final class AcmThreat {
	public static final double VISUAL_RANGE = 1500.0;
	public static final long MEMORY_TICKS = 40L;
	public static final double TERMINAL_TICKS = 50.0;
	public static final double TERMINAL_RANGE = 300.0;
	public static final long SPIKE_TICKS = 40L;
	/** Assumed launch speed for age estimates (typical launch platform), blocks/tick. */
	public static final double ASSUMED_V0 = 2.5;

	private final Map<Integer, AcmMissileTrack> tracks = new HashMap<>();
	private final AcmMissileSpec[] specs = new AcmMissileSpec[AcmKinds.COUNT];
	private AcmRwr rwr = AcmRwr.NONE;
	private long fcrSince = Long.MIN_VALUE;
	private boolean dragDefeats;
	private int threatKind = AcmKinds.NONE;
	private AcmThreatView last = AcmThreatView.NONE;
	/** BREAK switch thresholds: the constants, or the aircraft's AcmGenome (set by the adapter each tick). */
	private double terminalTicks = TERMINAL_TICKS;
	private double terminalRange = TERMINAL_RANGE;

	/** Tuned defense switch thresholds; null puts the constants back. */
	public void genome(AcmGenome g) {
		terminalTicks = AcmGenome.value(g, AcmGenome.TERMINAL_TICKS, TERMINAL_TICKS);
		terminalRange = AcmGenome.value(g, AcmGenome.TERMINAL_RANGE, TERMINAL_RANGE);
	}

	public AcmThreat() {
		for (int k = 0; k < AcmKinds.COUNT; k++) specs[k] = AcmMissileSpec.defaults(k);
	}

	public void spec(int kind, AcmMissileSpec s) {
		if (kind >= 0 && kind < AcmKinds.COUNT && s != null) specs[kind] = s;
	}

	public AcmMissileSpec spec(int kind) {
		return kind >= 0 && kind < AcmKinds.COUNT ? specs[kind] : specs[AcmKinds.NONE];
	}

	/** The visibility rule. Burning plume + range + line of sight; nothing else. */
	public static boolean visible(boolean burning, double range, boolean clearLos) {
		return burning && clearLos && Double.isFinite(range) && range <= VISUAL_RANGE;
	}

	/**
	 * Geometric inbound test from observable kinematics: the missile closes on me and its straight-line
	 * closest approach passes near me, or it points almost straight at me.
	 */
	public static boolean inbound(double mx, double my, double mz, double mvx, double mvy, double mvz,
			double sx, double sy, double sz, double svx, double svy, double svz) {
		double rx = mx - sx;
		double ry = my - sy;
		double rz = mz - sz;
		double range = Math.sqrt(rx * rx + ry * ry + rz * rz);
		if (range < 1.0e-6) return true;
		double ux = -rx / range;
		double uy = -ry / range;
		double uz = -rz / range;
		double wx = mvx - svx;
		double wy = mvy - svy;
		double wz = mvz - svz;
		double closing = wx * ux + wy * uy + wz * uz;
		if (closing <= 0.05) return false;
		double ms = Math.sqrt(mvx * mvx + mvy * mvy + mvz * mvz);
		double cos = ms < 1.0e-6 ? 0.0 : (mvx * ux + mvy * uy + mvz * uz) / ms;
		double w2 = wx * wx + wy * wy + wz * wz;
		double t = w2 < 1.0e-9 ? 0.0 : -(rx * wx + ry * wy + rz * wz) / w2;
		double cx = rx + wx * t;
		double cy = ry + wy * t;
		double cz = rz + wz * t;
		double miss = Math.sqrt(cx * cx + cy * cy + cz * cz);
		return cos > 0.94 || (t > 0.0 && miss < Math.max(120.0, range * 0.08));
	}

	public void rwr(AcmRwr r) {
		rwr = r == null ? AcmRwr.NONE : r;
		if (rwr.fcrLock()) {
			if (fcrSince == Long.MIN_VALUE) fcrSince = rwr.tick;
		} else {
			fcrSince = Long.MIN_VALUE;
		}
	}

	public void observe(AcmMissileSighting m, double sx, double sy, double sz) {
		if (m == null) return;
		double dx = m.x - sx;
		double dy = m.y - sy;
		double dz = m.z - sz;
		double range = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (!visible(m.burning, range, m.clearLos)) return;
		AcmMissileTrack t = tracks.get(m.entityId);
		if (t == null) {
			AcmMissileSpec s = spec(m.kind);
			int age = AcmMissileModel.estimateAge(s, m.speed(), m.burning, ASSUMED_V0, m.y);
			t = new AcmMissileTrack(m.entityId, m.kind, m.tick, age);
			tracks.put(m.entityId, t);
		}
		t.lastSeen = m.tick;
		t.x = m.x;
		t.y = m.y;
		t.z = m.z;
		t.vx = m.vx;
		t.vy = m.vy;
		t.vz = m.vz;
		t.burning = m.burning;
	}

	/** FCR lock held long enough that a semi-active shot may be in the air (not a confirmed threat). */
	public boolean spiked(long now) {
		return rwr.fcrLock() && !rwr.inboundMissile && fcrSince != Long.MIN_VALUE && now - fcrSince >= SPIKE_TICKS;
	}

	public AcmRwr rwr() {
		return rwr;
	}

	/** True when the current most urgent visible missile cannot catch me if I run straight away at maxRun. */
	public boolean dragDefeats() {
		return dragDefeats;
	}

	public int threatKind() {
		return threatKind;
	}

	public AcmThreatView last() {
		return last;
	}

	/** Builds the most urgent threat view for {@code self}; {@code maxRun} = my best running speed (b/t). */
	public AcmThreatView evaluate(AcmSelf self, double maxRun) {
		long now = self.tick;
		AcmThreatView best = null;
		double bestTtg = Double.POSITIVE_INFINITY;
		double bestRange = Double.POSITIVE_INFINITY;
		boolean bestDrag = false;
		int bestKind = AcmKinds.NONE;
		Iterator<Map.Entry<Integer, AcmMissileTrack>> it = tracks.entrySet().iterator();
		while (it.hasNext()) {
			AcmMissileTrack t = it.next().getValue();
			long age = now - t.lastSeen;
			if (age > MEMORY_TICKS) {
				it.remove();
				continue;
			}
			double mx = t.x + t.vx * age;
			double my = t.y + t.vy * age;
			double mz = t.z + t.vz * age;
			if (!inbound(mx, my, mz, t.vx, t.vy, t.vz, self.x, self.y, self.z, self.vx, self.vy, self.vz)) continue;
			double rx = mx - self.x;
			double ry = my - self.y;
			double rz = mz - self.z;
			double range = Math.sqrt(rx * rx + ry * ry + rz * rz);
			double ux = range > 1.0e-6 ? rx / range : 0.0;
			double uy = range > 1.0e-6 ? ry / range : 0.0;
			double uz = range > 1.0e-6 ? rz / range : 0.0;
			// My velocity component away from the missile.
			double away = self.vx * ux + self.vy * uy + self.vz * uz;
			away = -away;
			AcmMissileSpec s = spec(t.kind);
			int mage = t.ageAt(now);
			double flown = AcmMissileModel.flown(s, mage, ASSUMED_V0, 0.0, my);
			double ttg = AcmMissileModel.timeToGo(s, mage, t.speed(), range, away, my, flown);
			double ttgRun = AcmMissileModel.timeToGo(s, mage, t.speed(), range, Math.max(away, maxRun), my, flown);
			boolean terminal = ttg <= terminalTicks || range <= terminalRange;
			boolean better = ttg < bestTtg || (ttg == bestTtg && range < bestRange);
			if (best == null || better) {
				best = new AcmThreatView(true, ux, uy, uz, range, ttg, AcmKinds.radar(t.kind), terminal, true);
				bestTtg = ttg;
				bestRange = range;
				bestDrag = Double.isInfinite(ttgRun);
				bestKind = t.kind;
			}
		}
		if (best == null && rwr.inboundMissile) {
			double b = rwr.bearing();
			double bx = Double.NaN;
			double bz = Double.NaN;
			double by = Double.NaN;
			if (Double.isFinite(b)) {
				bx = Math.cos(Math.toRadians(b));
				bz = Math.sin(Math.toRadians(b));
				by = 0.0;
			}
			best = new AcmThreatView(true, bx, by, bz, Double.NaN, Double.NaN, true, false, false);
			bestDrag = false;
			bestKind = AcmKinds.ARH_FAR;
		}
		dragDefeats = best != null && bestDrag;
		threatKind = best == null ? AcmKinds.NONE : bestKind;
		last = best == null ? AcmThreatView.NONE : best;
		return last;
	}

	public int trackCount() {
		return tracks.size();
	}

	public void clear() {
		tracks.clear();
		rwr = AcmRwr.NONE;
		fcrSince = Long.MIN_VALUE;
		last = AcmThreatView.NONE;
	}
}
