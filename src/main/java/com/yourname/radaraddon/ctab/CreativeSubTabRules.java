package com.yourname.radaraddon.ctab;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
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

	/** Fallback section inside every category that has sections. */
	public static final String MISC = "misc";
	// Second level ("documents inside a folder"): per category, ordered sections with the same word marks as the rules.
	private static final Map<CreativeSubTab, List<String>> SECTION_KEYS = new EnumMap<>(CreativeSubTab.class);
	private static final Map<CreativeSubTab, List<List<String>>> SECTION_SUBSTRINGS = new EnumMap<>(CreativeSubTab.class);
	private static final Map<CreativeSubTab, List<Set<String>>> SECTION_TOKENS = new EnumMap<>(CreativeSubTab.class);
	private static final Map<CreativeSubTab, List<String>> SECTION_DISPLAY = new EnumMap<>(CreativeSubTab.class);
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
		explicit(CreativeSubTab.SENSORS, "tracking_radar", "ew_pod", "laser_targeting_pod", "heli_ircm_pod", "sapfir_23", "n001", "zhuk_me", "n011m_bars", "n035_irbis", "n036_byelka");
		explicit(CreativeSubTab.VEHICLES, "emals_track", "landing_gear_pod", "naval_landing_pod");
		explicit(CreativeSubTab.GUNS, "aircraft_hmg_127mm", "aircraft_cannon_20mm", "aircraft_cannon_30mm", "belly_turret_cannon_30mm", "aircraft_cannon_40mm", "aircraft_cannon_57mm", "aircraft_cannon_75mm", "aircraft_cannon_rotary_20mm", "heavy_rotary_cannon_30mm", "twin_autocannon_30mm",
				"ammo_hei", "ammo_api", "ammo_apds", "ammo_aphe", "ammo_vt",
				"mortar", "beam_pd", "naval_built_up_chamber", "naval_screw_lock");
		explicit(CreativeSubTab.MISSILES, "aim260a", "aim54c", "gbu57", "mk62_quickstrike", "p15_termit",
				"p800_oniks", "p800_canister", "r37m", "rgm84_harpoon", "rim162_essm", "rim7_sea_sparrow", "s25o",
				"sea_sparrow_quad", "searam", "spbe_k", "vikhr", "vikhr_apu6", "pbk500", "light_ir_a", "light_ir_b", "light_ir_c", "air_medium_antiship", "air_medium_antiship_rack", "medium_radar_a", "medium_radar_d", "agm154a", "kh101", "heavy_nuclear_cruise", "ld10", "tnt",
				"tn_tdetonater", "c4_item", "c4_item_2", "ur77_line_charge", "naval_ap_shot",
				"naval_powder_charge", "warium_frag", "caisson", "cluster_munition", "cannon_missile", "medium_ai_mmissile_2",
				"smokelauncherammo");
		explicit(CreativeSubTab.VEHICLES, "jumppad");
		explicit(CreativeSubTab.INFANTRY, "weaponbox", "weaponboxlong", "c_4cutter", "dianzuan");
		explicit(CreativeSubTab.ARMOR, "portable_aps"); // BREAD-B2A: vehicle / infantry protection with the other APS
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
				"reactive", "light_era", "heavy_er", "heavey_er", "medium_er", "#era", "laserpressing");
		rule(CreativeSubTab.GUNS, "cannon", "barrel", "breech", "rcws", "ciws", "turret", "scope", "autoloader",
				"#gun", "machinegun", "lance", "weapon_station");
		rule(CreativeSubTab.SENSORS, "radar", "antenna", "sonar", "#esm", "warning", "#ew", "electrooptical",
				"targeting", "designator", "console", "display", "#hud", "radio", "#ai", "brain", "terminal", "#iff",
				"pointer", "rangefinder", "sensor", "jammer", "^aesa", "#fcr", "ircm", "fire_computer", "ballistic",
				"weaponcontrol", "recon", "bombsight");
		rule(CreativeSubTab.INFANTRY, "portable", "grenade", "infantry_flash", "mechanized_kit_prop", "medical", "helmet", "gas_mask", "nightvision", "grapple",
				"soldier", "spawn_egg", "paraglider", "night_vision");
		rule(CreativeSubTab.VEHICLES, "dive_siren", "rotor", "steering", "telegraph", "hover", "submersible", "track", "limb",
				"crane", "gantry", "#seat", "seatblock", "cockpit", "parachute", "rappel", "airship", "engine",
				"engin", "landing", "tailhook", "arrest", "emals", "^carrier", "aircraft_bay", "tire", "wheel",
				"gearbox", "fueltank", "boom", "chute", "static_line", "airc_", "ladder", "drone", "#uav",
				"uavcall", "ucav", "caritem", "trailsmoker");
		rule(CreativeSubTab.MISSILES, "missile", "rocket", "torpedo", "bomb", "jdam", "#kh", "#agm", "#fab",
				"shell", "ammo", "warhead", "$mine", "#mine", "airmine", "#round", "^patriot", "^s400", "^sm6",
				"^spike", "ordinance", "_update", "munition");
		rule(CreativeSubTab.DECOR, "scorched", "lightbelt", "#light", "frontlight", "backlight", "$sign", "#sign", "crosssign", "$star",
				"camo", "#deco", "flag", "air_force", "^white_", "poisoned", "figurine", "^symbol_");

		// Sections (second level). First match wins; anything else in the category is MISC.
		section(CreativeSubTab.SENSORS, "radar", "radar", "antenna", "radar_feed", "sonar", "#fcr", "^aesa", "sapfir_23", "n001", "zhuk_me", "n011m_bars", "n035_irbis", "n036_byelka");
		section(CreativeSubTab.SENSORS, "ew", "#esm", "#ew", "jammer", "warning", "ircm", "alerm");
		section(CreativeSubTab.SENSORS, "eo", "electrooptical", "targeting", "rangefinder", "pointer", "designator", "recon", "bombsight");
		section(CreativeSubTab.SENSORS, "console", "console", "display", "#hud", "terminal", "radio", "changer");
		section(CreativeSubTab.SENSORS, "fc", "fire_computer", "ballistic", "weaponcontrol", "firesupport");
		section(CreativeSubTab.SENSORS, "ai", "#ai", "brain", "_core");
		section(CreativeSubTab.MISSILES, "bomb", "bomb", "jdam", "#fab", "#kg", "pbk", "agm154a", "gbu", "mk62", "munition", "spbe");
		section(CreativeSubTab.MISSILES, "rocket", "rocket");
		section(CreativeSubTab.MISSILES, "naval", "torpedo", "$mine", "#mine", "airmine", "mine_");
		section(CreativeSubTab.MISSILES, "part", "ordinance", "warhead", "thruster", "fuel_tank", "_update", "canister");
		section(CreativeSubTab.MISSILES, "shell", "shell", "ammo", "_shot", "charge", "caisson", "#tnt", "detonat", "c4_", "frag",
				"apfsds"); // TKG-1 tank round
		section(CreativeSubTab.MISSILES, "missile", "missile", "^aim", "light_ir_a", "light_ir_b", "light_ir_c", "air_medium_antiship", "air_medium_antiship_rack", "medium_radar_a", "medium_radar_d", "heavy_nuclear_cruise", "kh101", "#kh", "#agm", "^patriot", "^s400", "^sm6", "^spike",
				"^rim", "^rgm", "^r37", "^p15", "^p800", "vikhr", "^ld", "searam", "sparrow", "^s25");
		section(CreativeSubTab.LAUNCHERS, "vls", "#vls", "#cell");
		section(CreativeSubTab.LAUNCHERS, "smoke", "smoke");
		section(CreativeSubTab.LAUNCHERS, "pod", "rocketpod", "rocket_pod", "#pod");
		section(CreativeSubTab.LAUNCHERS, "rack", "rack", "pylon", "mine_rail", "bomb_bay");
		section(CreativeSubTab.LAUNCHERS, "launcher", "launcher");
		section(CreativeSubTab.GUNS, "sight", "scope", "periscope", "telescope");
		section(CreativeSubTab.GUNS, "barrel", "barrel", "breech", "chamber", "muzzle", "screw_lock");
		section(CreativeSubTab.GUNS, "turret", "turret", "rcws", "ciws", "station", "lance", "beam", "cannon", "#gun", "mortar", "ammo_hei", "ammo_api", "ammo_apds", "ammo_aphe", "ammo_vt");
		section(CreativeSubTab.VEHICLES, "track", "track", "limb");
		section(CreativeSubTab.VEHICLES, "crane", "crane", "gantry", "boom");
		section(CreativeSubTab.VEHICLES, "seat", "#seat", "seatblock", "cockpit");
		section(CreativeSubTab.VEHICLES, "air", "dive_siren", "rotor", "landing", "tailhook", "arrest", "emals", "^carrier", "aircraft",
				"airship", "#uav", "uavcall", "ucav", "drone", "chute", "parachute", "rappel", "static_line", "trailsmoker");
		section(CreativeSubTab.VEHICLES, "drive", "engin", "steering", "telegraph", "hover", "submersible", "gearbox",
				"fueltank", "wheel", "tire", "caritem", "airc_", "ladder");
		section(CreativeSubTab.SHIPYARD, "hull", "^naval_");
		section(CreativeSubTab.SHIPYARD, "facility", "company_hall", "industry_gate", "recycle", "slide_rail");
		section(CreativeSubTab.SHIPYARD, "logistics", "crate", "pallet", "magazine", "fueler", "route", "adventure", "roster");
		section(CreativeSubTab.ARMOR, "era", "#era", "light_era", "heavy_er", "heavey_er", "medium_er");
		section(CreativeSubTab.ARMOR, "aps", "^aps", "#aps", "second_ap_s", "third_ap_s", "ap_sammo", "laserpressing");
		section(CreativeSubTab.ARMOR, "works", "sandbag", "torpedo_net");
		section(CreativeSubTab.ARMOR, "hatch", "hatch");
		section(CreativeSubTab.ARMOR, "plate", "armour", "armor", "^nera", "spaced", "reactive");
		section(CreativeSubTab.INFANTRY, "summon", "spawn_egg");
		section(CreativeSubTab.INFANTRY, "medical", "medical");
		section(CreativeSubTab.INFANTRY, "weapon", "portable", "grenade", "infantry_flash", "mechanized_kit_prop", "cutter", "weaponbox");
		section(CreativeSubTab.INFANTRY, "gear", "helmet", "gas_mask", "nightvision", "night_vision", "paraglider", "grapple", "chestplate");
		section(CreativeSubTab.DECOR, "light", "lightbelt", "#light", "frontlight", "backlight", "lamp");
		section(CreativeSubTab.DECOR, "sign", "$sign", "#sign", "crosssign", "$star", "flag", "air_force", "^white_", "mark", "^symbol_");
		section(CreativeSubTab.DECOR, "ground", "scorched", "poisoned", "camo", "sandbag");

		// Display order of the sections (matching order above is chosen for correctness, this one for reading).
		display(CreativeSubTab.SENSORS, "radar", "ew", "eo", "fc", "console", "ai");
		display(CreativeSubTab.MISSILES, "missile", "bomb", "rocket", "naval", "shell", "part");
		display(CreativeSubTab.LAUNCHERS, "rack", "launcher", "vls", "pod", "smoke");
		display(CreativeSubTab.GUNS, "barrel", "turret", "sight");
		display(CreativeSubTab.VEHICLES, "air", "track", "crane", "seat", "drive");
		display(CreativeSubTab.SHIPYARD, "hull", "facility", "logistics");
		display(CreativeSubTab.ARMOR, "plate", "era", "aps", "works", "hatch");
		display(CreativeSubTab.INFANTRY, "weapon", "medical", "gear", "summon");
		display(CreativeSubTab.DECOR, "light", "sign", "ground");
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

	/** Sections of a category in display order, MISC last; empty for ALL and OTHER. */
	public static List<String> sections(CreativeSubTab tab) {
		List<String> keys = SECTION_DISPLAY.getOrDefault(tab, SECTION_KEYS.get(tab));
		if (keys == null) {
			return Collections.emptyList();
		}
		List<String> out = new ArrayList<>(keys);
		out.add(MISC);
		return out;
	}

	/** Section of an item already classified into {@code tab}; null when the category has no sections. */
	public static String section(CreativeSubTab tab, String path) {
		List<String> keys = SECTION_KEYS.get(tab);
		if (keys == null) {
			return null;
		}
		String p = path.toLowerCase(Locale.ROOT);
		List<String> tokens = tokens(p);
		for (int i = 0; i < keys.size(); i++) {
			if (matches(SECTION_SUBSTRINGS.get(tab).get(i), SECTION_TOKENS.get(tab).get(i), p, tokens)) {
				return keys.get(i);
			}
		}
		return MISC;
	}

	/** Language key of a section, e.g. {@code ctab.radaraddon.armor.era}; MISC shares one key. */
	public static String sectionLangKey(CreativeSubTab tab, String key) {
		return MISC.equals(key) ? "ctab.radaraddon.section.misc" : tab.langKey() + "." + key;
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

	private static void section(CreativeSubTab tab, String key, String... words) {
		List<String> sub = new ArrayList<>();
		Set<String> whole = new HashSet<>();
		for (String w : words) {
			if (w.startsWith("#")) whole.add(w.substring(1));
			else sub.add(w);
		}
		SECTION_KEYS.computeIfAbsent(tab, t -> new ArrayList<>()).add(key);
		SECTION_SUBSTRINGS.computeIfAbsent(tab, t -> new ArrayList<>()).add(sub);
		SECTION_TOKENS.computeIfAbsent(tab, t -> new ArrayList<>()).add(whole);
	}

	private static void display(CreativeSubTab tab, String... keys) {
		SECTION_DISPLAY.put(tab, List.of(keys));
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
