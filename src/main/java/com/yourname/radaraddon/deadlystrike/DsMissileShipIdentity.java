package com.yourname.radaraddon.deadlystrike;

import java.util.Locale;

/**
 * PERF-PHYS / MS-ID 11-06 (user: "导弹舰…它死后会随机给下一个ai套上垂发导弹攻击"): is this hull a missile ship (xgetl) right now.
 * TAOV reuses ship ids from its pool for other blueprints (184 was xgetl, then "swallow_t"; 214 a fighter, then xgetl), so the
 * VS slug and names remembered per ship id (DsPolicyStore host / schematic) describe an earlier tenant. Only what the hull carries
 * now decides: the campaign unit's blueprint, else TAOV's current AI_INFO name, else (no AI network at all) a schematic block
 * entity in its yard. Pure, no world types (offline test test_perf_ship_phys.py).
 */
public final class DsMissileShipIdentity {
	private DsMissileShipIdentity() {}

	/** Blueprint / slug / schematic name that means xgetl ("default:xgetl", "default-xgetl", "ai_campaign_x-xgetl"…). */
	public static boolean named(String raw) {
		if (raw == null || raw.isBlank()) return false;
		String s = raw.toLowerCase(Locale.ROOT).trim();
		int cut = Math.max(s.lastIndexOf('/'), s.lastIndexOf(':'));
		if (cut >= 0 && cut < s.length() - 1) s = s.substring(cut + 1);
		if (s.equals("xgetl") || s.equals("default-xgetl")) return true;
		int dash = s.lastIndexOf('-');
		return dash > 0 && s.substring(dash + 1).equals("xgetl");
	}

	/**
	 * @param campaignBlueprint the campaign unit's blueprint, null when the hull is no campaign unit
	 * @param aiInfoName        TAOV's AI_INFO name on the hull now, "" when it has no AI network
	 * @param schematicName     xgetl-looking schematic block entity name found in the yard ("" when none); only read when both above are absent
	 */
	public static boolean decide(String campaignBlueprint, String aiInfoName, String schematicName) {
		if (campaignBlueprint != null && !campaignBlueprint.isBlank()) return named(campaignBlueprint);
		if (aiInfoName != null && !aiInfoName.isBlank()) return named(aiInfoName);
		return named(schematicName);
	}

	/** decide() needs the yard scan only when there is neither a campaign blueprint nor an AI_INFO name. */
	public static boolean needsYardScan(String campaignBlueprint, String aiInfoName) {
		return (campaignBlueprint == null || campaignBlueprint.isBlank()) && (aiInfoName == null || aiInfoName.isBlank());
	}
}
