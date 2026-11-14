package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4: what one AI tank carries between ticks: its tracks (L5) and the tactical state (L6). Pure data; the planner mutates it.
 * Top-level class.
 */
public final class GroundMemory {
	public final GroundTrack[] tracks;
	/** Primary target (track id, 0 = none) and when it was chosen. */
	public long targetId;
	public long targetSince = -1;
	public GroundMode mode = GroundMode.IDLE;
	public long modeSince = -1;
	/** Firing position being driven to / held (NaN = none), its hull-down flag, shots fired from it and when it was chosen. */
	public double firePosX = Double.NaN, firePosZ = Double.NaN;
	public boolean firePosHullDown;
	public int shotsAtPos;
	public long firePosTick = -1;
	/** GV-20: when a hurt hull began hiding for want of a hull-down spot (Long.MIN_VALUE = not hiding); a new hit restarts it. */
	public long hideSince = Long.MIN_VALUE;
	/** Goal last handed to the navigation (NaN = none). */
	public double goalX = Double.NaN, goalZ = Double.NaN;
	/** Search: where the lost target was last predicted and since when the search runs. */
	public double searchX, searchZ;
	public long searchSince = -1, searchArrived = -1;
	/** GV-14: the ring round the search spot — point reached so far, when it was started, bearing of the first point. */
	public int searchStep;
	public long searchStepTick, searchReachedTick = -1;
	public double searchBase;
	/** The firing position was chosen under the flank rule (a follower re-searches when the rule starts to apply). */
	public boolean firePosFlank;
	/** Report: planning ticks a shot was withheld for a mate in the lane. */
	public int laneBlocks;
	/** GV-16: why the last plan with a target did not fire ("" = it fired / no target): the in-game "held without a shot" evidence. */
	public String fireGate = "";
	/** Patrol angle round home (rad); march waypoint index along the road route. */
	public double patrolAngle;
	public int marchIdx = -1;
	public double[] marchX = new double[0], marchZ = new double[0];
	public double marchGoalX = Double.NaN, marchGoalZ = Double.NaN;
	/** Flank side (+1 right of the leader–target line, −1 left), chosen once per engagement. */
	public int flankSide;
	/** GV-17 fight on the move: side of the last weave leg (±1, 0 = none yet) and legs taken. */
	public int weaveSide, weaves;
	/** GV-17: tick the current weave leg was chosen (the firing spot is a weave leg while firePosTick == weaveTick). */
	public long weaveTick = Long.MIN_VALUE;
	/** GV-18: since when the line of sight to where target {@code emptyTarget} should be is clear and it is not seen (−1 = not). */
	public long emptySince = -1, emptyTarget;
	/** GV-18: tick of the previous hit taken and the last tick two hits came within outgunTicks (Long.MIN_VALUE = never). */
	public long hitPrevTick = Long.MIN_VALUE, outgunTick = Long.MIN_VALUE;
	/** Last tick the planner ran, and the fire-position search count (report). */
	public long lastPlanTick = -1;
	public int scoots, firePosSearches, shots;
	/** Report: ticks spent engaging and hull-down while engaging. */
	public int engageTicks, hullDownTicks;
	/** Last sense tick this vehicle ran (phase by id). */
	public long lastSenseTick = Long.MIN_VALUE;
	// ---- GV-11 crew ----
	/** Smoke salvos thrown (of {@code rules.smokeCharges}) and when the last one went. */
	public int smokeUsed;
	public long lastSmokeTick = Long.MIN_VALUE;
	/** Last hit the planner has reacted to (picture hitTick) and hits counted. */
	public long lastHitSeen = Long.MIN_VALUE;
	public int hitsTaken;
	/** Track repair: ticks of work done toward {@code rules.repairTicks}; repairs finished. */
	public int repairProgress, repairs;
	/** Break contact: the cover spot (NaN = not breaking), the threat it hides from, when it started / the hull got there; count. */
	public double breakX = Double.NaN, breakZ = Double.NaN, breakThreatX, breakThreatZ;
	public long breakSince = -1, breakSafeSince = -1, breakSearchTick = Long.MIN_VALUE;
	/** The break spot is terrain cover (false = only "away from the threat"; searched again every searchRetry ticks). */
	public boolean breakCover;
	public int breaks;
	/** Report: planning ticks with fire into smoke allowed, firing-position moves round a smoke screen. */
	public int smokeFire, smokeFlanks;
	/** Threat-aware routing: the last danger disc handed to the nav (rate limit). */
	public double avoidX = Double.NaN, avoidZ = Double.NaN;
	/** Where the last hit was taken, not yet handed to the nav as a kill zone (laid once the hull has left it; NaN = none pending). */
	public double killX = Double.NaN, killZ = Double.NaN;
	public long avoidTick = Long.MIN_VALUE;

