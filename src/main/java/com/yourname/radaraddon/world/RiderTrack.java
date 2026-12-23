package com.yourname.radaraddon.world;

/**
 * VSPEED-2 ({@link RiderChunkGate}): where a player has been in the last second or so, and whether that is speed. No game
 * types (tools/ai/test_vspeed2_rider.py runs it as it is).
 * <p>
 * Speed is not the length of one tick's step. On the server a player's place follows its own packets and whatever
 * carries it, and goes back and forth between the two when the client is behind: steps of twenty blocks either way at
 * a ship's 20 m/s (seen in the container: such a player counted as fast), none at all for a tick or two at 250 m/s.
 * And one long step is a teleport. So: the way made over each of the last two stretches of HALF seconds or more, by the
 * clock, both long enough for the speed asked and both the same way. Back and forth cancels out; a teleport fills one
 * stretch only; ticks run one upon the other to catch up change nothing, the clock is what is read.
 */
public final class RiderTrack {
	private static final int KEPT = 32;
	/** ns: the least each of the two stretches is to span. */
	public static final long HALF = 200_000_000L;
	private static final long SPACING = 20_000_000L;
	private final long[] at = new long[KEPT];
	private final double[] xs = new double[KEPT], ys = new double[KEPT], zs = new double[KEPT];
	private int next, kept;
	private long now;
	private long viewUntil = Long.MIN_VALUE, viewUntilTick = Long.MIN_VALUE;
	private int slowViewTicks;
	/** The world (its key's hash) the places are in. */
	public int dimension;
	public int movingSeat = -1;
	private int lastCarriedSeat = -1;

	// The gate can follow the player for a while. A floor read may only follow the
	// actual carrier and must not inherit history from a different or missing mount.
	void sampleSeat(int seat, boolean carried) {
		movingSeat = carried ? seat : -1;
		if (carried || lastCarriedSeat != seat) lastCarriedSeat = movingSeat;
	}

	boolean floorGrace(int seat, int dim, long tick, int limit) {
		return seat >= 0 && lastCarriedSeat == seat && dimension == dim
				&& ownTick <= tick && ownTick >= tick - limit;
	}

	/** ns: when last seen carried fast as the gate has it (it runs on a while after), when last really so, when last too fast for new chunks. */
	public long gate = Long.MIN_VALUE / 2, fast = Long.MIN_VALUE / 2, tooFast = Long.MIN_VALUE / 2;
	/** The server ticks at which `gate` and `tooFast` were last set: a time that the server spends standing still does not run them out (see RiderChunkGate). */
	public long gateTick = Long.MIN_VALUE / 2, tooFastTick = Long.MIN_VALUE / 2;
	/** ns and tick: when a ship in motion was last seen to carry the player, at whatever speed. Its own reads do not wait then; nothing else changes. */
	public long own = Long.MIN_VALUE / 2, ownTick = Long.MIN_VALUE / 2;
	/** Was fast, has stopped, and the chunk under it has not been there since: see RiderChunkGate. */
	public boolean waitsForGround;
	/** That wait is for one that a ship carried slowly: kept open for its own reads only. */
	public boolean waitsOwnOnly;
	/** The place last added, and where vanilla has the player's view centred (chunks). */
	public double x, y, z;
	public int viewX, viewZ;
	private int brakeSeat = -1, highTicks, lowTicks;
	private boolean brakeArmed;
	private double priorVx, priorVy, priorVz;
	long brakeSampleTick = Long.MIN_VALUE / 2;
	private boolean brakeApproach;
	private double approachVx, approachVy, approachVz, leastSpeed2;
	private long priorVelocityTime;
	BrakeLead lead;
	private double brakingRate;
	boolean needsBrakePosition;
	boolean needsRecoveryPosition;
	double brakeWorldX, brakeWorldZ;
	long[] brakeColumns;
	int brakeColumnCount, brakeViewX, brakeViewZ;
	long brakeTraceUntil;

	boolean keepsApproach(long tick) {
		return brakeApproach && tick - brakeSampleTick <= 1;
	}

	/** Another world, or a new life: what was before says nothing. */
	public void forget() {
		kept = 0;
		waitsForGround = false;
		viewUntil = viewUntilTick = Long.MIN_VALUE;
		slowViewTicks = 0;
		gateTick = tooFastTick = ownTick = Long.MIN_VALUE / 2;
		own = Long.MIN_VALUE / 2;
		movingSeat = lastCarriedSeat = -1;
		brakeSeat = -1;
		brakeApproach = false;
		priorVelocityTime = 0;
		brakingRate = 0;
		needsBrakePosition = false;
		needsRecoveryPosition = false;
		lead = null;
		brakeColumnCount = 0;
		brakeTraceUntil = 0;
		highTicks = lowTicks = 0;
		brakeArmed = false;
	}

