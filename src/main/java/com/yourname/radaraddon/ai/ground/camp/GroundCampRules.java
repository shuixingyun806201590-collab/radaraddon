package com.yourname.radaraddon.ai.ground.camp;

/**
 * GV-5 L8 constants: when a campaign T-72 platoon becomes a real VS tank and when it goes back to a virtual unit, the live cap, the
 * virtual march speed and the main-thread budgets of the ground AI (PL-007 invariant 2). One instance per server (public fields so the
 * offline bench can mutate one rule). Pure Java, no Minecraft references. Top-level class.
 */
public final class GroundCampRules {
	/** A platoon whose leader has a player within this horizontal distance (m) becomes real (sense range 700–900 m, GV-4). */
	public double liveNear = 800.0;
	/** A real platoon with every member farther than this from every player for {@link #farHoldTicks} goes back to virtual. */
	public double liveFar = 1100.0;
	public int farHoldTicks = 600;
	/** No virtualisation within this many ticks of a hit, or while any member fights (GV-4 modes ENGAGE…SEARCH). */
	public int keepAfterHitTicks = 600;
	/** Real tanks on the server at once (spark gate: 8 tanks, MSPT +3 ms) and builds in flight (GroundTankSpawner.MAX_ACTIVE 4). */
	public int maxLive = 8, maxBuilding = 2;
	/** Platoon size (GV-2 formation: 1 leader + up to 3 followers). */
	public int platoonMax = 4;
	/** Virtual march speed m/s on a road / cross-country (the real tank: 10 m/s march, 6 m/s patrol, GroundTacRules). */
	public double virtualRoad = 8.0, virtualOff = 4.0;
	/** Virtual column: followers this far behind each other along the route (GV-2 column 15 m). */
	public double columnGap = 15.0;
	/** Road-graph waypoint spacing and snap distance for the virtual march (GroundRoadGraph.waypoints). */
	public double marchStep = 40.0, marchSnap = 400.0;
	/** A build that fails waits this long (ticks, doubling up to {@link #retryMax}) before the platoon tries again. */
	public int retryBase = 100, retryMax = 2400;
	/**
	 * GV-8 turret breaker: this many builds in a row whose hull was made but whose turret would not assemble (no tank bound in between)
	 * pause ground AI like {@code ground_ai 0} (static T-72 blocks) for {@link #turretPauseBase} ticks, doubling per trip up to
	 * {@link #turretPauseMax}; a failure that repeats on every tank is not retried every few seconds.
	 */
	public int turretTripFails = 3, turretPauseBase = 12000, turretPauseMax = 72000;
	/** Spawn spot search round the virtual position: rings every {@link #spotStep} m out to {@link #spotRings}, 8 bearings a ring. */
	public double spotStep = 6.0;
	public int spotRings = 4;
	/** Live tanks never spawn closer than this to another tank / build (m). */
	public double spotGap = 12.0;
	/** A live unit whose hull cannot be found this long after a reload goes back to virtual (ticks). */
	public int attachGraceTicks = 200;
	/** Main thread: GV-2 nav wall-clock cap for all tanks together (ns/tick, PL-007: 1 ms) and the GV-4 line-of-sight quota. */
	public long navNanosPerTick = 1_000_000L;
	public int raysPerTick = 8, coarsePerTick = 64;
	/** Friendly-contact radius for the GV-2 local planner (m). */
	public double contactRange = 150.0;
	/** Targets are gathered round the platoon's home within this reach (m): the garrison does not chase a player across the map. */
	public double senseReach = 1400.0;
	/** Seconds between road-net refreshes per zone (GroundRoadNet.refresh). */
	public int roadRefreshTicks = 200;

	/** Spawn search: the i-th candidate offset {dx, dz} round the wanted point (0 = the point itself), or null past the last ring. */
	public double[] spotOffset(int i) {
		if (i == 0) return new double[] {0.0, 0.0};
		int ring = (i - 1) / 8 + 1, k = (i - 1) % 8;
		if (ring > spotRings) return null;
		double a = k * Math.PI / 4.0 + (ring % 2 == 0 ? Math.PI / 8.0 : 0.0), r = ring * spotStep;
		return new double[] {Math.sin(a) * r, Math.cos(a) * r};
	}

	public int spotCandidates() {
		return 1 + spotRings * 8;
	}
}
