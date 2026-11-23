package com.yourname.radaraddon.campaign;

import java.util.HashMap;
import java.util.Map;

/**
 * CAMP-PERF (spark 11-23: CampaignTerrain.generator 5-6 s a minute on the server thread, callers not known): how long the
 * server thread spends asking the world generator for heights, by who asked. No game types (tools/ai/test_campaign_perf.py
 * runs it). Fed on each such call ({@link CampaignTerrain}); every REPORT ns, when more than LOUD ns were spent, one line names the
 * callers that spent most, so the next log the user sends says where to cut.
 */
public final class CampaignGenClock {
	public static final long REPORT = 60_000_000_000L, LOUD = 1_000_000_000L;
	private final Map<String, long[]> by = new HashMap<>();
	private long since = Long.MIN_VALUE, total, calls;
	/** This tick's time (ns) and which tick it is. */
	private long tick = Long.MIN_VALUE, tickNanos;

	/** One call that took `nanos`, from `caller`, in tick `gameTime`, at `now` (ns). Returns a line to log, or null. */
	public String add(long now, long gameTime, long nanos, String caller) {
		if (gameTime != tick) {
			tick = gameTime;
			tickNanos = 0;
		}
		tickNanos += nanos;
		if (since == Long.MIN_VALUE) since = now;
		total += nanos;
		calls++;
		long[] c = by.computeIfAbsent(caller, k -> new long[2]);
		c[0] += nanos;
		c[1]++;
		if (now - since < REPORT) return null;
		String line = total > LOUD ? line(now) : null;
		by.clear();
		since = now;
		total = calls = 0;
		return line;
	}

	/** Time (ns) spent so far in tick `gameTime`. */
	public long tickNanos(long gameTime) {
		return gameTime == tick ? tickNanos : 0;
	}

	private String line(long now) {
		StringBuilder sb = new StringBuilder(String.format(java.util.Locale.ROOT, "[CampaignTerrain] the world generator took %d ms of the server thread in the last %d s (%d heights); most by:",
			total / 1_000_000, (now - since) / 1_000_000_000L, calls));
		by.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(4)
			.forEach(e -> sb.append(String.format(java.util.Locale.ROOT, " %s %d ms/%d", e.getKey(), e.getValue()[0] / 1_000_000, e.getValue()[1])));
		return sb.toString();
	}

	/** Who called, two frames out of CampaignTerrain ("Class.method<Class.method"). */
	public static String caller() {
		return StackWalker.getInstance().walk(s -> {
			String[] two = new String[2];
			int[] n = {0};
			s.filter(f -> !f.getClassName().endsWith(".CampaignTerrain") && !f.getClassName().endsWith(".CampaignGenClock"))
				.limit(2).forEach(f -> {
					String c = f.getClassName();
					two[n[0]++] = c.substring(c.lastIndexOf('.') + 1) + "." + f.getMethodName();
				});
			return n[0] == 0 ? "?" : n[0] == 1 ? two[0] : two[0] + "<" + two[1];
		});
	}
}
