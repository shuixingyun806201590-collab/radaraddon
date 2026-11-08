package com.yourname.radaraddon.world;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * One level's ticket copy for {@link ChunkTicketCensus} (filled on the server thread, described on the census thread).
 * Pure apart from the strings; no Minecraft types. Top-level (census tick path).
 */
public final class ChunkCensusSnapshot {
	final String dimension;
	int holders, ticking, pendingUnload, fullLevel;
	int realPlayers, otherPlayers, removedPlayers, multiRegistered;
	final Map<String, Integer> otherKinds = new TreeMap<>();
	/** PERF-4: positions holding a vanilla FORCED ticket (ChunkTicketSources.describeForced groups them by region). */
	final LongArrayList forced = new LongArrayList();
	private final Map<String, Integer> groupIndex = new LinkedHashMap<>();
	private final LongArrayList pos = new LongArrayList();
	private final IntArrayList level = new IntArrayList(), group = new IntArrayList();

	ChunkCensusSnapshot(String dimension) {
		this.dimension = dimension;
	}

	void add(String groupName, long packedPos, int ticketLevel) {
		Integer known = groupIndex.get(groupName);
		int g = known != null ? known : groupIndex.size();
		if (known == null) groupIndex.put(groupName, g);
		pos.add(packedPos);
		level.add(ticketLevel);
		group.add(g);
	}

	int tickets() {
		return pos.size();
	}

	/** Per group: tickets, positions, holders covered / only by it, full chunks covered / only by it; plus the union. */
	long[][] coverage() {
		int groups = groupIndex.size();
		ChunkTicketCoverage cov = new ChunkTicketCoverage(groups);
		long[] count = new long[groups];
		LongOpenHashSet[] where = new LongOpenHashSet[groups];
		for (int g = 0; g < groups; g++) where[g] = new LongOpenHashSet();
		for (int i = 0; i < pos.size(); i++) {
			int g = group.getInt(i);
			cov.add(g, pos.getLong(i), level.getInt(i));
			count[g]++;
			where[g].add(pos.getLong(i));
		}
		long[][] out = new long[groups + 1][6];
		cov.compute(ChunkTicketCoverage.MAX_LEVEL);
		for (int g = 0; g < groups; g++) {
			out[g][0] = count[g];
			out[g][1] = where[g].size();
			out[g][2] = cov.exclusive[g];
			out[g][3] = cov.covered[g];
		}
		out[groups][3] = cov.union;
		cov.compute(ChunkTicketCoverage.FULL_LEVEL);
		for (int g = 0; g < groups; g++) {
			out[g][4] = cov.exclusive[g];
			out[g][5] = cov.covered[g];
		}
		out[groups][5] = cov.union;
		return out;
	}

	/** One summary line (top groups by holders only they keep); the whole table too when {@code full}. */
	void describe(List<String> lines, boolean full) {
		long[][] c = coverage();
		List<String> names = new ArrayList<>(groupIndex.keySet());
		List<Integer> order = new ArrayList<>();
		for (int g = 0; g < names.size(); g++) order.add(g);
		order.sort(Comparator.comparingLong((Integer g) -> -c[g][2]).thenComparingLong(g -> -c[g][3]));
		int n = names.size();
		StringBuilder sb = new StringBuilder();
		sb.append(dimension).append(": holders ").append(holders).append(" (model ").append(c[n][3])
				.append(", level<=33 ").append(fullLevel).append(" / model ").append(c[n][5])
				.append(", ticking ").append(ticking).append(", pending unload ").append(pendingUnload)
				.append(", tickets ").append(tickets()).append(") | players real ").append(realPlayers)
				.append(", other ").append(otherPlayers);
		if (!otherKinds.isEmpty()) sb.append(' ').append(otherKinds);
		if (removedPlayers > 0) sb.append(", removed ").append(removedPlayers);
		if (multiRegistered > 0) sb.append(", under >1 chunk ").append(multiRegistered);
		sb.append(" | holders only kept by:");
		for (int i = 0; i < Math.min(6, order.size()); i++) {
			int g = order.get(i);
			if (c[g][2] <= 0 && i > 0) break;
			sb.append(' ').append(names.get(g)).append('=').append(c[g][2]);
		}
		lines.add(sb.toString());
		if (!full) return;
		lines.add(String.format("  %-34s %7s %7s %16s %14s", "group", "tickets", "chunks", "holders only/all", "full only/all"));
		for (int g : order) {
			lines.add(String.format("  %-34s %7d %7d %8d/%-7d %6d/%-7d", names.get(g), c[g][0], c[g][1], c[g][2], c[g][3], c[g][4], c[g][5]));
		}
	}

	/** totals = {level changes, new holders, chunk loads, unloads, elapsed ms}; churn per ticket type {adds, new, removes, gone, reach of new}. */
	static String ratesLine(long[] totals, Map<String, long[]> churn) {
		double secs = Math.max(1e-3, totals[4] / 1000.0);
		StringBuilder sb = new StringBuilder(String.format("rates over %.0f s: holder level changes %.0f/s (new holders %.1f/s), chunk loads %.1f/s, unloads %.1f/s | new tickets per min:",
				secs, totals[0] / secs, totals[1] / secs, totals[2] / secs, totals[3] / secs));
		List<Map.Entry<String, long[]>> rows = new ArrayList<>(churn.entrySet());
		rows.sort(Comparator.comparingLong((Map.Entry<String, long[]> e) -> -e.getValue()[4]));
		int shown = 0;
		for (Map.Entry<String, long[]> e : rows) {
			long[] v = e.getValue();
			if (v[1] == 0 && v[3] == 0) continue;
			if (shown++ >= 10) break;
			sb.append(String.format(" %s +%.0f/-%.0f (reach %.0fk)", e.getKey(), v[1] * 60 / secs, v[3] * 60 / secs, v[4] * 60 / secs / 1000));
		}
		if (shown == 0) sb.append(" none");
		return sb.toString();
	}
}
