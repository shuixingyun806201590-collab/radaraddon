package com.yourname.radaraddon.parachute;

/**
 * PC-4 (user 11-12 "再做一个火箭反推的降落伞吧 主要应用在vs坦克实体 降落"): a parachute-and-retro-rocket landing system for
 * a VS ship (a tank), after the real parachute-rocket systems that land armoured vehicles - a cluster of big canopies
 * slows it to a steady sink, ground probes hang under it, and a rocket pack on the risers fires just before touchdown
 * so it meets the ground at walking speed. Pure: SI units (m = blocks, s, kg, N), the server applies the forces through
 * VsPhysics (RetroCanopyEntity); the tests and the web demo run the same numbers.
 * <ul>
 * <li>Deploy: a fall faster than {@link #FALL_TRIGGER} for {@link #FALL_TICKS} ticks with at least {@link #MIN_HEIGHT}
 * of air under it (or a redstone pulse).</li>
 * <li>Canopies: drag against the whole velocity, {@code m g (|v| / sink)^2}, so the load settles at {@link #sink} -
 * {@link #DESIGN_SINK} up to {@link #DESIGN_MASS}, faster for a heavier one; opening over {@link #DEPLOY_TICKS}, the
 * pull never over {@link #MAX_PULL_G} g net (the opening shock spread out). They also right the load
 * ({@link #upright}, on {@link #inertia}).</li>
 * <li>Retro rockets (user 11-12 "根据自身下降速率来推出多久开始反推 而且不可能像动画那样离地面这么近才反推"): from its own
 * sink rate the load works out how long the burn takes at a gentle {@link #A_FIRE} braking, and so how many seconds
 * before the ground it must light ({@link #fireLead}: half the burn - a steady braking covers half the distance the
 * steady sink would) - but never later than {@link #MIN_FIRE_HEIGHT} up (user 11-12 "至少落地80格高就要开始减速了"): the
 * lead is the longer of the two; it lights when the time left to the ground at that sink comes down to it
 * ({@link #shouldFire}) - 60 t at 8 m/s: 80 m up, 10 s ahead, an even 0.04 g braking for 20 s. Then each tick the thrust asks for just the
 * deceleration that ends at zero speed on the ground ({@link #thrust}), never more than {@link #A_MAX}; idle while the
 * canopies alone brake enough ({@link #rocket}); at most {@link #BURN_TICKS} ticks of thrust in all.</li>
 * <li>Down: within {@link #TOUCH} of the ground and slower than {@link #TOUCH_SPEED} for {@link #TOUCH_TICKS} ticks - the
 * canopies are released.</li>
 * </ul>
 * Top-level class.
 */
public final class RetroMath {
	private RetroMath() {}

	/** VS gravity (m/s^2), as the project's other ship forces use. */
	public static final double G = 10.0;
	/** The steady sink under the canopies (m/s) for loads up to DESIGN_MASS (kg). */
	public static final double DESIGN_SINK = 8.0, DESIGN_MASS = 60000.0;
	/** Opening: ticks to full drag (after BAG_TICKS of line stretch); the most net deceleration the canopies give (g). */
	public static final int DEPLOY_TICKS = 30, BAG_TICKS = 4;
	public static final double MAX_PULL_G = 4.0;
	/**
	 * Retro rockets: the braking they light for (m/s^2, 0.4 g - a long, even burn), the most they give, the height (m) they
	 * light the earlier by, the sink they stop at (m/s), how long they can burn (ticks).
	 */
	public static final double A_FIRE = 4.0, A_MAX = 40.0, FIRE_MARGIN = 0.4, STOP_SPEED = 0.3;
	public static final int BURN_TICKS = 600;
	/** The rockets light at least this high (m): the braking starts no lower, however slow the sink. */
	public static final double MIN_FIRE_HEIGHT = 80.0;
	/** Deploy: falling faster than this (m/s, down is negative) for FALL_TICKS ticks, with this much air below (m). */
	public static final double FALL_TRIGGER = -12.0, MIN_HEIGHT = 20.0;
	public static final int FALL_TICKS = 5;
	/** Down: this near the ground (m) and slower than TOUCH_SPEED (m/s), TOUCH_TICKS ticks running (resting on it, not still settling onto it). */
	public static final double TOUCH = 0.15, TOUCH_SPEED = 0.2;
	/** The sink the rockets bring it onto the ground at (m/s), pushing all the way down. */
	public static final double LAND_SPEED = 0.5;
	public static final int TOUCH_TICKS = 5;
	/**
	 * Righting: the angular acceleration asked per radian of tilt (1/s^2) and per rad/s of spin (1/s) - critically damped,
	 * about a second and a half to settle - on the inertia of the hull's box ({@link #inertia}, the low estimate).
	 */
	public static final double UPRIGHT_KP = 2.0, UPRIGHT_KD = 2.8;

	/** The steady sink (m/s) for a load of {@code mass} kg under the full cluster. */
	public static double sink(double mass) {
		return DESIGN_SINK * Math.sqrt(Math.max(1.0, mass / DESIGN_MASS));
	}

	/** How open the canopies are {@code ticks} after the pull (0..1): nothing while the lines stretch, then quick, easing to full. */
	public static double open(double ticks) {
		double p = clamp((ticks - BAG_TICKS) / (DEPLOY_TICKS - BAG_TICKS), 0.0, 1.0);
		return 1.0 - (1.0 - p) * (1.0 - p);
	}

