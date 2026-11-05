package com.yourname.radaraddon.crane;

/**
 * Hoist rope and hook (BOOM-3, user 11-03: "加起升钢索和吊钩"). Pure maths, no game classes, so the offline harness can
 * run it. The hook hangs as its own level of the turret tree below the boom head: the level's turn is the plumb angle
 * (it cancels the boom's luff so the hook stays upright), its controller's value is the rope length in blocks.
 * <p>
 * Geometry, boom head frame (blocks, from the head's centre): the rope leaves the guide sheave under the drum, centre
 * {@link #PIVOT_DOWN} below the head centre; the hook's centre hangs {@link #HANG0} + length plumb below that.
 * At length 0 with the boom level that is exactly the cell under the head (its assembly seat).
 */
public final class CraneHoistMath {
	private CraneHoistMath() {}

	/** Longest rope (blocks) and the default lower limit for a fresh hook. */
	public static final float REACH = 32.0F, DEFAULT_MAX = 16.0F;
	/** Default hoist speed, blocks per second (same range as the boom: TelescopicBoomMath.clampSlew). */
	public static final float DEFAULT_SLEW = 2.0F;
	/**
	 * Guide sheave centre below the head centre (head frame), and its radius. Low in the head so the plumb rope clears the
	 * boom behind the head up to the 80 deg luff limit: the rope's distance from the boom axis is PIVOT_DOWN + s / tan(luff)
	 * at s blocks behind the head centre, more than the inner section's half width (7 px) from s = 0.5 on.
	 */
	public static final double PIVOT_DOWN = 6.5 / 16.0, SHEAVE_RADIUS = 2.0 / 16.0;
	/** Hook centre below the sheave centre at rope length 0: 1 block below the head centre in all (head-frame down). */
	public static final double HANG0 = 1.0 - PIVOT_DOWN;
	/** Rope end on the hook, above the hook's centre (hook frame). */
	public static final double HOOK_TOP = 7.0 / 16.0;

	/**
	 * Turn (degrees, right-hand about +axis, as VecHelper.rotate) that brings the level's own up (0,1,0) onto the world's
	 * up seen in the host frame ({@code ux, uy, uz}), projected on the plane across {@code axis} (0 x, 1 y, 2 z).
	 * A Y axis, or a world up along the axis, has nothing to cancel: 0.
	 */
	public static double plumbAngle(int axis, double ux, double uy, double uz) {
		if (axis == 0) {
			return Math.hypot(uy, uz) < 1.0E-9 ? 0.0 : Math.toDegrees(Math.atan2(uz, uy));
		}
		if (axis == 2) {
			return Math.hypot(ux, uy) < 1.0E-9 ? 0.0 : Math.toDegrees(Math.atan2(-ux, uy));
		}
		return 0.0;
	}

	/**
	 * Hook centre relative to the head centre, host frame: the sheave (head-frame down by PIVOT_DOWN) then plumb down by
	 * HANG0 + length along the world's down seen in the host frame ({@code dx, dy, dz}, unit).
	 */
	public static double[] hang(double length, double dx, double dy, double dz) {
		double k = HANG0 + clampLength(length, 0.0F, REACH);
		return new double[] {dx * k, -PIVOT_DOWN + dy * k, dz * k};
	}

	/** World heading (degrees, VecHelper Y sense) of a frame whose own +z points along the world's ({@code fx}, {@code fz}). */
	public static double heading(double fx, double fz) {
		return Math.toDegrees(Math.atan2(fx, fz));
	}

	/**
	 * Cargo level's pinned turn when it is grabbed (C2): cancels the hook level's heading, so the grabbed blocks start in
	 * their world orientation (they then turn with the crane, held at this angle).
	 */
	public static float cargoAngle(double fx, double fz) {
		return (float) -heading(fx, fz);
	}

	/** Rope length inside [min, max] (blocks). */
	public static float clampLength(double length, float min, float max) {
		if (Double.isNaN(length)) {
			return min;
		}
		return (float) Math.max(min, Math.min(max, length));
	}
}
