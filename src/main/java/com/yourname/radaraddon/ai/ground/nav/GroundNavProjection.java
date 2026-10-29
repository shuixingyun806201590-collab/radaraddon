package com.yourname.radaraddon.ai.ground.nav;

/** Result of projecting a point on a {@link GroundRoute}: segment, parameter, arc length, distance and the foot point. */
public final class GroundNavProjection {
	public int seg;
	public double t, s, distance, x, z;
}