	double forwardBrakeDistance(int seat, double vx, double vz, double threshold) { return forwardBrakeDistance(seat,vx,0,vz,threshold); }

	double forwardBrakeDistance(int seat, double vx, double vy, double vz, double threshold) {
		if (seat < 0) {
			lead = null;
			return 0;
		}
		if (lead == null) {
			if (Math.hypot(Math.hypot(vx,vy), vz) < 1.5 * threshold) return 0;
			lead = new BrakeLead();
		}
		return lead.distance(seat, vx, vy, vz, threshold, now);
	}

	boolean beforeFullArea(int x, int z) {
		return BrakeLead.ahead(brakeWorldX, brakeWorldZ, priorVx, priorVz, x, z);
	}

	/** One opportunity during the linger, after a sustained fast ride and three physically slow ticks in the same seat. */
	boolean braking(int seat, double vx, double vz, double threshold, boolean lingering) {
		return braking(seat,vx,0,vz,threshold,lingering);
	}

	boolean braking(int seat, double vx, double vy, double vz, double threshold, boolean lingering) {
		if (seat != brakeSeat || seat < 0 || !Double.isFinite(vx) || !Double.isFinite(vy) || !Double.isFinite(vz)) {
			slowViewTicks = 0;
			brakeApproach = false;
			priorVelocityTime = 0;
			brakingRate = 0;
			brakeArmed = false;
			highTicks = lowTicks = 0;
			brakeSeat = seat;
			priorVx = vx;
			priorVy = vy;
			priorVz = vz;
			if (seat < 0 || !Double.isFinite(vx) || !Double.isFinite(vy) || !Double.isFinite(vz)) return false;
		}
		double speed2 = vx * vx + vy * vy + vz * vz, prior2 = priorVx * priorVx + priorVy * priorVy + priorVz * priorVz;
		double dt = (now - priorVelocityTime) / 1e9;
		if (priorVelocityTime != 0 && dt >= .01 && dt <= .25 && speed2 > 1 && prior2 > 1) {
			double rate = prior2 > speed2 ? Math.min(4, .5 * Math.log(prior2 / speed2) / dt) : 0;
			brakingRate += Math.min(1, dt / .15) * (rate - brakingRate);
		}
		priorVelocityTime = now;
		double dot = vx * priorVx + vy * priorVy + vz * priorVz;
		if (brakeApproach) {
			double forward = vx * approachVx + vy * approachVy + vz * approachVz;
			double original2 = approachVx * approachVx + approachVy * approachVy + approachVz * approachVz;
			if (speed2 > leastSpeed2 * 1.21 + 1 || (original2 >= 4 && speed2 >= 4
					&& (forward <= 0 || forward * forward < .25 * original2 * speed2))) {
				brakeApproach = false;
			}
			leastSpeed2 = Math.min(leastSpeed2, speed2);
		}
		priorVx = vx;
		priorVy = vy;
		priorVz = vz;
		if (speed2 >= threshold * threshold) {
			if (highTicks == 0) brakeArmed = false;
			if (highTicks < 40) highTicks++;
			if (highTicks == 40) brakeArmed = true;
			lowTicks = 0;
			return false;
		}
		highTicks = 0;
		if (!lingering || speed2 > prior2 * 1.05 + 1 || (prior2 >= 4 && speed2 >= 4 && (dot <= 0 || dot * dot < 0.25 * prior2 * speed2))) brakeArmed = false;
		if (!brakeArmed || speed2 >= 0.36 * threshold * threshold) {
			lowTicks = 0;
			return false;
		}
		if (++lowTicks < 3) return false;
		brakeArmed = false;
		brakeApproach = true;
		approachVx = vx;
		approachVy = vy;
		approachVz = vz;
		leastSpeed2 = speed2;
		return true;
	}

	/** Integrated travel under the measured recent fractional speed loss until both gate clocks expire. */
	double brakeTravel(double speed, double seconds) {
		if (speed < 2 || seconds <= 0) return 0;
		double duration = Math.min(2, seconds);
		double timeAtSpeed = brakingRate > .01 ? -Math.expm1(-brakingRate * duration) / brakingRate : duration;
		return Math.min(64, speed * timeAtSpeed);
	}

