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
	 * BLAST-3: a job waiting on a terrain chunk renews its EVENT leases this often. AmmoChunkLeases drops an owner 40 ticks after its
	 * last request; a waiting job used to renew only when the scheduler reached it again (queue/8 ticks: 250 with 2000 queued), so its
	 * chunk loaded, unloaded and never stayed loaded long enough (latest.log 10-27: blasts settled 750k-2.8M ticks late).
	 */
	public static final long LEASE_RENEW_TICKS = 20;
	/**
	 * BLAST-3: jobs left from the save that hold chunk leases at once, per dimension; the rest wait their turn in queue order (2000 of
	 * them each loading a 5x5 ticket square at once would stall the server). Blasts of this session always lease, as before.
	 */
	public static final int MAX_LEASING_JOBS = 16;
	/** BLAST-3: a parked job from the save checks its chunk every this many ticks (a power of two), staggered by arrival. */
	public static final int PARK_POLL = 8;

	/** Longest a ray can still carry energy, including the directional boost. */
	public static double maxRayTravel(double power, double directional) {
		double gain = 1.0 + Math.min(1.0, Math.abs(directional));
		return power * gain / 0.65 + 1.0;
	}

	/**
	 * BLAST-6 wedge (user 10-30 "破坏和造成伤害的线程又卡死…重启能解决"): a job that waits this many ticks in a row without one step of
	 * progress is expired: what it still cannot reach (an unloaded chunk or ship, a missing dimension, a refused lease) is skipped and
	 * counted, and it finishes. Every wait was unbounded before, and a started job holds every later overlapping blast (F1), so one stuck
	 * job froze a whole battle area until restart. {@code -Dradaraddon.destructionStallSeconds} (default 60, 0 = off);
	 * {@code /radar_destruction timeout} changes it for the session.
	 */
	private static volatile int stallTicks = initialStallTicks();
	/** BLAST-6: watchdog period; a WARN when jobs are queued but none progressed for as long. */
	public static final int WATCH_TICKS = 1200;

	private static int initialStallTicks() {
		try {
			return Math.max(0, Integer.parseInt(System.getProperty("radaraddon.destructionStallSeconds", "60").trim())) * 20;
		} catch (NumberFormatException e) {
			return 60 * 20;
		}
	}

	public static int stallTicks() {
		return stallTicks;
	}

	public static void setStallSeconds(int seconds) {
		stallTicks = Math.max(0, seconds) * 20;
	}

	/** The wait that began at {@code since} (Long.MIN_VALUE: not waiting) has run out; never with the timeout off. */
	public static boolean stallOver(long now, long since) {
		return stallTicks > 0 && since != Long.MIN_VALUE && now - since >= stallTicks;
	}

	public static boolean knownSchema(int schema) {
		return schema == 1 || schema == 2;
	}
}
