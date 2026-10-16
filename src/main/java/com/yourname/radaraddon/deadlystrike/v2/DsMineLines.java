package com.yourname.radaraddon.deadlystrike.v2;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Team mine line. First fly_to_line freezes a ~2 km heading; not written to SavedData.
 */
public final class DsMineLines {
	public static final double LENGTH = 2000;
	public static final double LATERAL = 40;

	private static final ConcurrentHashMap<String, double[]> LINES = new ConcurrentHashMap<>();

	private DsMineLines() {
	}

	public static void freeze(String teamKey, int line, double ox, double oz, double hx, double hz) {
		if (teamKey == null || teamKey.isBlank() || line < 1) {
			return;
		}
		String k = key(teamKey, line);
		if (LINES.containsKey(k)) {
			return;
		}
		double h = Math.hypot(hx, hz);
		if (h < 1.0e-6) {
			hx = 0;
			hz = 1;
			h = 1;
		}
		hx /= h;
		hz /= h;
		LINES.put(k, new double[] {ox, oz, hx, hz, Double.NaN, Double.NaN});
	}

	public static boolean onLine(String teamKey, int line, double x, double z) {
		double[] row = LINES.get(key(teamKey, line));
		if (row == null) {
			return false;
		}
		double t = along(row, x, z);
		return t >= -8 && t <= LENGTH + 8 && Math.abs(lateral(row, x, z)) <= LATERAL;
	}

	public static int occupying(String teamKey, double x, double z) {
		if (teamKey == null || teamKey.isBlank()) {
			return 0;
		}
		for (var e : LINES.entrySet()) {
			if (!e.getKey().startsWith(teamKey + "#")) {
				continue;
			}
			int line = Integer.parseInt(e.getKey().substring(teamKey.length() + 1));
			if (onLine(teamKey, line, x, z)) {
				return line;
			}
		}
		return 0;
	}

	public static boolean spacingOk(String teamKey, int line, double x, double z, double spacing) {
		double[] row = LINES.get(key(teamKey, line));
		if (row == null || !onLine(teamKey, line, x, z)) {
			return false;
		}
		if (!Double.isFinite(row[4])) {
			return true;
		}
		double need = spacing > 1 ? spacing : 24;
		return Math.hypot(x - row[4], z - row[5]) >= need;
	}

	public static void markDrop(String teamKey, int line, double x, double z) {
		double[] row = LINES.get(key(teamKey, line));
		if (row == null) {
			return;
		}
		row[4] = x;
		row[5] = z;
	}

	public static double[] aim(String teamKey, int line, double x, double z) {
		double[] row = LINES.get(key(teamKey, line));
		if (row == null) {
			return null;
		}
		double t = Math.max(0, Math.min(LENGTH, along(row, x, z)));
		double nx = row[0] + row[2] * t;
		double nz = row[1] + row[3] * t;
		if (Math.hypot(x - nx, z - nz) < 12) {
			t = Math.min(LENGTH, t + 80);
			nx = row[0] + row[2] * t;
			nz = row[1] + row[3] * t;
		}
		return new double[] {nx, nz};
	}

	public static boolean frozen(String teamKey, int line) {
		return LINES.containsKey(key(teamKey, line));
	}

	public static void clear() {
		LINES.clear();
	}

	private static String key(String teamKey, int line) {
		return teamKey + "#" + line;
	}

	private static double along(double[] row, double x, double z) {
		return (x - row[0]) * row[2] + (z - row[1]) * row[3];
	}

	private static double lateral(double[] row, double x, double z) {
		return (x - row[0]) * (-row[3]) + (z - row[1]) * row[2];
	}
}
