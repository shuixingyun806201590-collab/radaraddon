package com.yourname.radaraddon.ai.tac;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Which aircraft the tactical AI flies (TAC-1; user 10-25: off by default, on by command / list). Ships named by id
 * ({@code /radar_ai tac on <ship>}) and every hull of a listed blueprint ({@code /radar_ai tac blueprint add <name>}, matched on TAOV's
 * live AI_INFO name). {@link #flies} is what the old brains ask before steering: true = they stand down for that hull. In memory only:
 * a server restart clears it (everything back to the old AI). Server thread. Top-level class, no Minecraft types.
 */
public final class TacRoster {
	private static final Set<Long> NAMED = new HashSet<>();
	private static final Set<String> BLUEPRINTS = new HashSet<>();
	/** Hulls the driver flies right now (named or blueprint-matched, eligible, loaded). */
	private static final Set<Long> ACTIVE = new HashSet<>();

	private TacRoster() {
	}

	/**
	 * True while the tactical AI, the ground-attack AI (GaRoster, GA-1) or the attack-helicopter AI (HeliRoster, HA-1) flies the hull:
	 * the old brains stand down for it.
	 */
	public static synchronized boolean flies(long shipId) {
		return ACTIVE.contains(shipId) || GaRoster.flies(shipId) || HeliRoster.flies(shipId);
	}

	/** The tactical AI itself flies the hull (not the ground-attack AI). */
	static synchronized boolean tacActive(long shipId) {
		return ACTIVE.contains(shipId);
	}

	public static synchronized boolean named(long shipId) {
		return NAMED.contains(shipId);
	}

	public static synchronized void name(long shipId, boolean on) {
		if (on) NAMED.add(shipId);
		else NAMED.remove(shipId);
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

	public static synchronized void clear() {
		NAMED.clear();
		BLUEPRINTS.clear();
		ACTIVE.clear();
	}
}
