package com.yourname.radaraddon.ctab;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * CTAB-1 card §3.3: the one and only classification table for the radaraddon creative tab.
 * Pure Java, no Minecraft classes (tested offline by {@code tools/ai/test_ctab1.py}).
 *
 * <p>Order is fixed: explicit table, then LAUNCHERS, SHIPYARD, ARMOR, GUNS, SENSORS, INFANTRY,
 * VEHICLES, MISSILES, DECOR; anything else is {@link CreativeSubTab#OTHER}.
 * Each word is marked: {@code #w} whole token (path split on {@code _} and at letter/digit boundaries), {@code ^w}
 * prefix, {@code $w} suffix, unmarked = substring. Short words are always marked, so the mark decides, not the length
 * (e.g. {@code #light} is a whole token although it has 5 letters).
 */
public final class CreativeSubTabRules {

	/** Items allowed to stay in OTHER. Each entry needs a reason; the offline test fails on any other OTHER item. */
	public static final Set<String> OTHER_ALLOWED = Collections.unmodifiableSet(new HashSet<>(List.of(
	)));

	private static final Map<String, CreativeSubTab> EXPLICIT = new HashMap<>();
	// Parallel lists instead of a nested type (project rule: data types used from Screen code are top-level).
	private static final List<CreativeSubTab> RULE_TABS = new ArrayList<>();
	private static final List<List<String>> RULE_SUBSTRINGS = new ArrayList<>();
	private static final List<Set<String>> RULE_TOKENS = new ArrayList<>();

	static {
		// Names that say nothing about their function (missile designations etc.) or that the word rules get wrong.
		explicit(CreativeSubTab.SENSORS, "tactical_radio", "backpack_radio", "firesupportcallermortar",
				"firesupportcallergasmortar", "firesupportcallersmokemortar", "magicalstick", "ram_spray",
				"chennelchanger", "coordinatechanger", "norden_bombsight", "laseralermsystem",
				"laseralermsystemshase");
		explicit(CreativeSubTab.SHIPYARD, "company_hall", "industry_gate", "ammo_magazine", "missile_fueler",
				"crew_roster", "route_board", "adventure_daily", "adventure_floater");
		explicit(CreativeSubTab.SENSORS, "tracking_radar", "ew_pod", "laser_targeting_pod", "heli_ircm_pod");
		explicit(CreativeSubTab.VEHICLES, "emals_track", "landing_gear_pod", "naval_landing_pod");
		explicit(CreativeSubTab.GUNS, "mortar", "beam_pd", "naval_built_up_chamber", "naval_screw_lock");
		explicit(CreativeSubTab.MISSILES, "aim260a", "aim54c", "gbu57", "mk62_quickstrike", "p15_termit",
				"p800_oniks", "p800_canister", "r37m", "rgm84_harpoon", "rim162_essm", "rim7_sea_sparrow", "s25o",
				"sea_sparrow_quad", "searam", "spbe_k", "vikhr", "vikhr_apu6", "pbk500", "ld10", "tnt",
				"tn_tdetonater", "c4_item", "c4_item_2", "ur77_line_charge", "naval_ap_shot",
				"naval_powder_charge", "warium_frag", "caisson", "cluster_munition", "cannon_missile", "medium_ai_mmissile_2",
				"smokelauncherammo");
		explicit(CreativeSubTab.VEHICLES, "jumppad");
		explicit(CreativeSubTab.INFANTRY, "weaponbox", "c_4cutter", "dianzuan");
		explicit(CreativeSubTab.DECOR, "ds_figurine", "redstoneair", "victory_day_mark");

		// Priority words (part of the explicit table, checked before the category rules below).
		rule(CreativeSubTab.INFANTRY, "portable");
		rule(CreativeSubTab.VEHICLES, "^track_");
		rule(CreativeSubTab.DECOR, "shelldeco");
		rule(CreativeSubTab.ARMOR, "torpedo_net");
		rule(CreativeSubTab.LAUNCHERS, "mine_rail", "bomb_bay");

		// Prefixes: ^word, suffixes: $word, whole tokens: #word, everything else: substring.
		rule(CreativeSubTab.LAUNCHERS, "rack", "launcher", "rocketpod", "rocket_pod", "smokelauncher", "pylon",
				"#vls", "#cell", "#pod");
		rule(CreativeSubTab.SHIPYARD, "shipyard", "recycle", "slide_rail", "fueler", "^naval_core",
				"^naval_corner", "^naval_edge", "^naval_panel", "airdrop_crate", "supply_pallet");
		rule(CreativeSubTab.ARMOR, "armour", "armor", "^nera", "sandbag", "hatch", "^aps", "#aps", "second_ap_s", "third_ap_s", "ap_sammo", "spaced",
				"reactive", "heavy_er", "heavey_er", "medium_er", "#era", "laserpressing");
		rule(CreativeSubTab.GUNS, "cannon", "barrel", "breech", "rcws", "ciws", "turret", "scope", "autoloader",
				"#gun", "machinegun", "lance");
		rule(CreativeSubTab.SENSORS, "radar", "antenna", "sonar", "#esm", "warning", "#ew", "electrooptical",
				"targeting", "designator", "console", "display", "#hud", "radio", "#ai", "brain", "terminal", "#iff",
				"pointer", "rangefinder", "sensor", "jammer", "^aesa", "#fcr", "ircm", "fire_computer", "ballistic",
				"weaponcontrol", "recon", "bombsight");
		rule(CreativeSubTab.INFANTRY, "portable", "grenade", "medical", "helmet", "nightvision", "grapple",
				"soldier", "spawn_egg", "paraglider", "night_vision");
		rule(CreativeSubTab.VEHICLES, "rotor", "steering", "telegraph", "hover", "submersible", "track", "limb",
				"crane", "gantry", "#seat", "seatblock", "cockpit", "parachute", "rappel", "airship", "engine",
				"engin", "landing", "tailhook", "arrest", "emals", "^carrier", "aircraft_bay", "tire", "wheel",
				"gearbox", "fueltank", "boom", "chute", "static_line", "airc_", "ladder", "drone", "#uav",
				"uavcall", "ucav", "caritem", "trailsmoker");
		rule(CreativeSubTab.MISSILES, "missile", "rocket", "torpedo", "bomb", "jdam", "#kh", "#agm", "#fab",
				"shell", "ammo", "warhead", "$mine", "#mine", "airmine", "#round", "^patriot", "^s400", "^sm6",
				"^spike", "ordinance", "_update", "munition");
		rule(CreativeSubTab.DECOR, "scorched", "lightbelt", "#light", "frontlight", "backlight", "$sign", "#sign", "crosssign", "$star",
				"camo", "#deco", "flag", "air_force", "^white_", "poisoned", "figurine");
	}

	private CreativeSubTabRules() {}

	/** Sub-category for a radaraddon item path. Never returns {@link CreativeSubTab#ALL}. */
	public static CreativeSubTab classify(String path) {
		return classify(path, false);
	}

	/**
	 * @param deco the item is one of the former bread_deco tab's blocks ({@code BreadDecoBlocks.isDeco}); those all go
	 *             to DECOR, checked right after the explicit table (card review r2 M6).
	 */
	public static CreativeSubTab classify(String path, boolean deco) {
		String p = path.toLowerCase(Locale.ROOT);
		CreativeSubTab hit = EXPLICIT.get(p);
		if (hit != null) {
			return hit;
		}
		if (deco) {
			return CreativeSubTab.DECOR;
		}
		List<String> tokens = tokens(p);
		for (int i = 0; i < RULE_TABS.size(); i++) {
			if (matches(RULE_SUBSTRINGS.get(i), RULE_TOKENS.get(i), p, tokens)) {
				return RULE_TABS.get(i);
			}
		}
		return CreativeSubTab.OTHER;
	}

	/** Path split on {@code _} and at letter/digit boundaries, e.g. {@code fab_500m62} -> fab, 500, m, 62. */
	static List<String> tokens(String path) {
		List<String> out = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		int kind = -1;
		for (int i = 0; i < path.length(); i++) {
			char c = path.charAt(i);
			int k = Character.isDigit(c) ? 1 : Character.isLetter(c) ? 0 : 2;
			if (k == 2 || (kind != -1 && k != kind)) {
				if (cur.length() > 0) out.add(cur.toString());
				cur.setLength(0);
			}
			if (k != 2) cur.append(c);
			kind = k == 2 ? -1 : k;
		}
		if (cur.length() > 0) out.add(cur.toString());
		return out;
	}

	private static void explicit(CreativeSubTab tab, String... paths) {
		for (String p : paths) {
			EXPLICIT.put(p, tab);
		}
	}

	/** Words starting with {@code #} are whole-token words; others are substrings. */
	private static void rule(CreativeSubTab tab, String... words) {
		List<String> sub = new ArrayList<>();
		Set<String> whole = new HashSet<>();
		for (String w : words) {
			if (w.startsWith("#")) whole.add(w.substring(1));
			else sub.add(w);
		}
		RULE_TABS.add(tab);
		RULE_SUBSTRINGS.add(sub);
		RULE_TOKENS.add(whole);
	}

	private static boolean matches(List<String> substrings, Set<String> wholeTokens, String path, List<String> tokens) {
		for (String s : substrings) {
			char c = s.charAt(0);
			if (c == '^' ? path.startsWith(s.substring(1))
					: c == '$' ? path.endsWith(s.substring(1))
					: path.contains(s)) {
				return true;
			}
		}
		for (String t : tokens) {
			if (wholeTokens.contains(t)) return true;
		}
		return false;
	}
}
