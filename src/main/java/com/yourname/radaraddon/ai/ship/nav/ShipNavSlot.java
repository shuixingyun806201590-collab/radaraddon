package com.yourname.radaraddon.ai.ship.nav;

/** An escort's station this tick (from {@link ShipNavFormation}): world point, heading of the formation there, speed of the station. */
public final class ShipNavSlot {
	public int index;
	public double x, z, heading, speed, s;
	/** Distance of the escort from its station last update (m). */
	public double error;

	public ShipNavSlot() {
	}
}
