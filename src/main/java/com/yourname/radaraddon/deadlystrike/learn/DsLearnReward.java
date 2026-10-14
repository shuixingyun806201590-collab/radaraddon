package com.yourname.radaraddon.deadlystrike.learn;

/** Versioned reward parts. Spawning a round, holding fire, returning home, or unloading is not a hit. */
public final class DsLearnReward {

	public static final int SCHEMA = 1;
	public static final double TIME = -0.01;
	public static final double AMMO = -0.05;
	public static final double HIT = 0.25;
	public static final double KILL = 1.0;
	public static final double FRIENDLY = -1.0;
	public static final double DAMAGE_CAP = 1.0;
	public static final double STAGE = -0.2;

	private DsLearnReward() {
	}

	public static double contribution(DsLearnKind kind, double applied, double range, boolean duplicate) {
		if (duplicate || kind == null || !Double.isFinite(applied) || applied <= 0) {
			return 0.0;
		}
		if (kind == DsLearnKind.FRIENDLY) {
			return FRIENDLY;
		}
		if (!DsLearnRange.known(range)) {
			return 0.0;
		}
		if (kind == DsLearnKind.KILL && applied > 0.0) {
			return KILL;
		}
		if ((kind == DsLearnKind.HIT || kind == DsLearnKind.ASSIST) && applied > 0.0) {
			return Math.min(HIT, applied);
		}
		return 0.0;
	}

	public static double ammo(int spawned) {
		return spawned > 0 ? spawned * AMMO : 0.0;
	}

	public static double time(int steps) {
		return Math.max(0, steps) * TIME;
	}

	public static double stage(int flips) {
		return flips > 2 ? STAGE : 0.0;
	}

	public static double refill() {
		return 0.0;
	}

	public static double idle(int steps) {
		return time(steps);
	}

	/** Launches of zero are not a perfect hit rate. */
	public static double hitRate(int hits, int launches) {
		if (launches <= 0 || hits < 0 || hits > launches) {
			return Double.NaN;
		}
		return (double) hits / launches;
	}
}
