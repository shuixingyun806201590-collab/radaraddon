package com.yourname.radaraddon.ai.tac;

/**
 * Where the ground-attack AI's virtual rounds really fly, and the launch direction that puts one on a point (JH-1, user 10-28: "jh17
 * 总是打不准目标 攻击的位置落点都是在离玩家几乎有70多格外"). Game units inside (blocks, blocks a tick, ticks); each law is the game's own, step for
 * step, so the round is laid on its real flight instead of the straight-line guesses GaPlanner steers by:
 * <ul>
 * <li>{@link #POD}: the pod rocket (GaWeapons.rocketAt): Projectile.shoot at POD_SPEED (RocketpodOps.LIGHT_SPEED), the launch ship's velocity
 * at the muzzle added and the spawn stepped LAUNCH_STEP along the launch direction (RackVsLaunch.stampShipVelocityBeforeSpawn, ballistic).
 * Each tick AbstractArrow moves it and keeps ARROW_DRAG of its speed, then Rocket_trailProcedure: up to POD_MOTOR ticks old the speed
 * undoes that drag and gains POD_BOOST, after that it keeps POD_CRUISE_DRAG and falls POD_GRAVITY a tick; capped at POD_CAP + the launch
 * ship's speed (GaWeapons: RocketpodOps.NBT_MOTOR_CAP). The fall after burnout is what the old straight-line lead left out.</li>
 * <li>{@link #S25}: the S-25O (GaWeapons.heavy, FleetLaunch.spawn): the same launch at S25_SPEED, then S25OPhysics.step each tick from age 0.
 * It bursts on its fuze within five blocks over the ground, so GaWeapons aims it S25_FUZE over the point.</li>
 * <li>{@link #GUN}: the virtual nose gun's CBC autocannon rounds (AiNoseGun.spawnAlong: GUN_SPEED along the laid direction, no aircraft
 * velocity); CBC AbstractCannonProjectile with the ap / flak autocannon munition properties: F = -GUN_DRAG v + (0, GUN_GRAVITY, 0),
 * position += v + F / 2, v += F (as rcws/GunPodBallistics).</li>
 * </ul>
 * {@link #solve}: Newton on the launch direction (numerical Jacobian) until the flight crosses the plane through the aim point square to the
 * line of sight within CLOSE blocks of it; the aim point is the strike point led by the target's velocity over the time of flight.
 * No Minecraft types, no randomness; tools/ai/test_ga_aim.py flies the answers through its own copy of the game's laws. Top-level class.
 */
public final class GaBallistics {
	public static final int POD = 0, S25 = 1, GUN = 2;
	static final double POD_SPEED = 3.4, POD_CAP = 4.6, POD_BOOST = 0.10, POD_CRUISE_DRAG = 0.998, POD_GRAVITY = 0.005;
	static final int POD_MOTOR = 14;
	/** AbstractArrow keeps 0.99F of its speed a tick (in air); Rocket_trailProcedure divides by the double 0.99. */
	static final double ARROW_DRAG = 0.99F, TRAIL_UNDO = 0.99, LAUNCH_STEP = 0.55;
	// S25OPhysics game-scale motor; test_ga_aim checks this pure solver copy against the authority.
	static final double S25_SPEED = 3.4, S25_MAX = 9.0, S25_THRUST = 0.13, S25_GRAVITY = 0.0245, S25_DRAG = 0.9985;
	static final int S25_BURN = 50;
	/** Blocks over the point the S-25O is aimed (its fuze bursts it descending within 5 blocks of the ground: S25RocketEntity). */
	public static final double S25_FUZE = 4;
	static final double GUN_SPEED = 14, GUN_GRAVITY = -0.025, GUN_DRAG = 0.01;
	static final int MAX_TICKS = 240, NEWTON = 8, LEAD_PASSES = 4;
	static final double PROBE = 0.002, CLOSE = 0.05;

	private GaBallistics() {
	}