	/**
	 * The canopies' drag (N) on a load of {@code mass} moving at {@code v} (m/s), {@code open} 0..1: against the
	 * velocity, {@code m g (|v| / sink)^2} - the weight at the steady sink - never past {@code (1 + MAX_PULL_G) m g}.
	 */
	public static double[] drag(double[] v, double mass, double open) {
		double speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
		if (speed < 1.0E-6 || open <= 0.0) {
			return new double[] {0.0, 0.0, 0.0};
		}
		double vt = sink(mass);
		double f = Math.min(mass * G * (speed / vt) * (speed / vt) * open, mass * G * (1.0 + MAX_PULL_G));
		return new double[] {-v[0] / speed * f, -v[1] / speed * f, -v[2] / speed * f};
	}

	/** Deploy now: the fall has been fast for {@code fastTicks} ticks and there is {@code height} of air below. */
	public static boolean shouldDeploy(int fastTicks, double height) {
		return fastTicks >= FALL_TICKS && height >= MIN_HEIGHT;
	}

	/**
	 * How long before the ground (s), at the sink {@code vy} (m/s), the rockets must light: the burn from that sink at
	 * A_FIRE takes {@code |vy| / A_FIRE}, and covers the distance the sink would in half that; but at least the time the
	 * sink takes to fall MIN_FIRE_HEIGHT (the braking starts no lower than that).
	 */
	public static double fireLead(double vy) {
		double v = Math.abs(vy);
		return Math.max(v / (2.0 * A_FIRE), MIN_FIRE_HEIGHT / Math.max(v, STOP_SPEED));
	}

	/**
	 * Light the rockets: sinking at {@code vy} (m/s, negative) with the ground {@code height} (m) below, the time left to
	 * the ground at that sink has come down to {@link #fireLead} (FIRE_MARGIN metres early).
	 */
	public static boolean shouldFire(double vy, double height) {
		return vy < -STOP_SPEED && height / -vy <= fireLead(vy) + FIRE_MARGIN / -vy;
	}

	/**
	 * The rockets' thrust (N, up) for a load of {@code mass} sinking at {@code vy} with the ground {@code height} below
	 * and the canopies pulling {@code dragUp} (N, up): the even deceleration that brings it onto the ground at
	 * {@link #LAND_SPEED} (slower than that, less than the weight: it settles back to it), on top of the weight the
	 * canopies do not hold, clamped to 0..{@code m (G + A_MAX)}; none once it has stopped sinking.
	 */
	public static double thrust(double mass, double vy, double height, double dragUp) {
		if (vy >= -STOP_SPEED) {
			return 0.0;
		}
		double need = (vy * vy - LAND_SPEED * LAND_SPEED) / (2.0 * Math.max(height, 0.05));
		return clamp(mass * (G + need) - dragUp, 0.0, mass * (G + A_MAX));
	}

	/**
	 * The rockets this tick (N, up): pushing only while the time left to the ground at its sink is within the lead
	 * ({@link #shouldFire}), as {@link #thrust} asks; otherwise idle (0) - before the lead, or when the canopies alone brake
	 * enough (a late, fast opening slows it below the plan: the rockets wait for the lead again and burn nothing meanwhile).
	 */
	public static double rocket(double mass, double vy, double height, double dragUp) {
		return shouldFire(vy, height) ? thrust(mass, vy, height, dragUp) : 0.0;
	}

	/** Down: near the ground and slow. */
	public static boolean touched(double height, double vy) {
		return height <= TOUCH && vy > -TOUCH_SPEED;
	}

	/**
	 * The inertia (kg m^2) to right a hull of {@code mass} by, from its box {@code sx x sy x sz} (m): a solid box about a
	 * level axis through it, the shorter level side - the low end, so a real hull (heavier at the ends, or longer) only
	 * turns slower than asked, never overshoots.
	 */
	public static double inertia(double mass, double sx, double sy, double sz) {
		double h = Math.max(sy, 1.0), w = Math.max(Math.min(sx, sz), 1.0);
		return mass * (h * h + w * w) / 12.0;
	}

	/**
	 * The righting torque (N m) the canopies give a load of {@code inertia} (kg m^2) whose up is {@code up} (world, unit)
	 * spinning at {@code omega} (rad/s): toward upright, against the spin (the risers damp a twist too).
	 */
	public static double[] upright(double[] up, double[] omega, double inertia) {
		double cos = clamp(up[1], -1.0, 1.0), angle = Math.acos(cos);
		double ax = 0.0, ay = 0.0, az = 0.0;
		if (angle > 0.01) {
			// up x (0, 1, 0) = (-up.z, 0, up.x): the axis that turns up toward world up
			double cx = -up[2], cz = up[0], len = Math.sqrt(cx * cx + cz * cz);
			if (len > 1.0E-9) {
				ax = cx / len * angle;
				az = cz / len * angle;
			}
		}
		double k = Math.max(inertia, 1.0);
		return new double[] {(UPRIGHT_KP * ax - UPRIGHT_KD * omega[0]) * k, (UPRIGHT_KP * ay - UPRIGHT_KD * omega[1]) * k,
				(UPRIGHT_KP * az - UPRIGHT_KD * omega[2]) * k};
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}
}
