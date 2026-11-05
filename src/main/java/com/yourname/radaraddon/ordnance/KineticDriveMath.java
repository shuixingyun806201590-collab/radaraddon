package com.yourname.radaraddon.ordnance;

/**
 * Kinetic drive (KD-1, user 11-03: "别的只需要通入转速和应力就能控制旋转和转速，我们却是点 GUI"). Pure maths, no game
 * classes, so the offline harness can run it. Create's own conventions: a bearing turns RPM * 0.3 deg per tick (6 deg/s
 * per RPM, KineticBlockEntity.convertToAngular), a piston / rope pulley moves RPM / 512 blocks per tick (convertToLinear).
 */
public final class KineticDriveMath {
	private KineticDriveMath() {}

	/** Stress impact (SU per RPM) of a driven turret and of each drive block - Create's mechanical bearing default. */
	public static final float STRESS_IMPACT = 4.0F;
	/** An aim command (seat, CC, controller, AI) keeps a powered turret in aim mode this long (ticks). */
	public static final long AIM_HOLD_TICKS = 40L;

	/** Degrees per tick a bearing turns at {@code rpm} (signed), as KineticBlockEntity.convertToAngular. */
	public static float degPerTick(float rpm) {
		return rpm * 3.0F / 10.0F;
	}

	/** Slew (deg/s, unsigned) for a turning level driven at {@code rpm}: the bearing rate, capped at {@code max}. */
	public static float degPerSecond(float rpm, float max) {
		return Math.min(Math.abs(degPerTick(rpm)) * 20.0F, max);
	}

	/** Speed (blocks/s, unsigned) for a linear level (boom, hoist) driven at {@code rpm}: the piston rate, capped. */
	public static float blocksPerSecond(float rpm, float max) {
		return Math.min(Math.abs(rpm) / 512.0F * 20.0F, max);
	}

	/**
	 * One tick of a powered turret that nobody is aiming: it turns like a Create bearing, but stops at its limits (when
	 * limited). Returns the step to add to {@code angle}.
	 */
	public static float freeStep(float angle, float rpm, float min, float max, boolean limited) {
		float step = degPerTick(rpm);
		if (!limited) {
			return step;
		}
		float next = Math.max(min, Math.min(max, angle + step));
		return next - angle;
	}

	/**
	 * One tick of a powered turret being aimed: toward {@code diff} (degrees still to go, already the short way / inside
	 * the limits) at no more than the shaft allows; no power, no movement.
	 */
	public static float aimStep(float diff, float rpm, float maxDps) {
		float cap = degPerSecond(rpm, maxDps) / 20.0F;
		return Math.max(-cap, Math.min(cap, diff));
	}

	/** Drive block channel target: positive RPM goes to the "up / out" limit, negative to the other, 0 holds. */
	public static int direction(float rpm) {
		return rpm > 0.0F ? 1 : rpm < 0.0F ? -1 : 0;
	}

	/** LIFT-3: extra stress (SU per RPM) per 10 t hanging from the hooks a hoist drive works (user: 别太大, no limit). */
	public static final float HOIST_STRESS_PER_10T = 0.25F;

	/**
	 * Stress impact (SU per RPM) of a drive block with {@code loadKg} hanging from its hooks (0 for the other channels):
	 * the bearing default plus a small share of the load, no cap. 100 t adds 2.5.
	 */
	public static float driveStress(double loadKg) {
		if (!(loadKg > 0.0) || !Double.isFinite(loadKg)) {
			return STRESS_IMPACT;
		}
		return STRESS_IMPACT + (float) (HOIST_STRESS_PER_10T * loadKg / 10000.0);
	}
}
