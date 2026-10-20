package com.yourname.radaraddon.deadlystrike.learn;

/** One recorded step. The proposal and the launch that actually ran are separate. */
public final class DsLearnTransition {

	public final long decisionId;
	public final long tick;
	public final DsLearnObs obs;
	public final DsRuleAction proposed;
	public final boolean executed;
	public final int spawned;
	public final long shotId;
	public DsLearnKind outcome;

	public DsLearnTransition(long decisionId, long tick, DsLearnObs obs, DsRuleAction proposed, boolean executed,
			int spawned, long shotId, DsLearnKind outcome) {
		this.decisionId = decisionId;
		this.tick = tick;
		this.obs = obs;
		this.proposed = proposed;
		this.executed = executed;
		this.spawned = spawned;
		this.shotId = shotId;
		this.outcome = outcome == null ? DsLearnKind.UNKNOWN : outcome;
	}
}
