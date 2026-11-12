package com.yourname.radaraddon.parachute;

/**
 * PC-5 (user 11-12 "那就正好做一下飞机用的减速伞", "主要是看战斗机的"): a fighter's drag chute (减速伞) for a VS ship,
 * after the reference photos in the card (J-10, F-16, Typhoon: one ribbon canopy on a riser from the fin root; Su-27,
 * Su-30, J-11: a pair of cruciform canopies from the tail cone; MiG-29: one cruciform) - out after main-gear touchdown,
 * let go at taxi speed. One canopy's numbers here; a pair pulls twice. Pure: SI units (m = blocks, s, kg, N); the
 * server applies the force through VsPhysics (DragCanopyEntity); the tests and the web demo run the same numbers.
 * <ul>
 * <li>Drag against the whole velocity, {@code K v^2} a canopy once open ({@link #open}: as RoundShape draws it filling),
 * {@link #K} giving the design aircraft {@link #DESIGN_DECEL} at {@link #DESIGN_SPEED}; below {@link #KNEE} it falls off
 * only as {@code K KNEE v} (r2 / r3, user 11-12 "感觉减速的时间太长了", "可能还要快一点"): a real fighter's chute gives
 * about 0.2 g (a Su-27's pair 0.45 g) and the wheel brakes stop it, rolling some 600 m; a VS aircraft has no brakes, so
 * the chute pulls much harder and holds on at low speed - one canopy rolls a 30 t jet from 72 m/s to taxi speed in about
 * 380 m / 13 s, a pair in about 230 m / 7.5 s. Never more than {@link #MAX_G} (the opening shock spread), never enough in a tick to reverse it.</li>
 * <li>Deploy: armed, the main gear on the ground {@link #GROUND_TICKS} and rolling at least {@link #V_AUTO}
 * ({@link #autoDeploy}); or a redstone pulse. Above {@link #V_TEAR} while it opens, the shock tears it away
 * ({@link #tears}).</li>
 * <li>Release: slower than {@link #V_RELEASE} for {@link #SLOW_TICKS} - it is jettisoned.</li>
 * </ul>
 * Top-level class.
 */
public final class DragChuteMath {
	private DragChuteMath() {}

	public static final double G = 10.0, DT = 0.05;
	/** The design aircraft (a block-built fighter, kg), its touchdown speed (m/s) and the braking one canopy gives it there (m/s^2). */
	public static final double DESIGN_MASS = 30000.0, DESIGN_SPEED = 60.0, DESIGN_DECEL = 12.0;
	/** Below this (m/s) the pull falls off only linearly: the chute stands in for the wheel brakes a VS aircraft lacks. */
	public static final double KNEE = 60.0;
	/** One open canopy's drag per (m/s)^2 (N s^2 / m^2). */
	public static final double K = DESIGN_MASS * DESIGN_DECEL / (DESIGN_SPEED * DESIGN_SPEED);
	/** Filling: from FILL_FROM to FULL_TICKS after the pull, as RoundShape draws the canopy. */
	public static final double FILL_FROM = 8.0, FULL_TICKS = 26.0;
	/** The most braking a canopy gives (g), the opening shock included. */
	public static final double MAX_G = 2.0;
	/** Speeds (m/s): torn away above while opening; auto-deployed from; released below; sagging below (looks). */
	public static final double V_TEAR = 90.0, V_AUTO = 15.0, V_RELEASE = 6.0, V_SAG = 12.0;
	/** Ticks on the ground before it deploys itself; ticks slow before it is released. */
	public static final int GROUND_TICKS = 10, SLOW_TICKS = 10;
	/** Drawn motion (r4): the coning and the shake (rad), the breathing (fraction). */
	public static final double SWAY_CONE = 0.05, SWAY_SHAKE = 0.012, PULSE = 0.025;
	/** The main gear is on the ground: this little air under the hull (m). */
	public static final double ON_GROUND = 1.5;

	/** How open the canopy is {@code ticks} after the pull (0..1): nothing while the lines stretch, then quick, easing to full. */
	public static double open(double ticks) {
		double p = clamp((ticks - FILL_FROM) / (FULL_TICKS - FILL_FROM), 0.0, 1.0);
		return 1.0 - (1.0 - p) * (1.0 - p);
	}

	/**
	 * One canopy's drag (N) on an aircraft of {@code mass} moving at {@code v} (m/s), {@code open} 0..1: against the velocity,
	 * {@code K max(|v|, KNEE) |v| open}, at most {@code MAX_G m g}, and at most what would take half its speed off in a tick.
	 */
	public static double[] drag(double[] v, double mass, double open) {
		double speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
		if (speed < 1.0E-6 || open <= 0.0) {
			return new double[] {0.0, 0.0, 0.0};
		}
		double f = Math.min(K * Math.max(speed, KNEE) * speed * open, Math.min(MAX_G * G * mass, mass * speed * 0.5 / DT));
		return new double[] {-v[0] / speed * f, -v[1] / speed * f, -v[2] / speed * f};
	}

	/** Torn away: still opening ({@code ticks} after the pull) and faster than V_TEAR - the shock breaks the riser link. */
	public static boolean tears(double speed, double ticks) {
		return ticks <= FULL_TICKS && speed > V_TEAR;
	}

