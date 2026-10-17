package com.yourname.radaraddon.fleet;

/** Air target picked by a naval SAM burst. Top-level (runtime event data). */
public final class NavalAirHit {
	public static final NavalAirHit NONE = new NavalAirHit(0L, null);
	public final long id;
	public final Object ship;

	public NavalAirHit(long id, Object ship) {
		this.id = id;
		this.ship = ship;
	}
}
