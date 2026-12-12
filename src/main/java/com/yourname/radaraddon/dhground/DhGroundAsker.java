package com.yourname.radaraddon.dhground;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/** PL-024 B: one player that asks the server for rough ground: what is ready to be sent to it, what is still being worked out for it, and its allowance. */
public final class DhGroundAsker {
	public final DhGroundBudget budget = new DhGroundBudget();
	/** Filled by the threads that work tiles out, emptied by the server's tick. */
	public final ConcurrentLinkedQueue<DhGroundTile> ready = new ConcurrentLinkedQueue<>();
	public final AtomicInteger waiting = new AtomicInteger();
	/** FAR-MESH truth: the coloured tiles sent it lately (the latest SENT_KEPT), read again for truth while near; sent again when they gain. Server thread. */
	public static final int SENT_KEPT = 4096;
	public final DhGroundTruthCache.Pushes pushes = new DhGroundTruthCache.Pushes();
	public int truthCursor;
	// Server thread only. Both scans use logical indices from oldest to newest.
	private final java.util.HashSet<Long> sentKeys = new java.util.HashSet<>();
	private long[] order;
	private int first;
	int sentCount() { return sentKeys.size(); }
	long sentAt(int index) { return order[(first + index) % SENT_KEPT]; }
	void clearSent() {
		sentKeys.clear();
		first = 0;
	}

	public void sent(long key) {
		if (order == null) order = new long[SENT_KEPT];
		int size = sentKeys.size();
		if (!sentKeys.add(key)) {
			// Locate the resend from both ends and shift the shorter side.
			// Refreshing the oldest entry only advances the ring head.
			int left = 0, right = size - 1;
			while (sentAt(right) != key && sentAt(left) != key) {
				left++;
				right--;
			}
			if (sentAt(right) == key) {
				for (int i = right; i < size - 1; i++)
					order[(first + i) % SENT_KEPT] = sentAt(i + 1);
			} else {
				for (int i = left; i > 0; i--)
					order[(first + i) % SENT_KEPT] = sentAt(i - 1);
				first = (first + 1) % SENT_KEPT;
			}
			size--;
		} else if (size == SENT_KEPT) {
			sentKeys.remove(order[first]);
			first = (first + 1) % SENT_KEPT;
			size--;
		}
		order[(first + size) % SENT_KEPT] = key;
	}
	/** The world (its name, hashed) the tiles in `ready` are of; another world, and they are dropped. */
	public volatile int world;
	/** Identity of this session's terrain, not just its dimension hash (same dimension/seed can belong to a new server). */
	public volatile Object terrainWorld;
	/** FAR-MESH: whether its client last asked with colour codes (the mesh) or without (the boxes); tiles kept for later go as that. */
	public volatile boolean colours;
	/** DhGroundAhead: where the player (or its ship) was at the last look, when (ns), and its way (blocks a second). Server thread. */
	public double lastX = Double.NaN, lastZ, wayX, wayZ;
	/** The camera its mesh client last told (v4), and when (ns; 0: never): preferred to the player's own place. */
	public double camX, camY, camZ, camWayX, camWayZ;
	public long camAt;
	public long lastAt;
	/**
	 * FAR-MESH throughput (11-24): what it asked for and is not being made yet, best first by where its camera is now
	 * ({@link DhGroundQueue}; it replaces the first-in first-out line of tiles kept for later, DH-B2-P2).
	 */
	public final DhGroundQueue queue = new DhGroundQueue();
	/** Tiles being made that are to go to it when done (one answer each, however often it asks meanwhile). */
	public final java.util.Set<Long> awaiting = java.util.concurrent.ConcurrentHashMap.newKeySet();
	/** Tile threads now taking from its queue (at most the pool's threads). */
	public final AtomicInteger takers = new AtomicInteger();
	/** FM2-1b: true columns to send it (by place), oldest first; where its lately sent tiles' columns are read from next. Server thread. */
	public final java.util.LinkedHashSet<Long> columnsToSend = new java.util.LinkedHashSet<>();
	public int heightCursor;
}