	boolean hasLead(int chunkX, int chunkZ) {
		double speed = Math.hypot(priorVx, priorVz);
		if (!Double.isFinite(brakeWorldX) || !Double.isFinite(brakeWorldZ) || speed < 2) return false;
		double forward = (chunkX * 16.0 + 8 - brakeWorldX) * priorVx
				+ (chunkZ * 16.0 + 8 - brakeWorldZ) * priorVz;
		// Use the closest edge along the heading; an adjacent chunk may begin only a fraction of a block away.
		double distanceToEdge = (forward - 8 * (Math.abs(priorVx) + Math.abs(priorVz))) / speed;
		return distanceToEdge >= Math.max(6, .15 * speed);
	}

	static int brakeChunk(double position, double direction, double distance) {
		return (int) Math.floor((position + direction * distance) / 16);
	}

	int recoveryChunk(boolean xAxis) {
		double speed = Math.hypot(priorVx, priorVz);
		// A natural level-31 centre covers two chunks to FULL. Keep today's feet inside that reach.
		double seconds = speed > 0 ? Math.min(1, 24 / speed) : 0;
		return (int) Math.floor(((xAxis ? brakeWorldX : brakeWorldZ) + seconds * (xAxis ? priorVx : priorVz)) / 16);
	}

	/**
	 * The player's place now. Kept for looking back at: one place in SPACING at the most, so that ticks run one upon the
	 * other do not push the half second that is looked back over out of what is kept.
	 */
	public void add(long now, double x, double z) {
		add(now,x,0,z);
	}

	public void add(long now, double x, double y, double z) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.now = now;
		if (kept > 0 && now - at[(next - 1 + KEPT) % KEPT] < SPACING) return;
		at[next] = now;
		xs[next] = x;
		ys[next] = y;
		zs[next] = z;
		next = (next + 1) % KEPT;
		if (kept < KEPT) kept++;
	}

	/** This earlier XZ hold affects only new view tickets. Keep the original 3D trigger for other systems. */
	void sampleView(double threshold, double vx, double vz, long tick, long lingerNs, int lingerTicks) {
		double horizontal = vx * vx + vz * vz;
		// A real occupied seat can confirm deceleration before position samples catch up.
		// Never delay a landing for the extra hold. The original 3D gate still has its own linger.
		if (threshold > 0 && brakeSeat >= 0 && horizontal + priorVy * priorVy < .36 * threshold * threshold)
			slowViewTicks = Math.min(3, slowViewTicks + 1);
		else slowViewTicks = 0;
		if (threshold <= 0 || slowViewTicks == 3) {
			viewUntil = viewUntilTick = Long.MIN_VALUE;
			return;
		}
		if ((Double.isFinite(horizontal) && horizontal >= threshold * threshold) || movingAt(threshold, true)) {
			viewUntil = now + lingerNs;
			viewUntilTick = tick + lingerTicks;
		}
	}

	boolean earlyView(long time, long tick) {
		return (time <= viewUntil || tick <= viewUntilTick) && !(needsRecoveryPosition && keepsApproach(tick));
	}

	/** Legacy 3D measurements allow a 20 percent tracking margin. */
	public boolean faster(double speed) {
		return movingAt(0.8 * speed, false);
	}

	private boolean movingAt(double need, boolean horizontal) {
		if (kept < 2) return false;
		int a = -1, b = -1;
		for (int i = 1; i <= kept; i++) {
			int k = (next - i + KEPT) % KEPT;
			if (a < 0) {
				if (now - at[k] >= HALF) a = k;
			} else if (at[a] - at[k] >= HALF) {
				b = k;
				break;
			}
		}
		if (b < 0) return false;
		double t1 = (now - at[a]) / 1.0e9, t2 = (at[a] - at[b]) / 1.0e9;
		double ax = x - xs[a], ay = horizontal ? 0 : y - ys[a], az = z - zs[a];
		double bx = xs[a] - xs[b], by = horizontal ? 0 : ys[a] - ys[b], bz = zs[a] - zs[b];
		double la = Math.sqrt(ax * ax + ay * ay + az * az), lb = Math.sqrt(bx * bx + by * by + bz * bz);
		return la >= need * t1 && lb >= need * t2 && ax * bx + ay * by + az * bz >= 0.5 * la * lb;
	}
}
