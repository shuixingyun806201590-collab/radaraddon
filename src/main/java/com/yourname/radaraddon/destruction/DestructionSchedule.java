package com.yourname.radaraddon.destruction;

/** Scheduling rules with no world, chunk, or block types. */
public final class DestructionSchedule {
	public static final int RAY_FLOOR = 128;
	public static final int RAY_CAP = 1536;
	public static final int BACKLOG = 8;
	public static final int SHIP_WAIT_CAP = 200;
	/** One sample per square block of blast surface, then clamped. */
	public static final double RAY_AREA_K = 1.0;

	private DestructionSchedule() {
	}

	public static int raysForRadius(double radius) {
		if (!Double.isFinite(radius) || radius <= 0.0) return RAY_FLOOR;
		return evenClamp(RAY_AREA_K * 4.0 * Math.PI * radius * radius);
	}

	public static int evenClamp(double raw) {
		int n = (int) Math.floor(raw);
		if ((n & 1) != 0) n--;
		if (n < RAY_FLOOR) return RAY_FLOOR;
		if (n > RAY_CAP) return RAY_CAP;
		return n;
	}

	/** Past the backlog, halve the ray count instead of queueing a full blast. */
	public static int throttleRays(int rays, int queued) {
		if (queued < BACKLOG || rays <= RAY_FLOOR) return rays;
		int n = rays;
		int steps = queued / BACKLOG;
		for (int i = 0; i < steps && n > RAY_FLOOR; i++) n /= 2;
		if ((n & 1) != 0) n--;
		if (n < RAY_FLOOR) n = RAY_FLOOR;
		return n;
	}

	public static boolean boxesOverlap(double ax, double ay, double az, double ar,
			double bx, double by, double bz, double br) {
		return Math.abs(ax - bx) <= ar + br && Math.abs(ay - by) <= ar + br && Math.abs(az - bz) <= ar + br;
	}

	public static boolean shipWaitExpired(int waits) {
		return waits >= SHIP_WAIT_CAP;
	}

	/** Longest a ray can still carry energy, including the directional boost. */
	public static double maxRayTravel(double power, double directional) {
		double gain = 1.0 + Math.min(1.0, Math.abs(directional));
		return power * gain / 0.65 + 1.0;
	}

	/** Ray sampling or the commit table has already begun for this job. */
	public static boolean started(int ray, double t, boolean hasCommits) {
		return ray > 0 || t >= 0.0 || hasCommits;
	}

	/**
	 * Overlapping later jobs wait until the earlier job leaves the queue.
	 * Starting the later ray while the earlier job is still running is not enough.
	 */
	public static boolean waitForEarlierOverlap(boolean thisStarted, boolean earlierStillQueued, boolean overlap) {
		if (thisStarted) return false;
		return earlierStillQueued && overlap;
	}

	public static boolean knownSchema(int schema) {
		return schema == 1 || schema == 2;
	}
}
