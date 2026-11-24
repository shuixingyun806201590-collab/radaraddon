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
	public final java.util.LinkedHashSet<Long> sentColoured = new java.util.LinkedHashSet<>();
	public static final int SENT_KEPT = 4096;
	public final DhGroundTruthCache.Pushes pushes = new DhGroundTruthCache.Pushes();
	public int truthCursor;

	public void sent(long key) {
		sentColoured.remove(key);
		sentColoured.add(key);
		if (sentColoured.size() > SENT_KEPT) {
			java.util.Iterator<Long> it = sentColoured.iterator();
			it.next();
			it.remove();
		}
	}
	/** The world (its name, hashed) the tiles in `ready` are of; another world, and they are dropped. */
	public volatile int world;
	/** FAR-MESH: whether its client last asked with colour codes (the mesh) or without (the boxes); tiles kept for later go as that. */
	public volatile boolean colours;
	/** DhGroundAhead: where the player (or its ship) was at the last look, when (ns), and its way (blocks a second). Server thread. */
	public double lastX = Double.NaN, lastZ, wayX, wayZ;
	/** The camera its mesh client last told (v4), and when (ns; 0: never): preferred to the player's own place. */
	public double camX, camY, camZ, camWayX, camWayZ;
	public long camAt;
	public long lastAt;
	/**
	 * DH-B2-P2 (container diagnosis 11-23): tiles asked for over the allowance or the room for tiles in the making, kept in the
	 * order asked and worked out as soon as there is room (server thread). They were dropped, and the client asked again only
	 * four seconds later: a strip of land a kilometre long where only that tile was to be drawn stayed bare meanwhile.
	 */
	public final java.util.ArrayDeque<Long> later = new java.util.ArrayDeque<>();
	/** Tile key to when it was first kept (ns). */
	public final java.util.HashMap<Long, Long> laterKeys = new java.util.HashMap<>();
	public static final int LATER_MOST = 1024;
	/**
	 * ns: kept longer than this, a tile is dropped when its turn comes (AIRC review 11-23: first in, first out, a server that
	 * falls behind would work out what was asked first, by then behind a fast aircraft, before what is near it now; the client
	 * asks again, by the lane it has then).
	 */
	public static final long LATER_LONGEST = 3_000_000_000L;

	/** Kept for later; false when that is full (dropped, as before). */
	public boolean later(long key, boolean front, long now) {
		if (laterKeys.containsKey(key)) return true;
		if (laterKeys.size() >= LATER_MOST) return false;
		laterKeys.put(key, now);
		if (front) this.later.addFirst(key);
		else this.later.addLast(key);
		return true;
	}

	/** The next tiles to try again, up to `n`, those kept too long left out (counted in `stale[0]`). */
	public long[] next(int n, long now, long[] stale) {
		long[] out = new long[n];
		int k = 0;
		while (k < n && !this.later.isEmpty()) {
			long key = this.later.pollFirst();
			Long since = laterKeys.remove(key);
			if (since != null && now - since > LATER_LONGEST) {
				stale[0]++;
				continue;
			}
			out[k++] = key;
		}
		return java.util.Arrays.copyOf(out, k);
	}
}
