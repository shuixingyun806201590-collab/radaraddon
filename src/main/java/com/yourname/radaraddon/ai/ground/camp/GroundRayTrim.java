package com.yourname.radaraddon.ai.ground.camp;

/**
 * GV-5 answer to the GV-4 risk "{@code level.clip} under VS hits the tank's own hull": the game-side sight ray
 * ({@code GroundTacSight.rayClear}) clips from the eye to the target point; VS includes ship blocks in that clip, so a ray that starts
 * inside (or crosses) the tank's own hull, or ends on the target's own hull (a player vehicle aimed at its centre), would read as blocked.
 * <ul>
 * <li>{@link #passT}: where the segment has passed through the own hull's world box (0 when it misses it): the clip starts there;</li>
 * <li>{@link #verdict}: per clip result: MISS → clear; a hit on the own hull → retry past it; a hit on another hull whose box holds the ray
 * end (the target vehicle itself) → clear; anything else → blocked. After {@link #MAX_RETRIES} own-hull retries the ray counts blocked.</li>
 * </ul>
 * Pure Java, top-level class.
 */
public final class GroundRayTrim {
	public static final int CLEAR = 0, BLOCKED = 1, RETRY = 2;
	public static final int MAX_RETRIES = 3;
	/** Past an own-hull block the next clip starts this far on (m). */
	public static final double STEP_PAST = 0.3;

	private GroundRayTrim() {
	}

	/**
	 * Parameter t ∈ [0, 1] at which the segment a → b has passed through the box: the exit of its crossing (1 when b is still inside),
	 * 0 when the segment never touches the box. A start inside the box gives the exit; a segment that dips through the box (an eye
	 * above the deck looking down past the nose) skips the whole crossing.
	 */
	public static double passT(double ax, double ay, double az, double bx, double by, double bz, double x0, double y0, double z0, double x1, double y1, double z1) {
		double[] t = {0.0, 1.0};
		if (!clipAxis(ax, bx - ax, x0, x1, t) || !clipAxis(ay, by - ay, y0, y1, t) || !clipAxis(az, bz - az, z0, z1, t)) return 0.0;
		return t[1];
	}

	/** Liang–Barsky: narrows [t0, t1] to the slab lo ≤ a + t·d ≤ hi; false when empty. */
	private static boolean clipAxis(double a, double d, double lo, double hi, double[] t) {
		if (Math.abs(d) < 1.0e-12) return a >= lo && a <= hi;
		double ta = (lo - a) / d, tb = (hi - a) / d;
		if (ta > tb) {
			double s = ta;
			ta = tb;
			tb = s;
		}
		t[0] = Math.max(t[0], ta);
		t[1] = Math.min(t[1], tb);
		return t[0] <= t[1];
	}

	/** Whether (x, y, z) lies in the box grown by {@code grow} on every side. */
	public static boolean inside(double x, double y, double z, double x0, double y0, double z0, double x1, double y1, double z1, double grow) {
		return x >= x0 - grow && x <= x1 + grow && y >= y0 - grow && y <= y1 + grow && z >= z0 - grow && z <= z1 + grow;
	}

	/**
	 * @param hit           the clip hit a block
	 * @param hitShip       VS ship id of the hit block (0 = world terrain)
	 * @param ownShip       this tank's ship id
	 * @param endInHitShip  the ray end lies in the hit ship's world box (the target vehicle itself)
	 * @param retries       own-hull retries already made for this ray
	 */
	public static int verdict(boolean hit, long hitShip, long ownShip, boolean endInHitShip, int retries) {
		if (!hit) return CLEAR;
		if (ownShip != 0 && hitShip == ownShip) return retries < MAX_RETRIES ? RETRY : BLOCKED;
		if (hitShip != 0 && endInHitShip) return CLEAR;
		return BLOCKED;
	}
}
