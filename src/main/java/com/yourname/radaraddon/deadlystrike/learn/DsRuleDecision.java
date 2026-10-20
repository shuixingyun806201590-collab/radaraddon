package com.yourname.radaraddon.deadlystrike.learn;

/** One scheduled rule choice. Top-level so a later tick caller does not load an inner class. */
public final class DsRuleDecision {

	public final long shipId;
	public final long gameTime;
	public final int generation;
	public final DsRuleAction action;
	/** False when this tick already stored a choice for the same generation. */
	public final boolean fresh;

	public DsRuleDecision(long shipId, long gameTime, int generation, DsRuleAction action, boolean fresh) {
		this.shipId = shipId;
		this.gameTime = gameTime;
		this.generation = generation;
		this.action = action;
		this.fresh = fresh;
	}
}
