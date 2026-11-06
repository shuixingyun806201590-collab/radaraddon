package com.yourname.radaraddon.vs2;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * PERF-PHYS 11-06: which ships to name when PhysTPS drops and only the light sampler runs (the exported report said "PhysTPS 12
 * (轻量采样)" with no ship). VS gives no per-body cost there, so this names the likely ones by what is cheap to read: the heaviest
 * dynamic bodies (mass ~ voxels), the ones our inducers pushed most, and every heavy body parked in TAOV's pool. Pure, no world
 * types (offline test test_perf_ship_phys.py).
 */
public final class PhysSuspectRank {
	private PhysSuspectRank() {}

	public static final int TOP = 5;
	/** By mass at most this many; the rest of TOP by forces. */
	static final int BY_MASS = 3, BY_FORCE = 2;
	/** A pooled hull is named whatever else is listed once it is this heavy (an xgetl is ~9,165 t). */
	static final double POOL_HEAVY_KG = 1.0e6;

	/** Rows to name, most suspect first, at most TOP, no duplicates. */
	public static List<PhysSuspectRow> pick(List<PhysSuspectRow> rows) {
		List<PhysSuspectRow> out = new ArrayList<>();
		if (rows == null || rows.isEmpty()) return out;
		List<PhysSuspectRow> live = new ArrayList<>();
		for (PhysSuspectRow r : rows) if (r != null && Double.isFinite(r.massKg())) live.add(r);
		Comparator<PhysSuspectRow> heavy = Comparator.comparingDouble(PhysSuspectRow::massKg).reversed();
		// 1. a heavy hull nobody flies is the first thing to look at
		live.stream().filter(r -> r.pooled() && r.massKg() >= POOL_HEAVY_KG).sorted(heavy).forEach(r -> add(out, r));
		// 2. the heaviest bodies, dynamic before static
		int added = 0;
		for (PhysSuspectRow r : live.stream().sorted(Comparator.comparing(PhysSuspectRow::isStatic).thenComparing(heavy)).toList()) {
			if (added >= BY_MASS) break;
			if (add(out, r)) added++;
		}
		// 3. the ones our inducers pushed most
		added = 0;
		for (PhysSuspectRow r : live.stream().filter(r -> r.forces() > 0).sorted(Comparator.comparingInt(PhysSuspectRow::forces).reversed()).toList()) {
			if (added >= BY_FORCE) break;
			if (add(out, r)) added++;
		}
		return out;
	}

	/** Appends r unless listed already or the list is full. */
	private static boolean add(List<PhysSuspectRow> out, PhysSuspectRow r) {
		if (out.size() >= TOP) return false;
		for (PhysSuspectRow o : out) if (o.id() == r.id()) return false;
		out.add(r);
		return true;
	}

	/** Short tag for the report line (≤48 chars): mass in t, voxel bound, force calls, static / pool, Y, nearest player. */
	public static String tag(PhysSuspectRow r) {
		StringBuilder b = new StringBuilder();
		b.append(String.format(Locale.ROOT, "m%.0ft box%.0f", r.massKg() / 1000.0, r.boxBlocks()));
		if (r.forces() > 0) b.append(" F").append(r.forces());
		if (r.isStatic()) b.append(" static");
		if (r.pooled()) b.append(" POOL");
		if (Double.isFinite(r.y())) b.append(String.format(Locale.ROOT, " y%.0f", r.y()));
		if (Double.isFinite(r.playerDist())) b.append(String.format(Locale.ROOT, " d%.0f", r.playerDist()));
		return b.length() > 48 ? b.substring(0, 48) : b.toString();
	}

	/** One line for the incident verdict / server log: "#182 default:xgetl m9165t box31625 POOL ...; #..." */
	public static String line(List<PhysSuspectRow> picked) {
		StringBuilder b = new StringBuilder();
		for (PhysSuspectRow r : picked) {
			if (b.length() > 0) b.append("; ");
			b.append('#').append(r.id()).append(' ').append(r.name() == null || r.name().isEmpty() ? "?" : r.name()).append(' ').append(tag(r));
		}
		return b.toString();
	}
}