	/**
	 * Launch direction (world unit vector) that flies a {@code kind} round from {@code from} (world, blocks) onto {@code strike} + the target's
	 * motion over its time of flight; {@code carrier} = the launch ship's velocity at the muzzle (m/s, ignored for GUN), {@code tvel} = the
	 * target's (m/s). Null when no flight reaches it. {@code out}, if given: [0] time of flight (ticks), [1] miss left (blocks).
	 */
	public static TacV solve(int kind, TacV from, TacV carrier, TacV strike, TacV tvel, double[] out) {
		if (from == null || strike == null || !from.finite() || !strike.finite()) return null;
		TacV c = kind == GUN || carrier == null || !carrier.finite() ? TacV.ZERO : carrier.scale(1 / 20.0);
		TacV tv = tvel == null || !tvel.finite() ? TacV.ZERO : tvel.scale(1 / 20.0);
		TacV aim = strike, dir = strike.sub(from).unit();
		double[] hit = new double[2];
		for (int pass = 0; pass < LEAD_PASSES; pass++) {
			dir = aimAt(kind, from, c, aim, dir, hit);
			if (dir == null) return null;
			TacV next = strike.add(tv.scale(hit[0]));
			if (next.sub(aim).len() < CLOSE) break;
			aim = next;
		}
		if (out != null) {
			out[0] = hit[0];
			out[1] = hit[1];
		}
		return dir;
	}

	/** Newton from {@code dir} toward a fixed aim point; hit: [0] ticks to the crossing, [1] miss there (blocks). Null if it never gets there. */
	static TacV aimAt(int kind, TacV from, TacV c, TacV aim, TacV dir, double[] hit) {
		TacV n = aim.sub(from).unit();
		if (n.len() < 0.5) return null;
		TacV a = n.cross(TacV.UP).unit();
		if (a.len() < 0.5) a = new TacV(1, 0, 0);
		TacV b = a.cross(n).unit();
		if (dir == null || dir.len() < 0.5 || dir.dot(n) < 0.5) dir = n;
		double[] x = new double[4], xa = new double[4], xb = new double[4];
		for (int it = 0; it < NEWTON; it++) {
			if (!cross(kind, from, c, dir, aim, n, x)) return null;
			double ea = (x[0] - aim.x) * a.x + (x[1] - aim.y) * a.y + (x[2] - aim.z) * a.z;
			double eb = (x[0] - aim.x) * b.x + (x[1] - aim.y) * b.y + (x[2] - aim.z) * b.z;
			hit[0] = x[3];
			hit[1] = Math.hypot(ea, eb);
			if (hit[1] < CLOSE) return dir;
			if (!cross(kind, from, c, dir.add(a.scale(PROBE)).unit(), aim, n, xa) || !cross(kind, from, c, dir.add(b.scale(PROBE)).unit(), aim, n, xb)) return null;
			// columns: how the crossing moves along a and b per unit of each tilt
			double j11 = ((xa[0] - x[0]) * a.x + (xa[1] - x[1]) * a.y + (xa[2] - x[2]) * a.z) / PROBE;
			double j21 = ((xa[0] - x[0]) * b.x + (xa[1] - x[1]) * b.y + (xa[2] - x[2]) * b.z) / PROBE;
			double j12 = ((xb[0] - x[0]) * a.x + (xb[1] - x[1]) * a.y + (xb[2] - x[2]) * a.z) / PROBE;
			double j22 = ((xb[0] - x[0]) * b.x + (xb[1] - x[1]) * b.y + (xb[2] - x[2]) * b.z) / PROBE;
			double det = j11 * j22 - j12 * j21;
			if (!Double.isFinite(det) || Math.abs(det) < 1e-9) return null;
			double ta = (-ea * j22 + eb * j12) / det, tb = (-eb * j11 + ea * j21) / det;
			double m = Math.max(Math.abs(ta), Math.abs(tb));
			if (m > 0.2) {
				ta *= 0.2 / m;
				tb *= 0.2 / m;
			}
			dir = dir.add(a.scale(ta)).add(b.scale(tb)).unit();
			if (!dir.finite() || dir.len() < 0.5) return null;
		}
		if (!cross(kind, from, c, dir, aim, n, x)) return null;
		double ea = (x[0] - aim.x) * a.x + (x[1] - aim.y) * a.y + (x[2] - aim.z) * a.z, eb = (x[0] - aim.x) * b.x + (x[1] - aim.y) * b.y + (x[2] - aim.z) * b.z;
		hit[0] = x[3];
		hit[1] = Math.hypot(ea, eb);
		return dir;
	}

