package com.yourname.radaraddon.bread.hardkill;

import java.util.function.BiPredicate;

/**
 * BREAD-B2A 3.3 type rule, pure: a type may be shot down only if it is on the whitelist tag and on neither
 * no_effect_by_aps nor bomb. Bread's own rule ("any projectile not in the two tags") is deliberately not used: it
 * would shoot CBC shells and anti-air missiles. {@code inTag.test(tag, id)} answers tag membership (runtime: entity type
 * tags; offline: the tag JSON files).
 */
public final class BreadApsEligibility {
	public static final String TARGETS = "radaraddon:aps_hardkill_targets";
	public static final String NO_EFFECT = "radaraddon:no_effect_by_aps";
	public static final String BOMB = "radaraddon:bomb";

	private BreadApsEligibility() {}

	public static boolean eligible(String id, BiPredicate<String, String> inTag) {
		return id != null && inTag.test(TARGETS, id) && !inTag.test(NO_EFFECT, id) && !inTag.test(BOMB, id);
	}
}
