package com.yourname.radaraddon.campaign;

/**
 * PERF-PHYS 11-06: what to do with a big campaign hull TAOV took back into its AI pool. TAOV's pool keeps the whole hull (blocks
 * included: a pooled hull comes back out "as the same ship", TaovAiBridge.purge) parked underground, still a VS ship (log: pooled
 * ship 159 still in VS's watched ships). A 7753-block warship pooled again and again left one such hull per cycle. A small pooled
 * hull is a cheap free slot TAOV reuses; a big one is a physics body nobody flies, so it is taken out of the pool and deleted.
 * <p>
 * SP-1: only hulls that were a campaign unit's when TAOV pooled them, only while TAOV still lists them as free (a hull TAOV handed
 * to one of its own AI meanwhile is TAOV's and left alone), never with a player aboard. Pure rule, no world types (offline test).
 */
public final class CampaignPoolPurge {
	private CampaignPoolPurge() {}

	/** Blocks from which a pooled campaign hull is purged (fighters 300-600, il-28 ~1500, xgetl 7753). */
	public static final int BIG_HULL = 2000;
	/** Ticks after the pooling before the check (TAOV's discard finishes in its own tick). */
	public static final long DELAY = 20;
	/** Ticks after which an entry that never qualified is forgotten. */
	public static final long GIVE_UP = 1200;

	public static final int WAIT = 0, PURGE = 1, DROP = 2;

	/** Worth queueing at all (hullBlocks: the unit's counted hull size; 0 = unknown, kept as before). */
	public static boolean worth(int hullBlocks) {
		return hullBlocks >= BIG_HULL;
	}

	/**
	 * @param shipExists   the VS ship is still there
	 * @param parked       TAOV lists it as a free pool slot right now
	 * @param heldByUnit   a campaign unit holds this ship id again (TAOV built one of ours on it)
	 * @param playerAboard a player stands on / sits in it
	 */
	public static int judge(long now, long queued, boolean shipExists, boolean parked, boolean heldByUnit, boolean playerAboard) {
		if (heldByUnit || (!shipExists && !parked)) return DROP;
        // A missing cached hull with a remaining pool record still needs confirmation/cleanup.
        // TaovAiBridge checks VS's complete table; UNKNOWN cannot remove the pool record.
		if (now - queued > GIVE_UP || now < queued) return DROP;
		if (now - queued < DELAY) return WAIT;
		if (!parked) return DROP; // TAOV gave it out again (its own AI): not ours any more
		if (playerAboard) return WAIT;
		return PURGE;
	}
}
