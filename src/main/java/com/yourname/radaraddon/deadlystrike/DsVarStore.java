package com.yourname.radaraddon.deadlystrike;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 每船三格变量 A/B/C。顶层类，和游标一起清。
 */
public final class DsVarStore {

	private static final ConcurrentHashMap<Long, float[]> VARS = new ConcurrentHashMap<>();

	private DsVarStore() {
	}

	public static float get(long shipId, int slot) {
		if (shipId <= 0L) {
			return 0.0f;
		}
		float[] row = VARS.get(shipId);
		if (row == null) {
			return 0.0f;
		}
		int i = slot < 0 ? 0 : slot % 3;
		return row[i];
	}

	public static void set(long shipId, int slot, float value) {
		if (shipId <= 0L) {
			return;
		}
		float[] row = VARS.get(shipId);
		if (row == null) {
			row = new float[3];
			VARS.put(shipId, row);
		}
		row[slot < 0 ? 0 : slot % 3] = Float.isFinite(value) ? value : 0.0f;
	}

	public static void clear(long shipId) {
		if (shipId <= 0L) {
			return;
		}
		VARS.remove(shipId);
	}
}
