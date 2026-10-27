package com.yourname.radaraddon.destruction;

/** Scheduling rules with no world, chunk, or block types. */
public final class DestructionSchedule {
	public static final int RAY_FLOOR = 128;
	public static final int RAY_CAP = 1536;
	public static final int BACKLOG = 8;
	/** TK-001 invariant 3: a ship that never becomes usable stops holding up the blast after this many ticks. */
	public static final long SHIP_WAIT_TICKS = 100;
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

	/** A ray cursor has moved, a ray is under way, or the commit table exists. */
	public static boolean started(int ray, double t, boolean committing) {
		return ray > 0 || t >= 0 || committing;
	}

	public static boolean boxesOverlap(double ax, double ay, double az, double ar,
			double bx, double by, double bz, double br) {
		return Math.abs(ax - bx) <= ar + br && Math.abs(ay - by) <= ar + br && Math.abs(az - bz) <= ar + br;
	}

	public static boolean shipWaitOver(long now, long created) {
		return now - created > SHIP_WAIT_TICKS;
	}

	/**
	 * BLAST-2 (user 10-27 "要等5分钟才能等到破坏造成伤害"; latest.log 14:02-14:23): blasts queued in earlier sessions came out of the save and
	 * were applied 750k-2.8M ticks after they went off, asking chunk leases far away and holding newer blasts on the same node back by age.
	 * A blast still queued this long after it went off is dropped.
	 */
	public static final long STALE_TICKS = 24_000L;
	/** BLAST-2: an older overlapping blast stuck this long (waiting, no progress) no longer holds a newer one back. */
	public static final long HOLD_TICKS = 200L;
	/** BLAST-2: the queue runs late once its oldest due blast has waited this long; the tick budget then rises in steps. */
	public static final long LATE_TICKS = 100L;
	public static final long CATCH_UP_MAX_NANOS = 10_000_000L;

	public static boolean stale(long now, long created) {
		return now - created > STALE_TICKS;
	}

	/** An older blast that has been stuck since {@code stalledSince} (or -1: making progress) still holds newer ones back. */
	public static boolean holds(long now, long stalledSince) {
		return stalledSince < 0 || now - stalledSince <= HOLD_TICKS;
	}

	/**
	 * The tick budget while the queue runs late: at least 2 ms more per LATE_TICKS the oldest due blast has waited, up to
	 * CATCH_UP_MAX_NANOS (the 2 ms floor of a lagging tick spread one salvo over minutes); never below {@code base}.
	 */
	public static long catchUp(long base, long lateTicks) {
		if (lateTicks < LATE_TICKS) return base;
		long floor = Math.min(CATCH_UP_MAX_NANOS, 2_000_000L * (1 + lateTicks / LATE_TICKS));
		return Math.max(base, floor);
	}

	/** Longest a ray can still carry energy, including the directional boost. */
	public static double maxRayTravel(double power, double directional) {
		double gain = 1.0 + Math.min(1.0, Math.abs(directional));
		return power * gain / 0.65 + 1.0;
	}

	public static boolean knownSchema(int schema) {
		return schema == 1 || schema == 2;
	}
}
