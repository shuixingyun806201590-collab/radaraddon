package com.yourname.radaraddon.vehicle.wheel;

import java.util.HashMap;
import java.util.Map;

/**
 * TR-4 → GV-5 hook: which ships have a track row that no longer drives (belt broken / thrown, or the sprocket shot away). The row
 * leader ({@link TrackBlockEntity#stepRow}) reports when its row changes between driving and not driving; the ground AI reads
 * {@link #disabled} each tick instead of inferring it from stuck events. Server thread only; the ground AI clears a ship when it lets the
 * hull go ({@link #forget}) and everything on server stop. Top-level class, no lambdas.
 */
public final class TrackRowWatch {
	/** ship id → (row leader BlockPos.asLong → row does not drive). */
	private static final Map<Long, Map<Long, Boolean>> ROWS = new HashMap<>();

	private TrackRowWatch() {
	}

	/** A row leader on ship {@code shipId} changed state ({@code disabled} = broken / thrown / no sprocket). */
	public static void report(long shipId, long rowKey, boolean disabled) {
		if (shipId <= 0) return;
		Map<Long, Boolean> m = ROWS.get(shipId);
		if (m == null) {
			if (!disabled) return;
			m = new HashMap<>();
			ROWS.put(shipId, m);
		}
		if (disabled) m.put(rowKey, Boolean.TRUE);
		else {
			m.remove(rowKey);
			if (m.isEmpty()) ROWS.remove(shipId);
		}
	}

	/** Rows of this ship that do not drive (0 = all drive or nothing known). */
	public static int disabled(long shipId) {
		Map<Long, Boolean> m = ROWS.get(shipId);
		return m == null ? 0 : m.size();
	}

	/** GV-11: the row leader keys ({@code BlockPos.asLong}, shipyard) of this ship's rows that do not drive; empty when none. */
	public static long[] rows(long shipId) {
		Map<Long, Boolean> m = ROWS.get(shipId);
		if (m == null || m.isEmpty()) return new long[0];
		long[] out = new long[m.size()];
		int i = 0;
		for (Long k : m.keySet()) out[i++] = k;
		return out;
	}

	public static void forget(long shipId) {
		ROWS.remove(shipId);
	}

	public static void clear() {
		ROWS.clear();
	}
}
