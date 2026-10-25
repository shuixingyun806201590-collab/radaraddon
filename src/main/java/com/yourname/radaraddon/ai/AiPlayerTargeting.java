package com.yourname.radaraddon.ai;

/**
 * Non-campaign TAOV air AI and players (TK-006 suspect c, fix #8). Since 10-12 MixinTaovAirTargeter hands TAOV's air targeter an
 * empty player list outside campaigns, so it attacks VS ships only (a player sitting in a VS vehicle counts as that ship). On:
 * TAOV's own player list is used again (still through the arena filter). Off by default and after every server start;
 * {@code /radar_ai target_players on|off}. Read from TAOV's targeter by reflection (no hard reference from the mixin). Top-level class.
 */
public final class AiPlayerTargeting {
	private static volatile boolean on;

	private AiPlayerTargeting() {
	}

	public static boolean enabled() {
		return on;
	}

	public static void set(boolean value) {
		on = value;
	}
}
