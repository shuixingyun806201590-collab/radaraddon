package com.yourname.radaraddon.deadlystrike.v2;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Team fire window. First wait_salvo arms a countdown; open_window opens now.
 * After the open tick the flag stays true (fire anyway) until it expires.
 * Not saved; a new world must {@link #clear()}.
 */
public final class DsSalvoWindows {
	private static final ConcurrentHashMap<String, long[]> WINDOWS = new ConcurrentHashMap<>();
	private static final int MAX_WAIT = 100;
	private static final int FALLBACK = 600;

	private DsSalvoWindows() {
	}

	public static void arm(String teamKey, long now, double waitSec) {
		if (teamKey == null || teamKey.isBlank() || now == Long.MIN_VALUE) {
			return;
		}
		long[] have = WINDOWS.get(teamKey);
		if (have != null && now < have[1] + FALLBACK) {
			return;
		}
		int wait = (int) Math.round(waitSec * 20.0);
		if (wait < 1) wait = 1;
		if (wait > MAX_WAIT) wait = MAX_WAIT;
		WINDOWS.put(teamKey, new long[] {now + wait, now + wait + 40});
	}

	public static void open(String teamKey, long now, double durationSec) {
		if (teamKey == null || teamKey.isBlank() || now == Long.MIN_VALUE) {
			return;
		}
		int dur = (int) Math.round(durationSec * 20.0);
		if (dur < 10) dur = 10;
		if (dur > 1200) dur = 1200;
		WINDOWS.put(teamKey, new long[] {now, now + dur});
	}

	public static boolean inWindow(String teamKey, long now) {
		if (teamKey == null || teamKey.isBlank()) {
			return false;
		}
		long[] have = WINDOWS.get(teamKey);
		if (have == null) {
			return false;
		}
		if (now < have[0]) {
			return false;
		}
		if (now > have[1] + FALLBACK) {
			WINDOWS.remove(teamKey, have);
			return false;
		}
		return true;
	}

	public static void clear() {
		WINDOWS.clear();
	}
}