	/** Armed, deploy now: the gear on the ground {@code groundTicks}, rolling at {@code speed} - fast enough to need it, not so fast it tears. */
	public static boolean autoDeploy(int groundTicks, double speed) {
		return groundTicks >= GROUND_TICKS && speed >= V_AUTO && speed <= V_TEAR;
	}

	/** Jettison now: slower than V_RELEASE for {@code slowTicks}. */
	public static boolean release(int slowTicks) {
		return slowTicks >= SLOW_TICKS;
	}

	/** How full the canopy stays at {@code speed} (0..1): below V_SAG it sags and empties (the riser pull is gone). */
	public static double fill(double speed) {
		return clamp(speed / V_SAG, 0.0, 1.0);
	}

	/**
	 * The way the canopy streams (not unit), as both the server (letting it go) and the client (drawing it) take it: along
	 * {@code dir} (unit, against the velocity), riding {@code ride} up in the wake; slower than V_SAG it sags behind and
	 * below as it empties ({@link #fill}).
	 */
	public static double[] trail(double[] dir, double speed, double ride) {
		double s = fill(speed);
		return new double[] {dir[0] * s, dir[1] * s - 0.8 * (1.0 - s) + ride, dir[2] * s};
	}

	/**
	 * {@code d} made unit and, if it would put the canopy into the ground, pitched up just enough: from the exit at
	 * height {@code atY}, its middle {@code reach} along it, {@code clearance} its radius there, kept over {@code floor}
	 * (NaN: nothing under it). The heading across is kept.
	 */
	public static double[] overFloor(double[] d, double atY, double floor, double reach, double clearance) {
		double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		double[] u = len < 1.0E-9 ? new double[] {0.0, 0.0, 1.0} : new double[] {d[0] / len, d[1] / len, d[2] / len};
		if (Double.isNaN(floor)) {
			return u;
		}
		double min = clamp((floor + clearance - atY) / reach, -1.0, 0.95), h = Math.hypot(u[0], u[2]);
		if (u[1] >= min || h < 1.0E-9) {
			return u;
		}
		double k = Math.sqrt(1.0 - min * min) / h;
		return new double[] {u[0] * k, min, u[2] * k};
	}

	/**
	 * How far a drawn value goes toward its target in {@code dtTicks} (the time since the last frame, in ticks) with time
	 * constant {@code tau} (ticks): the client eases what the server syncs once a tick (the trailing direction, the speed,
	 * the ground) every frame, so nothing steps at 20 Hz (r4, user 11-12 "主要是感觉帧数低").
	 */
	public static double ease(double dtTicks, double tau) {
		return dtTicks <= 0.0 ? 0.0 : 1.0 - Math.exp(-dtTicks / tau);
	}

	/**
	 * The canopy's sway off its stream (rad: across, up), {@code time} ticks, at {@code speed} (m/s), {@code seed} putting a
	 * pair out of step: a slow coning (about 0.5 Hz, a few degrees) and a quicker shake in the turbulent wake (2-3 Hz),
	 * both growing with the airspeed and gone at a standstill. Smooth in the time: drawn at any frame rate.
	 */
	public static double[] sway(double time, double speed, double seed) {
		double cone = fill(speed) * (0.4 + 0.6 * clamp(speed / DESIGN_SPEED, 0.0, 1.0)), shake = clamp(speed / 40.0, 0.0, 1.0);
		double across = SWAY_CONE * cone * Math.sin(0.157 * time + seed)
				+ SWAY_SHAKE * shake * (Math.sin(0.69 * time + 1.7 * seed) + 0.6 * Math.sin(0.97 * time + 2.9 * seed));
		double up = 0.7 * SWAY_CONE * cone * Math.cos(0.168 * time + seed)
				+ SWAY_SHAKE * shake * (0.9 * Math.sin(0.83 * time + 2.3 * seed) + 0.5 * Math.sin(1.21 * time + 0.4 * seed));
		return new double[] {across, up};
	}

	/** The canopy breathing in the wake: its width's fractional pulse (the length's goes the other way, half as much); fast, small, with the airspeed. */
	public static double pulse(double time, double speed, double seed) {
		double k = clamp(speed / 30.0, 0.0, 1.0);
		return PULSE * k * (Math.sin(1.1 * time + seed) + 0.5 * Math.sin(1.73 * time + 2.1 * seed));
	}

	/** The HUD drag chute handle's outcomes (r5). */
	public static final int HUD_NONE = 0, HUD_JETTISON = 1, HUD_DEPLOY = 2, HUD_SPENT = 3;

	/**
	 * The HUD drag chute handle (r5, user 11-12 "给它开个快捷键给机载雷达hud使用") on an aircraft with {@code housings}
	 * housings, {@code out} of them with a chute out and {@code packed} packed: any out - jettison them (the handle a
	 * second time); else any packed - deploy them; else all spent; none - nothing to pull.
	 */
	public static int hudAction(int housings, int out, int packed) {
		if (housings <= 0) {
			return HUD_NONE;
		}
		if (out > 0) {
			return HUD_JETTISON;
		}
		return packed > 0 ? HUD_DEPLOY : HUD_SPENT;
	}

	/** The torque (N m) a pull {@code f} (N) at {@code r} (m, from the centre of mass) gives: r x f - behind the centre, it straightens the aircraft into its track. */
	public static double[] torque(double[] r, double[] f) {
		return new double[] {r[1] * f[2] - r[2] * f[1], r[2] * f[0] - r[0] * f[2], r[0] * f[1] - r[1] * f[0]};
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}
}