	public boolean breaking() {
		return !Double.isNaN(breakX);
	}

	public void clearBreak() {
		breakX = Double.NaN;
		breakZ = Double.NaN;
		breakSince = -1;
		breakSafeSince = -1;
		breakCover = false;
		backCommit = false;
	}

	public GroundMemory(int maxTracks) {
		tracks = new GroundTrack[Math.max(1, maxTracks)];
		for (int i = 0; i < tracks.length; i++) tracks[i] = new GroundTrack();
	}

	public GroundTrack track(long id) {
		if (id == 0) return null;
		for (GroundTrack t : tracks) if (t.used && t.id == id) return t;
		return null;
	}

	public GroundTrack target() {
		return track(targetId);
	}

	/** A free slot, or the oldest track when full. */
	public GroundTrack allocate(long id, long now) {
		GroundTrack oldest = null;
		for (GroundTrack t : tracks) {
			if (!t.used) {
				t.clear();
				t.used = true;
				t.id = id;
				t.firstSeen = now;
				return t;
			}
			if (oldest == null || t.lastSeen < oldest.lastSeen) oldest = t;
		}
		oldest.clear();
		oldest.used = true;
		oldest.id = id;
		oldest.firstSeen = now;
		return oldest;
	}

	public void setMode(GroundMode m, long now) {
		if (mode != m) {
			mode = m;
			modeSince = now;
		}
	}

	/** GV-11 angled stance: which side of the threat bearing the nose is held (+1 / −1, 0 = not chosen; reset with the firing position). */
	public int angleSide;
	/** Report: planning ticks the hull backed out. */
	public int backTicks;
	/**
	 * GV-11: the current move (to a break / scoot spot) is made backing out — decided once when the spot is chosen (re-deciding every tick
	 * flipped between backing and turning, the hull stood still), dropped after {@code backStall} ticks without getting closer.
	 */
	public boolean backCommit;
	public long backSince = -1;
	public double backBest;

	public void clearFirePos() {
		firePosApproach = false;
		angleSide = 0;
		backCommit = false;
		firePosX = Double.NaN;
		firePosZ = Double.NaN;
		firePosHullDown = false;
		firePosFlank = false;
		shotsAtPos = 0;
		firePosTick = -1;
	}

	public boolean hasFirePos() {
		return !Double.isNaN(firePosX);
	}

