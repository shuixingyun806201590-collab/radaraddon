package com.yourname.radaraddon.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PERF-4 census part B: who adds vanilla UNKNOWN tickets and who forces chunks (11-08 /radar_chunks: unknown +52514/min, forced
 * keeps 9777 holders alone, and neither says whose).
 * <ul>
 * <li>UNKNOWN: vanilla ServerChunkCache adds one on every main-thread getChunk(..., load = true) that misses its 4-entry cache, so a
 * plain getBlockState / getHeight / Forge's setPosRaw on any chunk shows up here. At most {@link #BUDGET} adds a second are sampled:
 * the stack is walked to the first class that is not Minecraft / Forge / Mixin / JDK / this census, and counted by class name, with
 * whether the chunk was already FULL ("ready": a cache miss, no load) or not (the read waited for a load or generation).</li>
 * <li>Forced: the forced tickets in each level grouped by 32x32-chunk region (a region file), with one sample chunk; the classes
 * that ask ServerLevel to force a chunk (add = true) from now on (mixin.perf.MixinServerLevelForcedCensus); and, since /forceload
 * query showed 17 saved chunks against 459 forced tickets (11-08), the sampled callers of every ticket add whose type is named
 * "forced" (vanilla FORCED put straight into the DistanceManager, or a mod's own type under that name, labelled apart).</li>
 * </ul>
 * Plain Java (no Minecraft types) so the arithmetic and the text are testable; the hooks only run while the census is on
 * ({@link ChunkTicketCensus#enabled()}). Counters reset on each report, as the census churn. Top-level, no inner classes.
 */
public final class ChunkTicketSources {
	/** Stack samples a second for UNKNOWN adds, and separately for forced-chunk calls. */
	static final int BUDGET = 20;
	static final int TOP = 10;
	/** Chunks per side of one forced-ticket region (32 = one region file). */
	static final int REGION = 32;

	private static final String[] SKIP_PREFIX = {
			"net.minecraft.", "net.minecraftforge.", "com.mojang.", "java.", "javax.", "jdk.", "sun.", "org.spongepowered.",
			"cpw.mods.", "it.unimi.", "com.google.", "org.apache.", "org.objectweb.",
			"com.yourname.radaraddon.world.ChunkTicketCensus", "com.yourname.radaraddon.world.ChunkTicketSources",
			"com.yourname.radaraddon.mixin.perf."};
	/** Vanilla classes that only pass a chunk read along: the vanilla fallback names the first frame after them. */
	private static final Set<String> PLUMBING = Set.of(
			"net.minecraft.server.level.DistanceManager", "net.minecraft.server.level.ChunkMap$DistanceManager",
			"net.minecraft.server.level.ServerChunkCache", "net.minecraft.server.level.ServerChunkCache$MainThreadExecutor",
			"net.minecraft.server.level.ChunkMap", "net.minecraft.server.level.ChunkHolder", "net.minecraft.server.level.ServerLevel",
			"net.minecraft.world.level.Level", "net.minecraft.world.level.LevelReader", "net.minecraft.world.level.BlockGetter",
			"net.minecraft.world.level.LevelAccessor", "net.minecraft.world.level.CollisionGetter",
			"net.minecraft.world.level.SignalGetter", "net.minecraft.world.level.BlockAndTintGetter",
			"net.minecraft.world.level.chunk.ChunkSource", "net.minecraft.util.thread.BlockableEventLoop",
			"net.minecraft.server.level.TicketType", "net.minecraft.server.level.Ticket");
	private static final StackWalker WALKER = StackWalker.getInstance();

	private static final Object LOCK = new Object();
	/** caller -> {sampled, of them not FULL yet}. */
	private static final Map<String, long[]> UNKNOWN = new HashMap<>();
	private static final Map<String, long[]> FORCED_CALLS = new HashMap<>();
	/** "caller" or "caller [type label]" -> {sampled} for ticket adds of a type named "forced". */
	private static final Map<String, long[]> FORCED_TICKETS = new HashMap<>();
	/** {seen, sampled, skipped by budget} for UNKNOWN adds; the same for forced-chunk calls. */
	private static final long[] UNKNOWN_TOTALS = new long[3], FORCED_TOTALS = new long[3], FORCED_TICKET_TOTALS = new long[3];
	/** Budget windows: {second, taken} for UNKNOWN adds, forced calls and forced ticket adds (each its own budget). */
	private static final long[] UNKNOWN_WINDOW = {Long.MIN_VALUE, 0}, FORCED_WINDOW = {Long.MIN_VALUE, 0},
			FORCED_TICKET_WINDOW = {Long.MIN_VALUE, 0};

	private ChunkTicketSources() {}

	/** An UNKNOWN ticket add was seen at {@code nowNanos}: true when it is inside this second's sample budget. */
	static boolean admitUnknown(long nowNanos) {
		synchronized (LOCK) {
			return admit(UNKNOWN_WINDOW, UNKNOWN_TOTALS, nowNanos);
		}
	}

	static boolean admitForced(long nowNanos) {
		synchronized (LOCK) {
			return admit(FORCED_WINDOW, FORCED_TOTALS, nowNanos);
		}
	}

	static boolean admitForcedTicket(long nowNanos) {
		synchronized (LOCK) {
			return admit(FORCED_TICKET_WINDOW, FORCED_TICKET_TOTALS, nowNanos);
		}
	}

	private static boolean admit(long[] window, long[] totals, long nowNanos) {
		totals[0]++;
		long second = Math.floorDiv(nowNanos, 1_000_000_000L);
		if (window[0] != second) {
			window[0] = second;
			window[1] = 0;
		}
		if (window[1] >= BUDGET) {
			totals[2]++;
			return false;
		}
		window[1]++;
		totals[1]++;
		return true;
	}

	/** One sampled UNKNOWN add by {@code caller}; {@code ready}: its chunk was already FULL (no load). */
	static void noteUnknown(String caller, boolean ready) {
		synchronized (LOCK) {
			long[] c = UNKNOWN.computeIfAbsent(caller, k -> new long[2]);
			c[0]++;
			if (!ready) c[1]++;
		}
	}

	static void noteForcedCall(String caller) {
		synchronized (LOCK) {
			FORCED_CALLS.computeIfAbsent(caller, k -> new long[2])[0]++;
		}
	}

	/** One sampled add of a "forced"-named ticket; {@code label} is the census name of its type ("forced" for vanilla's). */
	static void noteForcedTicket(String caller, String label) {
		String key = "forced".equals(label) ? caller : caller + " [" + label + "]";
		synchronized (LOCK) {
			FORCED_TICKETS.computeIfAbsent(key, k -> new long[2])[0]++;
		}
	}

	/** The calling class of the current stack (see {@link #callerOf}). Only called inside the budget. */
	static String callerNow() {
		List<String> names = WALKER.walk(s -> s.limit(64).map(StackWalker.StackFrame::getClassName).toList());
		return callerOf(names);
	}

	/**
	 * Innermost-first class names -> the first one that is not Minecraft / Forge / Mixin / JDK / the census. With none (a vanilla
	 * caller), "minecraft:" and the simple name of the first vanilla class past the chunk plumbing.
	 */
	static String callerOf(List<String> innermostFirst) {
		String vanilla = null;
		for (String n : innermostFirst) {
			if (n == null) continue;
			if (!skipped(n)) return n;
			if (vanilla == null && n.startsWith("net.minecraft.") && !PLUMBING.contains(n)) vanilla = n;
		}
		if (vanilla == null) return "minecraft:?";
		return "minecraft:" + vanilla.substring(vanilla.lastIndexOf('.') + 1);
	}

	private static boolean skipped(String className) {
		for (String p : SKIP_PREFIX) if (className.startsWith(p)) return true;
		return false;
	}

	/**
	 * Copy and reset (report time): totals {seen, sampled, over budget} of UNKNOWN adds, forced calls and forced ticket adds in [0],
	 * [1], [2]; the caller maps into the out maps. Server thread.
	 */
	static long[][] drain(Map<String, long[]> unknownOut, Map<String, long[]> forcedCallsOut, Map<String, long[]> forcedTicketsOut) {
		synchronized (LOCK) {
			for (Map.Entry<String, long[]> e : UNKNOWN.entrySet()) unknownOut.put(e.getKey(), e.getValue().clone());
			for (Map.Entry<String, long[]> e : FORCED_CALLS.entrySet()) forcedCallsOut.put(e.getKey(), e.getValue().clone());
			for (Map.Entry<String, long[]> e : FORCED_TICKETS.entrySet()) forcedTicketsOut.put(e.getKey(), e.getValue().clone());
			long[][] totals = {UNKNOWN_TOTALS.clone(), FORCED_TOTALS.clone(), FORCED_TICKET_TOTALS.clone()};
			UNKNOWN.clear();
			FORCED_CALLS.clear();
			FORCED_TICKETS.clear();
			java.util.Arrays.fill(UNKNOWN_TOTALS, 0);
			java.util.Arrays.fill(FORCED_TOTALS, 0);
			java.util.Arrays.fill(FORCED_TICKET_TOTALS, 0);
			return totals;
		}
	}

	/** Callers by count (ties by name), the first {@code n}. */
	static List<Map.Entry<String, long[]>> ranked(Map<String, long[]> by, int column, int n) {
		List<Map.Entry<String, long[]>> rows = new ArrayList<>();
		for (Map.Entry<String, long[]> e : by.entrySet()) if (e.getValue()[column] > 0) rows.add(e);
		rows.sort(Comparator.comparingLong((Map.Entry<String, long[]> e) -> -e.getValue()[column]).thenComparing(Map.Entry::getKey));
		return rows.subList(0, Math.min(n, rows.size()));
	}

	/** The UNKNOWN source lines: by all sampled adds, and by the ones whose chunk was not FULL (a load). */
	static void describeUnknown(List<String> lines, long[] totals, Map<String, long[]> by, double secs) {
		StringBuilder sb = new StringBuilder(String.format("unknown ticket sources: %d adds in %.0f s, %d sampled (max %d/s), %d over budget",
				totals[0], secs, totals[1], BUDGET, totals[2]));
		long loads = 0;
		for (long[] v : by.values()) loads += v[1];
		sb.append(" | top by samples:");
		appendRank(sb, ranked(by, 0, TOP), 0, 1);
		lines.add(sb.toString());
		StringBuilder sl = new StringBuilder("unknown ticket sources, chunk not FULL (a sync load): ").append(loads).append(" of ")
				.append(totals[1]).append(" samples | top:");
		appendRank(sl, ranked(by, 1, TOP), 1, -1);
		lines.add(sl.toString());
	}

	/** Forced-chunk callers since the last report (ServerLevel add = true). */
	static String describeForcedCalls(long[] totals, Map<String, long[]> by) {
		StringBuilder sb = new StringBuilder(String.format("forced chunk calls (add): %d, %d sampled, %d over budget | top:",
				totals[0], totals[1], totals[2]));
		appendRank(sb, ranked(by, 0, TOP), 0, -1);
		return sb.toString();
	}

	/** Callers of "forced"-named ticket adds (a mod's own type of that name shows its label in brackets). */
	static String describeForcedTickets(long[] totals, Map<String, long[]> by) {
		StringBuilder sb = new StringBuilder(String.format("forced ticket adds: %d, %d sampled (max %d/s), %d over budget | top:",
				totals[0], totals[1], BUDGET, totals[2]));
		appendRank(sb, ranked(by, 0, TOP), 0, -1);
		return sb.toString();
	}

	private static void appendRank(StringBuilder sb, List<Map.Entry<String, long[]>> rows, int column, int also) {
		if (rows.isEmpty()) {
			sb.append(" none");
			return;
		}
		int i = 1;
		for (Map.Entry<String, long[]> e : rows) {
			sb.append(' ').append(i++).append(". ").append(e.getKey()).append(' ').append(e.getValue()[column]);
			if (also >= 0) sb.append(" (not FULL ").append(e.getValue()[also]).append(')');
			sb.append(';');
		}
		sb.setLength(sb.length() - 1);
	}

	/**
	 * Forced tickets of one level (packed chunk positions, ChunkPos.asLong layout: x low, z high) grouped by {@link #REGION}-chunk
	 * regions: total, the top {@link #TOP} regions with their count and one sample chunk (the first seen) and its block corner.
	 */
	static String describeForced(String dimension, long[] packed) {
		Map<Long, long[]> regions = new HashMap<>(); // region -> {count, first chunk}
		for (long p : packed) {
			int x = (int) p, z = (int) (p >>> 32);
			long key = (long) Math.floorDiv(x, REGION) << 32 | (Math.floorDiv(z, REGION) & 0xffffffffL);
			long[] r = regions.get(key);
			if (r == null) regions.put(key, new long[]{1, p});
			else r[0]++;
		}
		List<Map.Entry<Long, long[]>> rows = new ArrayList<>(regions.entrySet());
		rows.sort(Comparator.comparingLong((Map.Entry<Long, long[]> e) -> -e.getValue()[0])
				.thenComparingInt(e -> (int) (e.getKey() >>> 32)).thenComparingInt(e -> (int) (long) e.getKey()));
		StringBuilder sb = new StringBuilder(dimension).append(": forced chunks ").append(packed.length).append(" in ")
				.append(regions.size()).append(" regions of ").append(REGION).append('x').append(REGION).append(" chunks | top:");
		int shown = 0;
		for (Map.Entry<Long, long[]> e : rows) {
			if (shown++ >= TOP) break;
			int rx = (int) (e.getKey() >> 32), rz = (int) (long) e.getKey();
			long s = e.getValue()[1];
			int cx = (int) s, cz = (int) (s >>> 32);
			sb.append(String.format(" r(%d,%d) %d e.g. chunk(%d,%d) block(%d,%d);", rx, rz, e.getValue()[0], cx, cz, cx * 16, cz * 16));
		}
		if (shown == 0) sb.append(" none");
		else sb.setLength(sb.length() - 1);
		return sb.toString();
	}
}
