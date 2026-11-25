package com.yourname.radaraddon.dhground;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * FAR-MESH server throughput (11-24, user: "moving, the fine tiers never came"): the tiles one mesh client asked for and that
 * are not being made yet, worked out best first by where its camera is NOW, not in the order they were asked. No game types
 * (tools/ai/farmesh_flow runs it as it is, flying).
 * <p>
 * What it replaces (DhGroundAsker.later and the tile threads' plain queue), measured on the flow bench at 120 m/s: asks over
 * the allowance went to the back of a first-in first-out line and were dropped as kept too long when their turn came; the
 * client asked them again four seconds on, found still in the line and passed over; what reached the threads was worked out
 * in the order asked, however far behind the camera by then: half the tiles made never reached the screen, the near tiers
 * starved.
 * <ul>
 * <li>Rank (smaller first): the tile's distance from where the camera will be shortly (its way, LEAD seconds on), in tile
 * sizes of its own tier. The rings are a tier's cells times the same count wide, so every tier's ring spans the same ranks:
 * a near fine tile and a far coarse one of the same share of the screen weigh alike, and a stand-in a tier up (the client
 * asks one where nothing is had) comes before the four it stands in for. (Flow bench, 120 m/s with the threads behind:
 * near tiles in front counted half, or a quarter, or the coarse tiers put back, the near ring came out coarser, 1.1 to
 * 6.3 tiers against 0.53: the stand-ins it is drawn from meanwhile waited.)</li>
 * <li>Withdrawn, not dropped: a tile no longer within the reach its tier was asked at (the farthest of that tier the client
 * asked lately, and one tile more), or not asked again for STALE_NS (the client asks again every 4 s while it still wants
 * one), is taken off: the client no longer wants it.</li>
 * <li>The allowance is spent when a tile is taken to be worked out, not when it is asked for: an ask never waits in a line
 * only to be thrown away.</li>
 * <li>At most MOST kept; past that the worst ranked go (counted).</li>
 * </ul>
 * Thread-safe (the tile threads take; the server thread asks and ticks).
 */
public final class DhGroundQueue {
	public static final long NONE = Long.MIN_VALUE;
	public static final int MOST = 4096;
	/** ns: a tile not asked again for this long is taken off (the client asks again after 4 s while it still wants it). */
	public static final long STALE_NS = 10_000_000_000L;
	/** s: the camera's way looked ahead by this (the client's own asking order looks 3 s on). */
	public static final double LEAD = 2.0;

	private static final class Entry {
		long asked;
		final long first;

		Entry(long now) {
			asked = first = now;
		}
	}

	private final Map<Long, Entry> pending = new HashMap<>();
	private final DhGroundBudget budget = new DhGroundBudget();
	/** The farthest (blocks, the larger axis) a tile of each tier was asked at from the camera lately, slowly forgotten. */
	private final double[] reach = new double[DhGroundTile.TIERS];
	private double camX = Double.NaN, camZ, wayX, wayZ;
	private long lastTick;
	/** A reach kept this much a second (1% a second: a ring that shrinks, the camera climbing, is followed within a minute; meanwhile STALE_NS takes off what is not asked again). */
	static final double REACH_KEPT = 0.99;
	/** The allowance (tiles a second) and what is in the bucket to begin with. */
	public volatile int perSecond = 200, first = 200;
	/** Counts: taken off as no longer wanted; dropped past MOST; kept so far (asked and not had); taken to be made. */
	public long withdrawn, overflow, kept, taken;
	/** Told of each tile taken off (the flow bench: was it still wanted?); null: nobody. */
	public java.util.function.LongConsumer onWithdraw;
	/** Kept too long: never now (taken off when no longer wanted instead); for the status line, as before. */
	public final long stale = 0;

	/** The camera its client told with its latest ask (blocks; way in blocks a second). */
	public synchronized void camera(double x, double z, double vx, double vz, long now) {
		camX = x;
		camZ = z;
		wayX = Double.isFinite(vx) ? vx : 0;
		wayZ = Double.isFinite(vz) ? vz : 0;
	}

	/** Asked (again): kept until taken or withdrawn. */
	public synchronized void ask(long key, long now) {
		int t = DhGroundTile.keyTier(key);
		if (t < 0 || t >= DhGroundTile.TIERS) return;
		if (!Double.isNaN(camX)) {
			double d = away(key, camX, camZ);
			reach[t] = Math.max(d, reach[t]);
		}
		Entry e = pending.get(key);
		if (e != null) {
			e.asked = now;
			return;
		}
		if (pending.size() >= MOST && !dropWorst(key)) {
			overflow++;
			return;
		}
		pending.put(key, new Entry(now));
		kept++;
	}

	/** Is this tile waiting here? */
	public synchronized boolean has(long key) {
		return pending.containsKey(key);
	}

	public synchronized int size() {
		return pending.size();
	}

	/** The best ranked tile, taken off and the allowance spent; NONE when there is none or the allowance is spent for now. */
	public synchronized long take(long now) {
		// (the allowance first: with none left, the ranking is not gone through)
		if (pending.isEmpty() || !budget.take(now, perSecond, first)) return NONE;
		long best = NONE;
		double bestRank = Double.MAX_VALUE;
		long bestFirst = Long.MAX_VALUE;
		for (Map.Entry<Long, Entry> e : pending.entrySet()) {
			double r = rank(e.getKey());
			if (r < bestRank || r == bestRank && e.getValue().first < bestFirst) {
				best = e.getKey();
				bestRank = r;
				bestFirst = e.getValue().first;
			}
		}
		pending.remove(best);
		taken++;
		return best;
	}

	/** Server tick: tiles no longer wanted taken off; the reaches forgotten slowly (by time, not by asks: the stand-ins a tier up, asked near, are not to shrink that tier's reach). */
	public synchronized void tick(long now) {
		if (lastTick != 0 && now > lastTick) {
			double f = Math.pow(REACH_KEPT, (now - lastTick) / 1e9);
			for (int t = 0; t < reach.length; t++) reach[t] *= f;
		}
		lastTick = now;
		for (Iterator<Map.Entry<Long, Entry>> it = pending.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, Entry> e = it.next();
			if (now - e.getValue().asked > STALE_NS || gone(e.getKey())) {
				it.remove();
				withdrawn++;
				if (onWithdraw != null) onWithdraw.accept(e.getKey());
			}
		}
	}

	/** Everything kept let go (another world). */
	public synchronized void clear() {
		pending.clear();
		java.util.Arrays.fill(reach, 0);
	}

	/** Past the reach its tier is asked at, by a tile more: the camera has left it behind. */
	boolean gone(long key) {
		if (Double.isNaN(camX)) return false;
		int t = DhGroundTile.keyTier(key);
		return reach[t] > 0 && away(key, camX, camZ) > reach[t] + DhGroundTile.size(t);
	}

	/** Smaller first: distance from where the camera will be, in its tier's tile sizes. */
	double rank(long key) {
		if (Double.isNaN(camX)) return 0;
		int t = DhGroundTile.keyTier(key);
		double cx = DhGroundTile.centre(t, DhGroundTile.keyX(key)), cz = DhGroundTile.centre(t, DhGroundTile.keyZ(key));
		double ax = camX + wayX * LEAD, az = camZ + wayZ * LEAD;
		return Math.max(Math.abs(cx - ax), Math.abs(cz - az)) / DhGroundTile.size(t);
	}

	/** Room for `key` by dropping the worst ranked, if that is worse than it. */
	private boolean dropWorst(long key) {
		long worst = NONE;
		double worstRank = -1;
		for (long k : pending.keySet()) {
			double r = rank(k);
			if (r > worstRank) {
				worst = k;
				worstRank = r;
			}
		}
		if (worst == NONE || worstRank <= rank(key)) return false;
		pending.remove(worst);
		overflow++;
		return true;
	}

	private static double away(long key, double x, double z) {
		int t = DhGroundTile.keyTier(key);
		return Math.max(Math.abs(DhGroundTile.centre(t, DhGroundTile.keyX(key)) - x), Math.abs(DhGroundTile.centre(t, DhGroundTile.keyZ(key)) - z));
	}
}
