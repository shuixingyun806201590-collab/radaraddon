package com.yourname.radaraddon;

/**
 * How many ticks after launch a guided round may fuze (pure, no Minecraft types: tested offline).
 *
 * <p>Named air-to-air and air-defence rounds (R-37M, AIM-54C, AIM-260A, ESSM, SM-6, S-400, PAC) used the generic 25-tick
 * arming time. At 10-14 blocks/tick that is 250-350 blocks of flight without a fuze: a close shot reached its target
 * unarmed, NavalWarhead.explode refused it without a word, and the round broke up harmlessly (user 11-02: "R37 hits do
 * no damage"). A real AAM arms within a few hundred metres; the AI's own AAMs already stamp 8 / 12 ticks
 * (FighterAirPilot, TacWeapons). Own-ship protection does NOT come from this time: occupyingLaunchShip,
 * shouldIgnoreImpact / isOwnShipHit and isOwnShipBlast (5 s window) still apply on top.
 */
public final class MunitionArmingRule {
	/** Generic missile / bomb arming time (unchanged). */
	public static final int DEFAULT_TICKS = 25;
	/** Air-to-air / air-defence rounds: about 60-110 blocks at their launch speeds, the AI ARH value is 12, IR 8. */
	public static final int AIR_DEFENSE_TICKS = 8;

	private MunitionArmingRule() {}

	/**
	 * @param override   a fuse stamped on the round (rack GUI, AI launcher, S-25), or -1
	 * @param max        upper clamp of a stamped fuse
	 * @param podDefault default of a rocket-pod round without a stamped fuse, or -1 when the round is no pod rocket
	 * @param airDefense the round is a named air-to-air / air-defence FleetRound
	 */
	public static int ticks(int override, int max, int podDefault, boolean airDefense) {
		if (override >= 0) return Math.max(0, Math.min(max, override));
		if (podDefault >= 0) return podDefault;
		return airDefense ? AIR_DEFENSE_TICKS : DEFAULT_TICKS;
	}
}
