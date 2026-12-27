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
	public String binding;
	public int kind;
	public double x, y, z, vx, vy, vz, radius;
	/** Tick of the first / last own observation (position fix), and of the last confirmed own line of sight. */
	public long firstSeen, lastSeen = Long.MIN_VALUE, losTick = Long.MIN_VALUE, losCheckTick = Long.MIN_VALUE;
	public int losState = LOS_UNKNOWN;
	/** Tick since which the target has been about still (speed under GroundTacRules.stillSpeed); -1 when moving. */
	public long stillSince = -1;
	public boolean shared;
	/** GV-21 P3: the last tick a mate's fix was merged into this track (MIN = never). */
	public long sharedTick = Long.MIN_VALUE;
	public boolean used;
	/** Shots this vehicle fired at it (report / replay). */
	public int shots;

	/** GV-13: our own line of sight was clear at the tick of the last fix (it was in plain sight when it was last there). */
	public boolean fixVisible;
	/**
	 * GV-14: last tick the crew SAW it (a visual fix; {@code lastSeen} also counts heard / smoke-tracked fixes), the last fix was only heard
	 * (approximate: drive / look there, never fire), and the last tick its candidate was in this vehicle's feed (sense bookkeeping).
	 */
	public long seenTick = Long.MIN_VALUE;
	/**
	 * GV-18: its last shot heard / seen (the candidate's firedTick) and the shortest gap between two of its shots so far (ticks; −1 = not
	 * two yet) — its rate of fire: a gun that fires only when it sees us shows longer gaps between its quickest ones.
	 */
	public long lastFiredTick = Long.MIN_VALUE, fireGap = -1;
	public boolean heard;
	public long obsTick = Long.MIN_VALUE;

	public void clear() {
		binding = null;
		lastFiredTick = Long.MIN_VALUE;
		fireGap = -1;
		fixVisible = false;
		seenTick = Long.MIN_VALUE;
		heard = false;
		obsTick = Long.MIN_VALUE;
		used = false;
		shared = false;
		sharedTick = Long.MIN_VALUE;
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
		// GV-14: and the fix must be a visual one (a heard / smoke-tracked fix never lays the gun)
		return losState == LOS_CLEAR && losTick != Long.MIN_VALUE && now - losTick <= holdTicks && seenTick != Long.MIN_VALUE && now - seenTick <= holdTicks;
	}

	/**
	 * GV-14: how long the track lives without a fix (ticks): {@code memoryTtl}; with vision on, a target only heard / reported (never seen)
	 * long enough to close with it ({@code cueLost}) and start the search, and one seen standing still {@code stillMemory} × longer — a gun
	 * that stood there is remembered there (bench tac_break_dry: forgot the gun behind its wall after 30 s, patrolled back into its fire).
	 */
	public int ttl(GroundTacRules r) {
		if (!r.vision) return r.memoryTtl;
		if (seenTick == Long.MIN_VALUE) return Math.max(r.memoryTtl, r.cueLost + 2 * r.sensePeriod);
		return stillSince >= 0 ? r.memoryTtl * r.stillMemory : r.memoryTtl;
	}

	/** GV-14: the crew has seen it at least once (a heard / reported / shared-only track has not). */
	public boolean everSeen() {
		return seenTick != Long.MIN_VALUE;
	}
}
