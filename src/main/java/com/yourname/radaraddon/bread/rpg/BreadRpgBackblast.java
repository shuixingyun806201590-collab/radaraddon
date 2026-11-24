package com.yourname.radaraddon.bread.rpg;

/**
 * BREAD-B2A Q3 back-blast cone, pure (no Minecraft types, tested offline). Bread 2.7.0 had no back-blast; numbers are
 * the user's 11-24 defaults: 6 blocks behind the shooter, half angle 30 degrees, 8 damage within 2 blocks falling
 * linearly to 2 at 6 blocks, nothing outside the cone. The world side lives in {@link BreadRpgBackblastFx}.
 */
public final class BreadRpgBackblast {
	public static final double LENGTH = 6.0;
	public static final double HALF_ANGLE_DEG = 30.0;
	public static final double NEAR = 2.0;
	public static final float NEAR_DAMAGE = 8.0F;
	public static final float FAR_DAMAGE = 2.0F;
	/** A wall this close behind the shooter reflects the blast onto the shooter. */
	public static final double WALL_CHECK = 2.5;
	public static final float WALL_DAMAGE = 4.0F;
	public static final int BURN_SECONDS = 3;
	public static final double PUSH = 0.6;
	private static final double COS_HALF = Math.cos(Math.toRadians(HALF_ANGLE_DEG));

	private BreadRpgBackblast() {}

	/**
	 * Damage at point (px,py,pz) for a shooter whose eye is (ex,ey,ez) looking along (lx,ly,lz); 0 outside the cone.
	 * The cone axis is the reverse of the look vector.
	 */
	public static float damageAt(double ex, double ey, double ez, double lx, double ly, double lz, double px, double py, double pz) {
		double len = Math.sqrt(lx * lx + ly * ly + lz * lz);
		if (!(len > 1e-9)) {
			return 0.0F;
		}
		double bx = -lx / len, by = -ly / len, bz = -lz / len;
		double dx = px - ex, dy = py - ey, dz = pz - ez;
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (!(dist > 1e-6) || dist > LENGTH + 1e-9) {
			return 0.0F;
		}
		double cos = (dx * bx + dy * by + dz * bz) / dist;
		if (cos < COS_HALF - 1e-9) {
			return 0.0F;
		}
		if (dist <= NEAR) {
			return NEAR_DAMAGE;
		}
		double t = (dist - NEAR) / (LENGTH - NEAR);
		return (float) (NEAR_DAMAGE + (FAR_DAMAGE - NEAR_DAMAGE) * t);
	}
}
