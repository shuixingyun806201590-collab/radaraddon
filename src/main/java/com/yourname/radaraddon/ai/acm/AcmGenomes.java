package com.yourname.radaraddon.ai.acm;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Which {@link AcmGenome} (and, for bench training, whether ACM at all) an aircraft flies with. Pure, static,
 * top-level; read on the server thread by AcmPilot / AcmManeuverBrain / AcmToggle.
 *
 * <ul>
 *   <li>Bench assignment ({@link #assign}): BenchRunner maps each spawned ship id of a driven round to its side's
 *   genome and per-side ACM switch (TRUE = ACM brain, FALSE = legacy brain, null = follow /radar_acm), and
 *   {@link #release}s every id at round cleanup / session end. Wins over everything else.</li>
 *   <li>Tier book ({@link AcmTierBook#current}): world / jar tiers.json, jittered per ship, cached per ship
 *   and refreshed when the book changes ({@code /radar_acm tier reload}).</li>
 *   <li>Neither: {@link #effective} returns null and the brain uses its constants + generated personas
 *   (pre-training behaviour, unchanged).</li>
 * </ul>
 */
public final class AcmGenomes {
	/** High Yo-Yo / lag / scissors hold ticks (fitness “tried the new cards”). */
	public static final int TACTIC_YOYO = 0;
	public static final int TACTIC_LAG = 1;
	public static final int TACTIC_SCISSORS = 2;

	private static final ConcurrentHashMap<Long, AcmGenome> ASSIGNED = new ConcurrentHashMap<Long, AcmGenome>();
	private static final ConcurrentHashMap<Long, Boolean> ACM_SIDE = new ConcurrentHashMap<Long, Boolean>();
	private static final ConcurrentHashMap<Long, int[]> TACTICS = new ConcurrentHashMap<Long, int[]>();
	/** Tier-book genomes per ship, one map per server tier (index tier + 1: mixed, rookie, veteran, ace). */
	@SuppressWarnings("unchecked")
	private static final ConcurrentHashMap<Long, AcmGenome>[] TIER_CACHE = new ConcurrentHashMap[] {
			new ConcurrentHashMap<Long, AcmGenome>(), new ConcurrentHashMap<Long, AcmGenome>(),
			new ConcurrentHashMap<Long, AcmGenome>(), new ConcurrentHashMap<Long, AcmGenome>()};
	private static volatile int cacheVersion = Integer.MIN_VALUE;

	private AcmGenomes() {
	}

	/** Bench: this ship flies {@code genome} (null = no genome) with ACM forced on/off (null = global switch). */
	public static void assign(long shipId, AcmGenome genome, Boolean acm) {
		Long key = Long.valueOf(shipId);
		if (genome == null) ASSIGNED.remove(key);
		else ASSIGNED.put(key, genome);
		if (acm == null) ACM_SIDE.remove(key);
		else ACM_SIDE.put(key, acm);
		TACTICS.put(key, new int[] { 0, 0, 0 });
	}

	public static void release(long shipId) {
		Long key = Long.valueOf(shipId);
		ASSIGNED.remove(key);
		ACM_SIDE.remove(key);
		TACTICS.remove(key);
		for (ConcurrentHashMap<Long, AcmGenome> m : TIER_CACHE) m.remove(key);
	}

	/** One FIGHT tick on a new-card sequencer. No-op if this ship was never {@link #assign}ed. */
	public static void noteTactic(long shipId, int kind) {
		if (kind < 0 || kind > 2) return;
		int[] a = TACTICS.get(Long.valueOf(shipId));
		if (a == null) return;
		a[kind]++;
	}

	public static int yoyoTicks(long shipId) {
		return tacticTicks(shipId, TACTIC_YOYO);
	}

	public static int lagTicks(long shipId) {
		return tacticTicks(shipId, TACTIC_LAG);
	}

	public static int scissorsTicks(long shipId) {
		return tacticTicks(shipId, TACTIC_SCISSORS);
	}

	public static int yoyoTicksMatching(AcmGenome genome) {
		return tacticTicksMatching(genome, TACTIC_YOYO);
	}

	public static int lagTicksMatching(AcmGenome genome) {
		return tacticTicksMatching(genome, TACTIC_LAG);
	}

	public static int scissorsTicksMatching(AcmGenome genome) {
		return tacticTicksMatching(genome, TACTIC_SCISSORS);
	}

	private static int tacticTicks(long shipId, int kind) {
		int[] a = TACTICS.get(Long.valueOf(shipId));
		return a == null || kind < 0 || kind > 2 ? 0 : a[kind];
	}

	private static int tacticTicksMatching(AcmGenome genome, int kind) {
		if (genome == null || kind < 0 || kind > 2) return 0;
		int n = 0;
		for (Long id : ASSIGNED.keySet()) {
			if (ASSIGNED.get(id) == genome) n += tacticTicks(id.longValue(), kind);
		}
		return n;
	}

	public static AcmGenome assigned(long shipId) {
		return ASSIGNED.get(Long.valueOf(shipId));
	}

	/** Per-ship ACM switch set by a driven bench round, or null (follow /radar_acm on|off). */
	public static Boolean acmOverride(long shipId) {
		return ACM_SIDE.get(Long.valueOf(shipId));
	}

	public static int assignedCount() {
		return Math.max(ASSIGNED.size(), ACM_SIDE.size());
	}

	/** Bench assignment, else tier-book genome (cached, jittered), else null. */
	public static AcmGenome effective(long shipId, int serverTier) {
		Long key = Long.valueOf(shipId);
		AcmGenome a = ASSIGNED.get(key);
		if (a != null) return a;
		AcmTierBook book = AcmTierBook.current();
		if (book == null) return null;
		int v = AcmTierBook.version();
		if (v != cacheVersion) {
			for (ConcurrentHashMap<Long, AcmGenome> m : TIER_CACHE) m.clear();
			cacheVersion = v;
		}
		ConcurrentHashMap<Long, AcmGenome> cache = TIER_CACHE[AcmTier.clamp(serverTier) + 1];
		AcmGenome g = cache.get(key);
		if (g == null) {
			g = book.forShip(shipId, serverTier);
			cache.put(key, g);
		}
		return g;
	}

	/** Bench session ended / server stopped: forget every assignment and cached tier genome. */
	public static void clearAll() {
		ASSIGNED.clear();
		ACM_SIDE.clear();
		TACTICS.clear();
		for (ConcurrentHashMap<Long, AcmGenome> m : TIER_CACHE) m.clear();
	}
}
