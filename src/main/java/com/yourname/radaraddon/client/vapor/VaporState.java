package com.yourname.radaraddon.client.vapor;

/** VAPOR-1: one aircraft's smoothed vapour state, stepped by {@link VaporCondition#step}. Plain mutable data. */
public final class VaporState {
	/** Smoothed intensities, 0..1. */
	public double sheet, tip;
	/** Hysteresis: the effect is showing (its threshold is lowered to 85 %). */
	public boolean sheetOn, tipOn;
	/** Last inputs and raw targets, for the debug read-out. */
	public double n = 1, speed, clearance = Double.POSITIVE_INFINITY, heightAboveSea, sheetTarget, tipTarget;

	public void reset() {
		sheet = tip = sheetTarget = tipTarget = 0;
		sheetOn = tipOn = false;
	}
}
