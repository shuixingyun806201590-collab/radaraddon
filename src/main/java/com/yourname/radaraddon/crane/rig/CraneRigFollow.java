package com.yourname.radaraddon.crane.rig;

/**
 * RIG-S2 (user 11-10 "跟着走呗"; RIG-S1 evidence: the user's server ran at TPS 12): the client's crane joints follow the
 * server's progress instead of running at 20 Hz on their own. Before, the client stepped its servos every client tick
 * while a slow server stepped fewer; between the joint packets (every 40 server ticks while moving) the client ran
 * ahead and the next packet pulled it back - forward, back, forward ("伸缩臂来回抽搐").
 * <p>
 * Now each crane packet carries the server's game time ({@code Gt}). From the packets of every crane this client sees,
 * {@link #pace} measures the server's pace (server ticks per client tick, a little low on purpose: {@link #BIAS}). Per
 * crane a prediction of the server ({@code shadow}) restarts from each packet, waits {@link #DELAY_TICKS}, then steps
 * at that pace, never farther than {@link #CAP_TICKS} of travel from the packet's values (what the server can do before
 * it sends again). The shown servo follows the prediction ({@link CraneRigServo#follow}): forward along its way at up
 * to {@link #CATCH_UP} times its speed, holding (never stepping back) while the prediction is behind it; a packet
 * re-snaps it only past {@link #CAP_TICKS} of travel more than the old threshold (lost sync). A packet shows
 * the server as it was when sent; the prediction restarts there, so the shown crane runs one trip (plus the delay)
 * behind the server and reaches a stall when the server's stop packet arrives, not before.
 * <p>
 * Client only, render / client thread; pure (no game classes). The server steps its servo as before. Top-level class.
 */
public final class CraneRigFollow {

	/** No server time in the packet (an older server): pace unknown. */
	public static final long NO_TIME = Long.MIN_VALUE;
	/**
	 * Ticks the prediction waits after a packet: absorbs packet jitter (±50 ms, 2 ticks) and the client taking a packet
	 * at its next tick (1) so a stall is not overshot; 3 left no room at the start of a move (offline, TPS 12).
	 */
	public static final int DELAY_TICKS = 4;
	/** The shown servo catches up with the prediction at up to this many times its speed. */
	public static final double CATCH_UP = 2.0;
	/** = CraneBaseBlockEntity.SYNC_TICKS: the server sends at least this often (its ticks) while a joint moves. */
	public static final int CAP_TICKS = 40;
	/** The measured pace times this: an underestimate is caught up smoothly, an overestimate overshoots a stall. */
	public static final double BIAS = 0.95;
	public static final double PACE_MIN = 0.05;
	/** Samples closer than this (client ticks) do not measure; older than {@link #STALE_TICKS} start over. */
	public static final double SAMPLE_MIN_TICKS = 5.0, STALE_TICKS = 60.0 * 20.0;
	private static final double NANOS_PER_TICK = 50_000_000.0;

	// the server's pace, shared by every crane on this client (the server ticks all of them alike)
	private static long refGt = NO_TIME, refNanos;
	private static double sumServer, sumClient;
	private static double pace = BIAS;

	/** Measured world motion of the base. A vertical leap or a full chunk transition
     * invalidates old render positions for every part, including non-ticking sections. */
    public static boolean rapid(long gap,double dx,double dy,double dz,boolean crossed) {
        return gap!=1 || crossed || Math.abs(dy)>.48 || dx*dx+dy*dy+dz*dz>1.44;
    }

    /** Only consecutive confirmed outliers count. Unloaded or unverified bases pass a negative reach. */
    public static int drift(int prior,double distanceSquared,double reach) {
        double limit=reach+12;
        return reach>=0 && distanceSquared>limit*limit ? prior+1 : 0;
    }

    /** The ordinary first validation is at tick 20. A VMod copy may still be
     * waiting for its original UUID to be remapped at the new base. */
    public static boolean unclaimed(int loadedTicks,boolean pendingCopy) {
        return loadedTicks>=(pendingCopy ? 100 : 20);
    }

    private CraneRigServo shadow;
	private int wait;

	/**
	 * A joint packet: {@code server} (the joints as sent; kept as the prediction, the caller does not use it again),
	 * {@code gt} the server's game time in it, {@code nanos} when it arrived (System.nanoTime on the client).
	 */
	public void onPacket(CraneRigServo server, long gt, long nanos) {
		pace(gt, nanos);
		boolean continuous = shadow != null && shadow.size()==1 && server.size()==1
                && shadow.wraps(0) && server.wraps(0)
                && CraneRigMath.wrap(shadow.target(0)-shadow.value(0))
                * CraneRigMath.wrap(server.target(0)-server.value(0))>0;
        shadow = server;
		shadow.capFromHere(CAP_TICKS);
		wait = continuous ? 0 : DELAY_TICKS;
	}

	/** One client tick of {@code shown}: the prediction steps, the shown servo follows it. */
	public void tick(CraneRigServo shown) {
		CraneRigServo s = shadow;
		if (s == null || s.size() != shown.size()) {
			shown.step();
			return;
		}
		if (wait > 0) {
			wait--;
		} else {
			s.step(pace);
		}
		shown.followSlack(CAP_TICKS);
		shown.follow(s, CATCH_UP);
	}

	/** The server's measured pace (server ticks per client tick, biased low, at most 1). */
	public static double pace() {
		return pace;
	}

	/**
	 * One sample: server time {@code gt} seen at {@code nanos}. Paired with the reference sample (at least
	 * {@link #SAMPLE_MIN_TICKS} earlier), the server ticks over the client ticks between them go into decaying sums.
	 */
	static void pace(long gt, long nanos) {
		if (gt == NO_TIME) {
			return;
		}
		if (refGt == NO_TIME) {
			refGt = gt;
			refNanos = nanos;
			return;
		}
		double ticks = (nanos - refNanos) / NANOS_PER_TICK;
		long dg = gt - refGt;
		if (dg <= 0L || ticks > STALE_TICKS || ticks < 0.0 || dg > 4.0 * ticks + 4.0) {
			// a new level or server, a long gap, or nonsense: start over from this sample
			refGt = gt;
			refNanos = nanos;
			sumServer = sumClient = 0.0;
			return;
		}
		if (ticks < SAMPLE_MIN_TICKS) {
			return;
		}
		sumServer = sumServer * 0.5 + dg;
		sumClient = sumClient * 0.5 + ticks;
		pace = Math.max(PACE_MIN, Math.min(1.0, BIAS * sumServer / sumClient));
		refGt = gt;
		refNanos = nanos;
	}

	/** Forget the pace (tests; a new connection starts over by itself: its game time is not after the old one's). */
	static void resetPace() {
		refGt = NO_TIME;
		refNanos = 0L;
		sumServer = sumClient = 0.0;
		pace = BIAS;
	}
}
