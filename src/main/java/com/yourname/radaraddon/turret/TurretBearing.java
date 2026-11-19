package com.yourname.radaraddon.turret;

/**
 * CREW-P3T part A: the angles between a turret and a direction, without game types. Yaw is Minecraft's (0 = +Z south,
 * 90 = −X west: clockwise seen from above), the convention of the ring ({@code TurretRingBlockEntity.command}: relative to
 * the turret as built, clockwise from above) and of the ground gunnery ({@code GroundGunFrame.yawDeg}); pitch is up
 * positive. Quaternions are {x, y, z, w}, ship → world. Pure Java. Top-level class.
 */
public final class TurretBearing {
	private TurretBearing() {}

	/** Minecraft yaw (deg) of a direction. */
	public static double yawDeg(double x, double z) {
		return Math.toDegrees(Math.atan2(-x, z));
	}

	/** Elevation (deg, up positive) of a direction. */
	public static double pitchDeg(double x, double y, double z) {
		return Math.toDegrees(Math.atan2(y, Math.sqrt(x * x + z * z)));
	}

	/** Into (−180, 180]. */
	public static double wrap(double deg) {
		double d = deg % 360.0;
		if (d > 180.0) {
			d -= 360.0;
		} else if (d <= -180.0) {
			d += 360.0;
		}
		return d;
	}

	/** {@code v} turned by the inverse of {@code q}: a world direction into the ship's frame. */
	public static double[] toShip(double[] q, double[] v) {
		// q^-1 * v * q with q^-1 = (-x, -y, -z, w)
		double x = -q[0], y = -q[1], z = -q[2], w = q[3];
		double tx = 2.0 * (y * v[2] - z * v[1]), ty = 2.0 * (z * v[0] - x * v[2]), tz = 2.0 * (x * v[1] - y * v[0]);
		return new double[] {v[0] + w * tx + (y * tz - z * ty), v[1] + w * ty + (z * tx - x * tz), v[2] + w * tz + (x * ty - y * tx)};
	}

	/**
	 * {yawDeg, pitchDeg} for a gun built facing {@code builtYawDeg} (Minecraft yaw of the trunnion's facing) on a ship
	 * turned by {@code shipRotation} to point along the world direction {@code worldDir}: the ring's yaw relative to the
	 * turret as built, and the elevation above the ship's deck plane. Null: no direction.
	 */
	public static double[] bearing(double[] shipRotation, double[] worldDir, double builtYawDeg) {
		double[] d = toShip(shipRotation, worldDir);
		double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		if (!(len > 1.0e-9) || !Double.isFinite(len)) {
			return null;
		}
		return new double[] {ringYaw(yawDeg(d[0], d[2]), builtYawDeg), pitchDeg(d[0], d[1], d[2])};
	}

	/** The ring's yaw (relative to the turret as built) that points a gun built facing {@code builtYawDeg} to ship-frame yaw {@code yawLocalDeg}. */
	public static double ringYaw(double yawLocalDeg, double builtYawDeg) {
		return wrap(yawLocalDeg - builtYawDeg);
	}

	/** The ship-frame yaw of a gun built facing {@code builtYawDeg} on a ring turned to {@code ringYawDeg}. */
	public static double localYaw(double ringYawDeg, double builtYawDeg) {
		return wrap(ringYawDeg + builtYawDeg);
	}
}