	/**
	 * Flies one round and finds where it crosses the plane through {@code aim} square to {@code n}: out = {x, y, z, ticks}. False when it does
	 * not get there within MAX_TICKS (or falls far below the aim point first).
	 */
	static boolean cross(int kind, TacV from, TacV c, TacV dir, TacV aim, TacV n, double[] out) {
		double[] s = launch(kind, from, c, dir);
		double cap = POD_CAP + c.len();
		double was = (s[0] - aim.x) * n.x + (s[1] - aim.y) * n.y + (s[2] - aim.z) * n.z;
		if (was >= 0) return false;
		for (int age = kind == S25 ? 0 : 1; age <= MAX_TICKS; age++) {
			double px = s[0], py = s[1], pz = s[2];
			step(kind, s, age, cap);
			double now = (s[0] - aim.x) * n.x + (s[1] - aim.y) * n.y + (s[2] - aim.z) * n.z;
			if (now >= 0) {
				double u = was / (was - now);
				out[0] = px + (s[0] - px) * u;
				out[1] = py + (s[1] - py) * u;
				out[2] = pz + (s[2] - pz) * u;
				out[3] = (kind == S25 ? age : age - 1) + u;
				return Double.isFinite(out[0] + out[1] + out[2]);
			}
			if (s[1] < aim.y - 200 || !Double.isFinite(now)) return false;
			was = now;
		}
		return false;
	}

	/** {x, y, z, vx, vy, vz} right after the launch (blocks, blocks a tick). */
	static double[] launch(int kind, TacV from, TacV c, TacV dir) {
		if (kind == GUN) return new double[]{from.x, from.y, from.z, dir.x * GUN_SPEED, dir.y * GUN_SPEED, dir.z * GUN_SPEED};
		double sp = kind == S25 ? S25_SPEED : POD_SPEED;
		return new double[]{from.x + dir.x * LAUNCH_STEP, from.y + dir.y * LAUNCH_STEP, from.z + dir.z * LAUNCH_STEP,
				dir.x * sp + c.x, dir.y * sp + c.y, dir.z * sp + c.z};
	}

	/** One game tick of a {@code kind} round ({@code age} = its tickCount: from 1 for POD / GUN, S25OPhysics' flight age from 0 for S25). */
	static void step(int kind, double[] s, int age, double cap) {
		if (kind == GUN) {
			double fx = -GUN_DRAG * s[3], fy = -GUN_DRAG * s[4] + GUN_GRAVITY, fz = -GUN_DRAG * s[5];
			s[0] += s[3] + fx / 2;
			s[1] += s[4] + fy / 2;
			s[2] += s[5] + fz / 2;
			s[3] += fx;
			s[4] += fy;
			s[5] += fz;
			return;
		}
		if (kind == S25) {
			double sp = Math.sqrt(s[3] * s[3] + s[4] * s[4] + s[5] * s[5]), f = S25_DRAG;
			if (age < S25_BURN && sp > 1e-8) f += Math.min(S25_THRUST, Math.max(0, S25_MAX - sp)) / sp;
			s[3] *= f;
			s[4] = s[4] * f - S25_GRAVITY;
			s[5] *= f;
			s[0] += s[3];
			s[1] += s[4];
			s[2] += s[5];
			return;
		}
		s[0] += s[3];
		s[1] += s[4];
		s[2] += s[5];
		s[3] *= ARROW_DRAG;
		s[4] *= ARROW_DRAG;
		s[5] *= ARROW_DRAG;
		double sp = Math.sqrt(s[3] * s[3] + s[4] * s[4] + s[5] * s[5]);
		if (sp < 1e-6) return;
		double next = age <= POD_MOTOR ? Math.min(sp / TRAIL_UNDO + POD_BOOST, cap) : Math.min(sp / TRAIL_UNDO * POD_CRUISE_DRAG, cap);
		double k = next / sp;
		s[3] *= k;
		s[4] = s[4] * k - (age <= POD_MOTOR ? 0 : POD_GRAVITY);
		s[5] *= k;
	}
}
