package com.yourname.radaraddon.ai.acm;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Own launches: in-air count per target, last launch time, and the post-launch support rule
 * (keep illuminating until a semi-active missile impacts, or until an active one is estimated to be within
 * its pitbull range of the target). No missile entity is read: everything is estimated from the launch.
 * Pure.
 */
public final class AcmShotBook {
	public static final int MAX_IN_AIR_PER_TARGET = 2;
	public static final long MIN_SPACING = 40L;
	public static final long MAX_TOF = 900L;

	private final List<AcmShot> shots = new ArrayList<>();
	private long lastLaunch = Long.MIN_VALUE;

	public void record(AcmShot s) {
		if (s == null) return;
		shots.add(s);
		if (lastLaunch == Long.MIN_VALUE || s.tick > lastLaunch) lastLaunch = s.tick;
		if (shots.size() > 32) shots.remove(0);
	}

	/** Estimated time of flight for a new shot (straight intercept, target holding its line-of-sight speed). */
	public static long estimateTof(AcmMissileSpec spec, double range, double launchSpeed, double targetAway,
			double alt) {
		double ttg = AcmMissileModel.timeToGo(spec, 0, Math.max(launchSpeed, spec.minSpeed), range, targetAway, alt,
				0.0);
		if (!Double.isFinite(ttg)) ttg = MAX_TOF;
		return Math.min(MAX_TOF, Math.max(20L, (long) Math.ceil(ttg)));
	}

	public int inAir(long target, long now) {
		prune(now);
		int n = 0;
		for (AcmShot s : shots) {
			if (s.target == target && s.inAir(now)) n++;
		}
		return n;
	}

	public boolean spacingOk(long now) {
		return lastLaunch == Long.MIN_VALUE || now - lastLaunch >= MIN_SPACING;
	}

	public long lastLaunch() {
		return lastLaunch;
	}

	/**
	 * The shot that still needs support on {@code target}, or null. {@code tgtX..} = current target estimate.
	 */
	public AcmShot needsSupport(long target, long now, double tgtX, double tgtY, double tgtZ, AcmMissileSpec[] specs) {
		prune(now);
		AcmShot need = null;
		for (AcmShot s : shots) {
			if (s.target != target || !s.inAir(now) || !AcmKinds.radar(s.kind)) continue;
			if (now - s.tick > s.tof + 10L) continue;
			AcmMissileSpec spec = specs != null && s.kind >= 0 && s.kind < specs.length && specs[s.kind] != null
					? specs[s.kind] : AcmMissileSpec.defaults(s.kind);
			if (spec.illumination) {
				need = s;
				continue;
			}
			if (spec.pitbullRange <= 0.0) continue;
			double flown = AcmMissileModel.flown(spec, (int) Math.min(Integer.MAX_VALUE, now - s.tick),
					Math.max(s.launchSpeed, spec.minSpeed), s.launchSpeed, s.launchY);
			double dx = tgtX - s.launchX;
			double dy = tgtY - s.launchY;
			double dz = tgtZ - s.launchZ;
			double togo = Math.sqrt(dx * dx + dy * dy + dz * dz) - flown;
			if (togo > spec.pitbullRange) need = s;
		}
		return need;
	}

	private void prune(long now) {
		Iterator<AcmShot> it = shots.iterator();
		while (it.hasNext()) {
			AcmShot s = it.next();
			if (now - s.tick > s.tof + 200L) it.remove();
		}
	}

	public void clear() {
		shots.clear();
		lastLaunch = Long.MIN_VALUE;
	}
}
