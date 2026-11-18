package com.yourname.radaraddon.turret;

/**
 * PL-023 §10 (user 11-18: "有弹药的话直接弹药殉爆"; "1 封顶"): how hard a turret's ammunition goes off. Units: one big-cannon
 * projectile or one propellant charge / cartridge = 1, one autocannon round or cartridge = {@link #AUTO_UNIT}. No
 * ammunition, no blast. The power is the destruction service's HE power (CBC's own HE shell is 8); capped at
 * {@link #CAP} = three such shells. Pure Java. Top-level class.
 */
public final class TurretCookoff {
	/** Power of the blast with the first unit, and what every further unit adds. */
	public static final double BASE = 3.0, PER_UNIT = 0.5;
	/** The cap: three CBC HE shells (8 each). */
	public static final double CAP = 24.0;
	public static final double AUTO_UNIT = 0.1;
	/** Ticks of holding a wrench on the ring to put a blown-off turret back (about 8 s; a click repeats every 4 ticks). */
	public static final int REATTACH_CLICKS = 40;
	/** Game ticks after which an abandoned reattachment starts over (as a track repair keeps its progress for 30 s). */
	public static final int REATTACH_KEEP = 600;

	private TurretCookoff() {}

	/** Blast power for {@code units} of ammunition; 0 when there is none (the turret only jams). */
	public static double power(double units) {
		if (!(units > 0.0)) {
			return 0.0;
		}
		return Math.min(CAP, BASE + PER_UNIT * Math.max(0.0, units - 1.0));
	}

	/** Reattachment progress after one more click at {@code now}; a pause over {@link #REATTACH_KEEP} starts over. */
	public static int reattachStep(int progress, long lastClick, long now) {
		if (progress > 0 && (now < lastClick || now - lastClick > REATTACH_KEEP)) {
			progress = 0;
		}
		return Math.min(REATTACH_CLICKS, progress + 1);
	}
}
