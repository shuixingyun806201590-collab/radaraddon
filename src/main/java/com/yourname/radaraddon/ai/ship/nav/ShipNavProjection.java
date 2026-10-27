package com.yourname.radaraddon.ai.ship.nav;

/** Result of {@link ShipRoute#project}: the nearest route point to a position, as segment index, arc length, and signed lateral offset. */
public final class ShipNavProjection {
	/** Segment index (0..n-2) and parameter along it. */
	public int seg;
	public double t;
	/** Arc length of the nearest point and its world position / tangent heading. */
	public double s, x, z, heading;
	/** Signed lateral offset of the queried position: positive = to starboard of the route direction. */
	public double lateral;
	/** Distance from the queried position to the nearest point. */
	public double distance;

	public ShipNavProjection() {
	}
}
