package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L5: one remembered target of a ground AI vehicle (world frame, metres, ticks). Positions are the last observation extrapolated
 * by {@link #predict}; {@code losTick} is the last tick a line of sight from this vehicle's gun was confirmed (coarse heightmap pass +
 * block ray), {@code losState} the latest verdict. A track another platoon member reported carries {@code shared = true}: its position
 * may be used to drive toward, never to fire at (firing needs this vehicle's own confirmed line of sight). Top-level data class.
 */
public final class GroundTrack {
	public static final int FOOT = 0, VEHICLE = 1, SHIP = 2, HELI = 3;
	public static final int LOS_UNKNOWN = 0, LOS_CLEAR = 1, LOS_BLOCKED = 2;
	public long id;
	public int kind;
	public double x, y, z, vx, vy, vz, radius;
	/** Tick of the first / last own observation (position fix), and of the last confirmed own line of sight. */
	public long firstSeen, lastSeen = Long.MIN_VALUE, losTick = Long.MIN_VALUE, losCheckTick = Long.MIN_VALUE;
	public int losState = LOS_UNKNOWN;
	/** Tick since which the target has been about still (speed under GroundTacRules.stillSpeed); -1 when moving. */
	public long stillSince = -1;
	public boolean shared;
	public boolean used;
	/** Shots this vehicle fired at it (report / replay). */
	public int shots;

	/** GV-13: our own line of sight was clear at the tick of the last fix (it was in plain sight when it was last there). */
	public boolean fixVisible;

	public void clear() {
		fixVisible = false;
		used = false;
		shared = false;
		lastSeen = Long.MIN_VALUE;
		losTick = Long.MIN_VALUE;
		losCheckTick = Long.MIN_VALUE;
		losState = LOS_UNKNOWN;
		stillSince = -1;
		shots = 0;
		firstSeen = 0;
	}

	public double speed() {
		return Math.sqrt(vx * vx + vz * vz);
	}

	/** Age of the last position fix in ticks. */
	public long age(long now) {
		return lastSeen == Long.MIN_VALUE ? Long.MAX_VALUE : now - lastSeen;
	}

	/** Predicted position at {@code now}: last fix + velocity × age, capped at {@code maxLeadTicks} of dead reckoning. */
	public void predict(long now, int maxLeadTicks, double[] out) {
		double dt = Math.min(Math.max(0, age(now)), maxLeadTicks) / 20.0;
		out[0] = x + vx * dt;
		out[1] = y + vy * dt;
		out[2] = z + vz * dt;
	}

	/** Line of sight confirmed within {@code holdTicks}. */
	public boolean visible(long now, int holdTicks) {
		// GV-13: a clear line to where the track WAS is not seeing it — a destroyed hull's old spot stayed "visible" and drew two more
		// rounds 5 and 22 s after it died (bench tac_duel_open): the fix must be fresh too
		return losState == LOS_CLEAR && losTick != Long.MIN_VALUE && now - losTick <= holdTicks && lastSeen != Long.MIN_VALUE && now - lastSeen <= holdTicks;
	}
}
