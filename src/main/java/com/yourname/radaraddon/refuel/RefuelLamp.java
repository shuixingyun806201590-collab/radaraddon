package com.yourname.radaraddon.refuel;

/**
 * AR-1: the pod's lamp, shown on the pod and on the HUD alike. Red: the hose is not out, is moving, or has just let go
 * (cooldown); amber: ready, or attached but not taking fuel; green: fuel flowing. {@link #OFF} is kept for later (an
 * unpowered pod). Top-level class; no game classes.
 */
public final class RefuelLamp {
	private RefuelLamp() {}

	public static final int OFF = 0, RED = 1, AMBER = 2, GREEN = 3;

	public static int of(int reelState, int cooldown, boolean transferring) {
		if (cooldown > 0) {
			return RED;
		}
		if (reelState == RefuelReel.TRAILING) {
			return AMBER;
		}
		if (reelState == RefuelReel.CONTACT) {
			return transferring ? GREEN : AMBER;
		}
		return RED;
	}
}
