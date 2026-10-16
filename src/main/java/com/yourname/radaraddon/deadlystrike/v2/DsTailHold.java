package com.yourname.radaraddon.deadlystrike.v2;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * J1 tail chase timer: how long an enemy has stayed in my tail cone without a break.
 * Keyed by (my ship, enemy ship); a gap longer than {@link #GAP_TICKS} restarts the count.
 * Pure state, no Minecraft types. Cleared on server stop.
 */
public final class DsTailHold {
	/** Longer than the sense refresh interval, so a normal refresh cadence is not a break. */
	public static final long GAP_TICKS = 40;
	private static final int SWEEP_ABOVE = 256;

	/** value: {since, last} */
	private static final ConcurrentHashMap<Long, ConcurrentHashMap<Long, long[]>> HOLD = new ConcurrentHashMap<>();

	private DsTailHold() {
	}

	/** @return ticks the enemy has been continuously in the cone (0 on the first sighting, -1 when not in cone). */
	public static long update(long self, long enemy, boolean inCone, long now) {
		ConcurrentHashMap<Long, long[]> mine = HOLD.computeIfAbsent(self, k -> new ConcurrentHashMap<>());
		if (!inCone) {
			mine.remove(enemy);
			return -1;
		}
		long[] e = mine.get(enemy);
		if (e == null || now < e[1] || now - e[1] > GAP_TICKS) {
			e = new long[] {now, now};
			mine.put(enemy, e);
		}
		e[1] = now;
		return now - e[0];
	}

	/** Drop my stale entries (enemies not seen in the cone for a while); occasionally sweep dead owners. */
	public static void prune(long self, long now) {
		ConcurrentHashMap<Long, long[]> mine = HOLD.get(self);
		if (mine != null) {
			mine.values().removeIf(e -> now < e[1] || now - e[1] > GAP_TICKS);
			if (mine.isEmpty()) HOLD.remove(self, mine);
		}
		if (HOLD.size() > SWEEP_ABOVE) {
			for (Iterator<Map.Entry<Long, ConcurrentHashMap<Long, long[]>>> it = HOLD.entrySet().iterator(); it.hasNext(); ) {
				ConcurrentHashMap<Long, long[]> m = it.next().getValue();
				m.values().removeIf(e -> now < e[1] || now - e[1] > GAP_TICKS);
				if (m.isEmpty()) it.remove();
			}
		}
	}

	public static int size() {
		return HOLD.size();
	}

	public static void clearAll() {
		HOLD.clear();
	}
}
