package com.yourname.radaraddon.dhground;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/** PL-024 B: one player that asks the server for rough ground: what is ready to be sent to it, what is still being worked out for it, and its allowance. */
public final class DhGroundAsker {
	public final DhGroundBudget budget = new DhGroundBudget();
	/** Filled by the threads that work tiles out, emptied by the server's tick. */
	public final ConcurrentLinkedQueue<DhGroundTile> ready = new ConcurrentLinkedQueue<>();
	public final AtomicInteger waiting = new AtomicInteger();
	/** The world (its name, hashed) the tiles in `ready` are of; another world, and they are dropped. */
	public volatile int world;
	/**
	 * DH-B2-P2 (container diagnosis 11-23): tiles asked for over the allowance or the room for tiles in the making, kept in the
	 * order asked and worked out as soon as there is room (server thread). They were dropped, and the client asked again only
	 * four seconds later: a strip of land a kilometre long where only that tile was to be drawn stayed bare meanwhile.
	 */
	public final java.util.ArrayDeque<Long> later = new java.util.ArrayDeque<>();
	public final java.util.HashSet<Long> laterKeys = new java.util.HashSet<>();
	public static final int LATER_MOST = 1024;

	/** Kept for later; false when that is full (dropped, as before). */
	public boolean later(long key, boolean front) {
		if (laterKeys.contains(key)) return true;
		if (laterKeys.size() >= LATER_MOST) return false;
		laterKeys.add(key);
		if (front) this.later.addFirst(key);
		else this.later.addLast(key);
		return true;
	}
}