	// ---- GV-12 approach to engage ----
	/** The firing position came from the search round the target (driving there = closing with the enemy); approaches made (report). */
	/** GV-13 report: tracks dropped because they vanished in plain sight (destroyed). */
	public int vanished;
	/** GV-21 P3: the last track this crew judged destroyed and when (for the platoon net); kills mates reported that dropped our track. */
	public long killedId, killedTick = Long.MIN_VALUE;
	public int killsShared;
	/** GV-21 P3 flank: since when the flank found no spot (MIN = not waiting); the target a flank gave up on, until when. */
	public long flankWait = Long.MIN_VALUE, flankBanId, flankBanUntil = Long.MIN_VALUE;
	public int flankGiveUps, flankStreets;
	/** GV-13 reload cover: last round fired (tick), the turret-down spot backed into while reloading (NaN = none), cycles / ticks hidden. */
	public long lastShotTick = Long.MIN_VALUE;
	public double peekX = Double.NaN, peekZ = Double.NaN;
	public long peekShot = Long.MIN_VALUE;
	public int peeks, peekTicks;
	/** GV-21: HE rounds into a just-hidden person's cover - this hide (its last line-of-sight tick), how many so far, all, the last tick. */
	public long suppressEpisode = Long.MIN_VALUE, lastSuppressTick = Long.MIN_VALUE;
	public int suppressCount, suppressShots, coaxRounds;
	/** GV-21: where the HE goes (the hidden person's likely spot). */
	public double suppressX, suppressY, suppressZ;
	/** GV-21: where we last saw the target from (its id, the tick), the answer owed to a hit taken loaded, and counters. */
	public double seenX = Double.NaN, seenZ = Double.NaN;
	public long seenTarget, seenTick = Long.MIN_VALUE, answerHit = Long.MIN_VALUE, rePeekTick = Long.MIN_VALUE, seenLos = Long.MIN_VALUE;
	public int rePeeks, answers, limitMoves;
	/** GV-21: since when the gun reports its limit with the target in sight. */
	public long limitSince = Long.MIN_VALUE;
	public boolean firePosApproach;
	/** GV-14: range of the approach spot from the target, and when the approach was last looked at again. */
	public double firePosRange;
	public long approachRetryTick = Long.MIN_VALUE;
	public int approaches;
	/** Closest the hull has come to the approach spot and when (a stall, not the clock, makes it re-search). */
	public double approachBest;
	public long approachBestTick;
	/** Spots the nav could not reach (ring of 4): skipped by the searches until {@code unreachUntil}. */
	public final double[] unreachX = new double[4], unreachZ = new double[4];
	public final long[] unreachUntil = {Long.MIN_VALUE, Long.MIN_VALUE, Long.MIN_VALUE, Long.MIN_VALUE};
	public int unreachNext, unreachable;

	// ---- GV-14 vision ----
	/** Awareness being built up per candidate not yet spotted (id, 0..1, last tick it changed); a small ring, oldest slot reused. */
	public final long[] awId = new long[16];
	public final double[] aw = new double[16];
	public final long[] awTick = new long[16];
	/** Commander's look and the turret's scan bearing (nav convention; NaN = none), the scan sector index and since when. */
	public double cmdLook = Double.NaN, scanBearing = Double.NaN;
	public int scanIdx = -1;   // the first sector looked at is the axis itself
	public long scanTick = Long.MIN_VALUE;
	/** Report: candidates spotted, heard fixes, smoke-tracked fixes, line-of-sight checks spent on spotting. */
	public int spotted, heardFixes, thermalFixes, spotChecks;

	/** Awareness slot of candidate {@code id} (allocated on first use when {@code make}); −1 = none. */
	public int awSlot(long id, boolean make) {
		int free = -1, oldest = 0;
		for (int i = 0; i < awId.length; i++) {
			if (awId[i] == id && id != 0) return i;
			if (awId[i] == 0 && free < 0) free = i;
			if (awTick[i] < awTick[oldest]) oldest = i;
		}
		if (!make) return -1;
		int s = free >= 0 ? free : oldest;
		awId[s] = id;
		aw[s] = 0.0;
		awTick[s] = Long.MIN_VALUE;
		return s;
	}

	public void markUnreachable(double x, double z, long until) {
		unreachX[unreachNext] = x;
		unreachZ[unreachNext] = z;
		unreachUntil[unreachNext] = until;
		unreachNext = (unreachNext + 1) % unreachX.length;
		unreachable++;
	}
}
