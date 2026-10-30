package com.yourname.radaraddon.ai.ground.nav;

/**
 * One dynamic obstacle snapshot for the local layer: a VS hull, a player / entity, or another AI vehicle (kind {@link #FRIEND} when it
 * publishes reservations in the same {@link GroundReservations}; its {@code id} is then the reservation slot). Position and velocity are
 * world-horizontal; {@code radius} is the circumscribed horizontal radius (half the box diagonal), used for circles; friends also carry
 * their heading and hull half sizes so two tanks side by side are tested as oriented boxes. {@code priority} orders friends: the lower
 * number keeps its plan, the higher yields (PL-007 L4 "位置预约").
 */
public final class GroundContact {
	public static final int OTHER = 0, FRIEND = 1;
	public int id, kind, priority;
	public double x, z, vx, vz, radius;
	/** Heading and hull half sizes (friends only: the local layer tests oriented boxes; other contacts are circles). */
	public double heading, halfLength, halfWidth;

	public GroundContact() {
	}

	public GroundContact(int id, int kind, double x, double z, double vx, double vz, double radius) {
		this.id = id;
		this.kind = kind;
		this.x = x;
		this.z = z;
		this.vx = vx;
		this.vz = vz;
		this.radius = radius;
	}
}
