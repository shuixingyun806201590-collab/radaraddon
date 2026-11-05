package com.yourname.radaraddon.ai.ground.camp;

/**
 * GV-5 L8 lifecycle rules of one campaign T-72 (pure decisions; the game-side {@code CampaignGroundTanks} applies them to the campaign
 * unit and the world, the offline bench applies them to a stand-in world with save / load). The unit's saved state that matters here:
 * the hull id ({@code shipId}, LIVE), {@code gvTel} (turret), {@code gvBuild} (hull of a build in flight), the hold task (broken track)
 * and the wreck marker. Invariants these rules keep (bench-checked): a unit holds at most one hull; a LIVE unit is re-attached after a
 * load and never built again; a hull nobody holds is deleted (a build cut off by a stop, a build that finished after the platoon went
 * virtual); a static T-72 block is never left beside a real tank; a kill lays exactly one wreck. Top-level class.
 */
public final class GroundCampLedger {
	/** {@link #reload} answers. */
	public static final int ATTACH = 0, WAIT = 1, TO_VIRTUAL = 2;
	/** {@link #buildDone} answers. */
	public static final int BIND = 0, DELETE = 1, DELETE_RETRY = 2;

	private GroundCampLedger() {
	}

	/**
	 * A LIVE unit without a runtime (a reload): attach to its hull when it is there; wait up to {@code grace} ticks for a hull that has
	 * not loaded yet; a hull in another dimension (DIM-1) or one still missing after the grace → the unit goes virtual (nothing deleted).
	 *
	 * @param since tick the wait started (−1 = not waiting yet)
	 */
	public static int reload(boolean hullFound, boolean elsewhere, long since, long now, int grace) {
		if (hullFound && !elsewhere) return ATTACH;
		if (elsewhere) return TO_VIRTUAL;
		return since >= 0 && now - since >= grace ? TO_VIRTUAL : WAIT;
	}

	/** A saved {@code gvBuild} with no build in flight: the hull to delete (a build cut off by a stop), 0 = none. */
	public static long orphanHull(long gvBuild, long shipId, boolean buildInFlight) {
		if (gvBuild == 0 || buildInFlight || gvBuild == shipId) return 0L;
		return gvBuild;
	}

	/**
	 * A build ended: BIND the hull to the unit, or DELETE it (the unit died / its platoon went virtual / ground AI switched off meanwhile),
	 * or DELETE_RETRY (the build failed while still wanted: back off and build again).
	 */
	public static int buildDone(boolean ok, boolean alive, boolean platoonReal, boolean enabled) {
		boolean wanted = alive && platoonReal && enabled;
		if (ok && wanted) return BIND;
		return wanted ? DELETE_RETRY : DELETE;
	}

	/** Start a build for this unit now? Never for a LIVE unit, one with a hull id, one building, or one whose static block is still down. */
	public static boolean mayBuild(boolean alive, boolean live, long shipId, boolean building, boolean pendingMigration) {
		return alive && !live && shipId == 0 && !building && !pendingMigration;
	}

	/** Back to virtual only when no player is aboard the hull. */
	public static boolean mayVirtualize(boolean playerAboard) {
		return !playerAboard;
	}

	/** Static migration: the old {@code campaign_t72} block at the unit's pad comes off once its chunk is loaded (a wreck block stays). */
	public static boolean removeStaticBlock(boolean loaded, boolean isT72Block, boolean wreck) {
		return loaded && isT72Block && !wreck;
	}

	/** Lay the wreck block for this dead T-72? Once (the marker), and only for a tank run as ground AI (static ones turn their own block). */
	public static boolean layWreck(boolean alreadyLaid, boolean hadRuntime, long shipId, boolean groundMode, boolean pendingMigration) {
		if (alreadyLaid) return false;
		return hadRuntime || shipId != 0 || groundMode && !pendingMigration;
	}

	/** GV-8: the turret breaker opens on this failure ({@code turretFailsInRow} counts it; a bound tank resets it). */
	public static boolean turretTrips(GroundCampRules r, int turretFailsInRow) {
		return turretFailsInRow >= r.turretTripFails;
	}

	/** GV-8: how long ground AI pauses (static T-72s) when the breaker opens for the {@code trips}-th time in a row (0 = first). */
	public static long turretPause(GroundCampRules r, int trips) {
		return Math.min(r.turretPauseMax, (long) r.turretPauseBase << Math.min(4, Math.max(0, trips)));
	}

	/** Backoff after {@code fails} failed builds (ticks). */
	public static long retryDelay(GroundCampRules r, int fails) {
		return Math.min(r.retryMax, (long) r.retryBase << Math.min(5, Math.max(0, fails)));
	}
}
