package com.yourname.radaraddon.limb;

/**
 * LIMB-11: a station's settings as its ship's tentacles read them (LimbStation#settings): swing and attack (percent), the
 * stand-by pose, the automatic grab's targets (LimbStationRules), and the game time after which they are stale (the
 * station no longer ticks: broken, unloaded, off the ship). Immutable. Top-level class.
 */
public final class LimbStationSettings {
	/** No station on the ship: plain strikes, the scorpion's tail, no automatic grab. */
	public static final LimbStationSettings DEFAULT = new LimbStationSettings(100, 100, LimbStationRules.STANDBY_SCORPION, 0, Long.MAX_VALUE);
	public final int swing, attack, standby, auto;
	public final long until;

	public LimbStationSettings(int swing, int attack, int standby, int auto, long until) {
		this.swing = LimbStationRules.clampSwing(swing);
		this.attack = LimbStationRules.clampAttack(attack);
		this.standby = LimbStationRules.clampStandby(standby);
		this.auto = LimbStationRules.clampAuto(auto);
		this.until = until;
	}

	/** Swing / attack as factors (1 = as before). */
	public double swingK() {
		return swing / 100.0;
	}

	public double attackK() {
		return attack / 100.0;
	}
}
