package com.yourname.radaraddon.destruction;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-key log throttle for terminal refusal lines (user 11-02: refused R-37M bursts left no line at all). Keys are a
 * fixed set of reason strings, so the map stays tiny; wall-clock based, so nothing needs clearing on a world change.
 * Returns the number of lines swallowed since the last allowed one (0..), or -1 when this line must be dropped.
 */
public final class DiagThrottle {
	public static final long WINDOW_MS = 1000L;
	private static final ConcurrentHashMap<String, long[]> LAST = new ConcurrentHashMap<>();

	private DiagThrottle() {}

	public static long allow(String key) {
		return allow(key, System.currentTimeMillis());
	}

	static long allow(String key, long nowMs) {
		long[] s = LAST.computeIfAbsent(key, k -> new long[] {Long.MIN_VALUE / 2, 0L});
		synchronized (s) {
			if (nowMs - s[0] < WINDOW_MS) {
				s[1]++;
				return -1L;
			}
			long dropped = s[1];
			s[0] = nowMs;
			s[1] = 0L;
			return dropped;
		}
	}
}
