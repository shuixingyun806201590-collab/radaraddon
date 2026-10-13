package com.yourname.radaraddon.deadlystrike.learn;

/**
 * Game-side entry for the same observation and launch receipt the nose gun uses.
 * World reset, leftover projectile cleanup, and a live training session are not run here.
 */
public final class DsGameTrainAdapter {

	public static final String NOT_RUN = "live combat training is not run";

	private DsGameTrainAdapter() {
	}

	public static void held(DsLearnLease lease, long tick, DsLearnObs obs, DsRuleDecision decision) {
		DsLearnTrace.held(lease, tick, obs, decision);
	}

	public static void refused(DsLearnLease lease, long tick, DsLearnObs obs) {
		DsLearnTrace.refused(lease, tick, obs);
	}

	public static void fired(DsLearnLease lease, long tick, DsLearnObs obs, DsRuleDecision decision, int spawned) {
		DsLearnTrace.fired(lease, tick, obs, decision, spawned);
	}

	public static void rtb(DsLearnLease lease) { DsLearnTrace.rtb(lease); }

	public static void rtb(long shipId) {
		DsLearnTrace.rtb(shipId);
	}

	public static void unload(DsLearnLease lease, long tick) {
		DsLearnTrace.unload(lease, tick);
	}

	/** Discards only rounds this world already tracked, then opens a fresh session. */
	public static int reset(Object world, java.util.function.Consumer<java.util.UUID> discard) {
		int n = 0;
		for (java.util.UUID id : DsLearnTrace.bodies(world)) {
			if (discard != null) discard.accept(id);
			n++;
		}
		DsLearnPilot.close(world);
		DsLearnPilot.open(world);
		return n;
	}
}
