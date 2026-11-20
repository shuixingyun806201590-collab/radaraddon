package com.yourname.radaraddon.client.bread;

/** Recoil and reload dip. Pure numbers so the offline test can compile this class alone. */
public final class BreadHmgAnim {
	private BreadHmgAnim() {}

	public static double recoil(double ticksSinceShot) {
		if (Double.isNaN(ticksSinceShot) || ticksSinceShot < 0 || ticksSinceShot >= 3) return 0;
		return 1.5 * (1.0 - ticksSinceShot / 3.0);
	}

	public static double reloadDip(double ticksIntoReload, int reloadTicks) {
		if (reloadTicks <= 0 || ticksIntoReload < 0 || ticksIntoReload > reloadTicks) return 0;
		if (ticksIntoReload <= 10) return 20.0 * (ticksIntoReload / 10.0);
		if (ticksIntoReload >= reloadTicks - 10) return 20.0 * ((reloadTicks - ticksIntoReload) / 10.0);
		return 20;
	}
}
