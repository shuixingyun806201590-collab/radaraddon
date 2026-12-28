package com.yourname.radaraddon.ai.tac;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Which helicopters the attack-helicopter AI flies (HA-1). User 10-25: every attack helicopter but the transports ("除了运输直升机的其他
 * 直升机都重置了"), on by default by blueprint (TAOV's live AI_INFO name): rseji (gun), rsAGM / rseji-AGM (AGM; the jar's
 * default-rseji-AGM.nbt carries the name rsAGM), rseji-aa (gun + 4 short-range AAMs, "可以射击空中的VS实体"), rseji-rk (gun + rocket
 * pod, players first). ch53 / ch53-2 (transport) are not listed. Hulls named by id ({@code /radar_ai heli on <ship>}) fly as gun ships
 * unless their blueprint says otherwise. Commands change memory only: a restart goes back to DEFAULT_BLUEPRINTS. {@link TacRoster#flies}
 * also answers for these hulls, so the old brains stand down. Server thread. Top-level class, no Minecraft types.
 */
public final class HeliRoster {
	public static final Map<String, Integer> KINDS = Map.of("rseji", HeliPlanner.KIND_GUN, "rsagm", HeliPlanner.KIND_AGM, "rseji-agm", HeliPlanner.KIND_AGM,
			"rseji-kh38", HeliPlanner.KIND_KH, "rseji-tv", HeliPlanner.KIND_TV, "rseji-aa", HeliPlanner.KIND_AA, "rseji-rk", HeliPlanner.KIND_RK);
	public static final List<String> DEFAULT_BLUEPRINTS = List.of("rseji", "rsagm", "rseji-agm", "rseji-aa", "rseji-rk");
	private static final Set<Long> NAMED = new HashSet<>();
	private static final Set<String> BLUEPRINTS = new HashSet<>(DEFAULT_BLUEPRINTS);
	private static final Set<Long> ACTIVE = new HashSet<>();

	private HeliRoster() {
	}

	public static synchronized boolean flies(long shipId) {
		return ACTIVE.contains(shipId);
	}

	public static synchronized boolean named(long shipId) {
		return NAMED.contains(shipId);
	}

	public static synchronized void name(long shipId, boolean on) {
		if (on) NAMED.add(shipId);
		else NAMED.remove(shipId);
	}

	/** Loadout of a blueprint (HeliPlanner.KIND_*); a gun ship when unknown. */
	public static int kind(String blueprint) {
		Integer k = blueprint == null ? null : KINDS.get(blueprint.toLowerCase(Locale.ROOT));
		return k == null ? HeliPlanner.KIND_GUN : k;
	}

	public static synchronized boolean listed(String blueprint) {
		return blueprint != null && BLUEPRINTS.contains(blueprint.toLowerCase(Locale.ROOT));
	}

	public static synchronized boolean list(String blueprint, boolean on) {
		if (blueprint == null || blueprint.isBlank()) return false;
		String k = blueprint.toLowerCase(Locale.ROOT);
		return on ? BLUEPRINTS.add(k) : BLUEPRINTS.remove(k);
	}

	public static synchronized List<String> blueprints() {
		List<String> out = new ArrayList<>(BLUEPRINTS);
		out.sort(null);
		return out;
	}

	public static synchronized boolean anyWanted() {
		return !NAMED.isEmpty() || !BLUEPRINTS.isEmpty();
	}

	static synchronized void activate(long shipId, boolean on) {
		if (on) ACTIVE.add(shipId);
		else ACTIVE.remove(shipId);
	}

	public static synchronized List<Long> active() {
		List<Long> out = new ArrayList<>(ACTIVE);
		out.sort(null);
		return out;
	}

	/** Server stop: back to the defaults. */
	public static synchronized void reset() {
		NAMED.clear();
		BLUEPRINTS.clear();
		BLUEPRINTS.addAll(DEFAULT_BLUEPRINTS);
		ACTIVE.clear();
	}
}
