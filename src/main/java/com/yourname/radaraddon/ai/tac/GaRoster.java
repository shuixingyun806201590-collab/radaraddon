package com.yourname.radaraddon.ai.tac;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Which aircraft the ground-attack AI flies (GA-1). User 10-25: on by default for the attack blueprint(s) in DEFAULT_BLUEPRINTS
 * (matched on TAOV's live AI_INFO name; jh17 = the user's attack aircraft, jh17-s25 its S-25O variant, jh17-jdam / noxes-jdam the JDAM
 * toss variants, jh17-bomb / noxes-bomb the low-level high-drag bomb variants, jh17-nuke the one-nuke over-the-shoulder toss, jh17-cbu the
 * cluster-canister stick (GA-8), all in the jar), plus hulls named by id
 * ({@code /radar_ai strike on <ship>}) and blueprints added by command. Commands change memory only: a restart goes back to
 * DEFAULT_BLUEPRINTS. {@link TacRoster#flies} also answers for these hulls, so the old brains stand down. Server thread. Top-level class.
 */
public final class GaRoster {
	public static final List<String> DEFAULT_BLUEPRINTS = List.of("jh17", "jh17-s25", "jh17-jdam", "noxes-jdam", "jh17-bomb", "noxes-bomb", "jh17-cbu", "jh17-nuke");
	/** Blueprints that carry S-25O heavy rockets instead of the pod rockets (user 10-25: jh17 variant, 4 S-25O a pass). */
	public static final Set<String> HEAVY_BLUEPRINTS = Set.of("jh17-s25");
	/** Blueprints that toss JDAMs instead of diving (user 10-25: jh17 and noxes variants, GA-5). */
	public static final Set<String> JDAM_BLUEPRINTS = Set.of("jh17-jdam", "noxes-jdam");
	/** Blueprints that lay six high-drag bombs on a low pass (user 10-25: jh17 and noxes variants, GA-6). */
	public static final Set<String> BOMB_BLUEPRINTS = Set.of("jh17-bomb", "noxes-bomb");
	/**
	 * GA-8 (user 11-05 "JH17的衍生型号 投放CBU集束炸弹 大概投放8枚 500kg 成一字型范围"; chose ~160 m, the jh17-bomb low pass, jh17-cbu, for the
	 * R6 radio support): GaPlanner.CBU_STICK 500 kg cluster canisters a low pass, CBU_STEP m apart along the track.
	 */
	public static final Set<String> CBU_BLUEPRINTS = Set.of("jh17-cbu");
	/** The one-nuke over-the-shoulder toss (user 10-25 "JH17的核炸弹抛投", "JH17核弹只有一发", GA-7). */
	public static final Set<String> NUKE_BLUEPRINTS = Set.of("jh17-nuke");
	/** {@link #loadout} answers: pod rockets, S-25O, JDAM toss, high-drag bombs, nuke, cluster canisters (appended: GA-8). */
	public static final int POD = 0, S25 = 1, JDAM = 2, BOMB = 3, NUKE = 4, CBU = 5;
	private static final Set<Long> NAMED = new HashSet<>();
	private static final Set<String> BLUEPRINTS = new HashSet<>(DEFAULT_BLUEPRINTS);
	private static final Set<Long> ACTIVE = new HashSet<>();

	private GaRoster() {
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

	public static int loadout(String blueprint) {
		if (blueprint == null) return POD;
		String k = blueprint.toLowerCase(Locale.ROOT);
		return HEAVY_BLUEPRINTS.contains(k) ? S25 : JDAM_BLUEPRINTS.contains(k) ? JDAM : BOMB_BLUEPRINTS.contains(k) ? BOMB
				: CBU_BLUEPRINTS.contains(k) ? CBU : NUKE_BLUEPRINTS.contains(k) ? NUKE : POD;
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
