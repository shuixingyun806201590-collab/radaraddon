package com.yourname.radaraddon.deadlystrike.learn;

/** A pilot's revocable authority to fire in exactly one world session. */
public final class DsLearnLease {
	final Object world;
	final DsLearnSession session;
	final long shipId;
	final DsRuleSchedule schedule = new DsRuleSchedule();
	DsLearnEpisode episode;
	boolean live = true;

	DsLearnLease(Object world, DsLearnSession session, long shipId) {
		this.world = world;
		this.session = session;
		this.shipId = shipId;
	}
}
