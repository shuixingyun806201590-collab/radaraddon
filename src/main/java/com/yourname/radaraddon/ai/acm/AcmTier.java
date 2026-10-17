package com.yourname.radaraddon.ai.acm;

/**
 * ACM difficulty tier stored in {@link AcmSavedData} ({@code /radar_acm tier rookie|veteran|ace|mixed}).
 * Values equal {@code acm.maneuver.AcmPersona} ROOKIE/VETERAN/ACE/MIXED (checked by test_acm_integration).
 * Pure, top-level.
 */
public final class AcmTier {
	public static final int MIXED = -1;
	public static final int ROOKIE = 0;
	public static final int VETERAN = 1;
	public static final int ACE = 2;
	public static final int DEFAULT = MIXED;

	private AcmTier() {
	}

	public static int clamp(int tier) {
		return tier == ROOKIE || tier == VETERAN || tier == ACE ? tier : MIXED;
	}

	/** rookie / veteran / ace / mixed (case-insensitive); anything else -> Integer.MIN_VALUE. */
	public static int parse(String name) {
		if (name == null) return Integer.MIN_VALUE;
		String n = name.trim().toLowerCase(java.util.Locale.ROOT);
		if (n.equals("rookie")) return ROOKIE;
		if (n.equals("veteran")) return VETERAN;
		if (n.equals("ace")) return ACE;
		if (n.equals("mixed")) return MIXED;
		return Integer.MIN_VALUE;
	}

	public static String name(int tier) {
		int t = clamp(tier);
		if (t == ROOKIE) return "rookie";
		if (t == VETERAN) return "veteran";
		if (t == ACE) return "ace";
		return "mixed";
	}
}
