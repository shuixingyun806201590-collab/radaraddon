package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.flight.EnvironmentSnapshot;
import com.yourname.radaraddon.flight.FlightCommand;
import com.yourname.radaraddon.flight.FlightKernel;
import com.yourname.radaraddon.flight.FlightScratch;
import com.yourname.radaraddon.flight.FlightStepResult;
import com.yourname.radaraddon.flight.MunitionProfile;
import com.yourname.radaraddon.flight.MunitionState;
import org.joml.Quaterniond;

/**
 * Ground attack sight. Pod rockets use the logical munition kernel in blocks/second.
 * Guns and heavy rounds use their own discrete updates in blocks/tick.
 */
public final class GaBallistics {
	public static final int POD = 0, S25 = 1, GUN = 2, ROTARY = 3;
	private static final MunitionProfile POD_PROFILE = MunitionProfile.prototypeRocket();
	private static final double POD_SPEED = 20.0 * RocketpodOps.LIGHT_SPEED, LAUNCH_STEP = 0.55;
	// S25OPhysics game-scale motor; test_ga_aim checks this pure solver copy against the authority.
	static final double S25_SPEED = 3.4, S25_MAX = 9.0, S25_THRUST = 0.13, S25_GRAVITY = 0.0245, S25_DRAG = 0.9985;
	static final int S25_BURN = 50;
	/** Blocks over the point the S-25O is aimed (its fuze bursts it descending within 5 blocks of the ground: S25RocketEntity). */
	public static final double S25_FUZE = 4;
	static final double GUN_SPEED = 34, ROTARY_SPEED = 42, GUN_GRAVITY = -0.003, GUN_DRAG = 0.998;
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
		if (kind == POD) return solvePod(from, carrier != null && carrier.finite() ? carrier : TacV.ZERO,
				strike, tvel != null && tvel.finite() ? tvel : TacV.ZERO, out);
		TacV c = kind == GUN || kind == ROTARY || carrier == null || !carrier.finite() ? TacV.ZERO : carrier.scale(1 / 20.0);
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

	/**
	 * Intersect the target's moving plane directly, so each correction includes lead.
	 * The axis follows the launch tube, while world velocity also includes the carrier.
	 * Reuse the kernel scratch across all ticks and corrections for this shot.
	 */
	private static TacV solvePod(TacV from, TacV carrier, TacV strike, TacV targetVelocity, double[] out) {
		TacV delta = strike.sub(from), normal = delta.unit();
		if (delta.len() <= LAUNCH_STEP) return null;
		MunitionState initial = POD_PROFILE.initialState(), state = new MunitionState();
		FlightCommand command = new FlightCommand();
		EnvironmentSnapshot environment = new EnvironmentSnapshot();
		FlightStepResult step = new FlightStepResult();
		FlightScratch scratch = new FlightScratch();
		Quaterniond q = new Quaterniond();
		TacV dir = normal, lastDir = null, lastMiss = null;
		for (int iteration = 0; iteration < NEWTON; iteration++) {
			state.copyFrom(initial);
			state.positionX = from.x + LAUNCH_STEP * dir.x;
			state.positionY = from.y + LAUNCH_STEP * dir.y;
			state.positionZ = from.z + LAUNCH_STEP * dir.z;
			state.velocityX = dir.x * POD_SPEED + carrier.x;
			state.velocityY = dir.y * POD_SPEED + carrier.y;
			state.velocityZ = dir.z * POD_SPEED + carrier.z;
			q.rotationTo(0, 0, 1, dir.x, dir.y, dir.z);
			state.quaternionX = q.x; state.quaternionY = q.y; state.quaternionZ = q.z; state.quaternionW = q.w;
			double x = state.positionX - strike.x, y = state.positionY - strike.y, z = state.positionZ - strike.z;
			double previous = x * normal.x + y * normal.y + z * normal.z;
			TacV miss = null;
			double time = 0;
			for (int tick = 0; tick < MAX_TICKS && miss == null; tick++) {
				// Runtime gusts default to zero, so only altitude changes the sampled atmosphere.
				FlightKernel.sampleEnvironment(0, tick, state.positionY, environment);
				FlightKernel.step(POD_PROFILE, state, command, environment, step, scratch);
				if (!step.valid) return null;
				int parts = step.pathX.length - 1;
				for (int i = 1; i <= parts; i++) {
					double t = tick + (double) i / parts;
					double nx = step.pathX[i] - strike.x - targetVelocity.x * (t / 20);
					double ny = step.pathY[i] - strike.y - targetVelocity.y * (t / 20);
					double nz = step.pathZ[i] - strike.z - targetVelocity.z * (t / 20);
					double next = nx * normal.x + ny * normal.y + nz * normal.z;
					if (next >= 0) {
						double u = previous / (previous - next);
						time = t - (1 - u) / parts;
						miss = new TacV(x + (nx - x) * u, y + (ny - y) * u, z + (nz - z) * u);
						break;
					}
					x = nx; y = ny; z = nz; previous = next;
				}
				state.copyFrom(step.nextState);
			}
			if (miss == null) return null;
			if (miss.len() < CLOSE) {
				if (out != null) { out[0] = time; out[1] = miss.len(); }
				return dir;
			}
			// Estimate metres of lateral displacement per radian from the last two trajectories.
			// This avoids two additional kernel flights per iteration for finite differences.
			double slope = time / 20 * POD_SPEED;
			if (lastDir != null) {
				TacV tilt = dir.sub(lastDir);
				double secant = miss.sub(lastMiss).dot(tilt) / tilt.dot(tilt);
				if (secant > slope * .4 && secant < slope * 3) slope = secant;
			}
			lastDir = dir;
			lastMiss = miss;
			dir = dir.sub(miss.scale(1 / slope)).unit();
			if (!dir.finite() || dir.dot(normal) < .2) return null;
		}
		return null;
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
		double was = (s[0] - aim.x) * n.x + (s[1] - aim.y) * n.y + (s[2] - aim.z) * n.z;
		if (was >= 0) return false;
		for (int age = kind == S25 ? 0 : 1; age <= MAX_TICKS; age++) {
			double px = s[0], py = s[1], pz = s[2];
			step(kind, s, age);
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
		if (kind == GUN || kind == ROTARY) {
			double speed = kind == GUN ? GUN_SPEED : ROTARY_SPEED;
			return new double[]{from.x, from.y, from.z, dir.x * speed, dir.y * speed, dir.z * speed};
		}
		return new double[]{from.x + dir.x * LAUNCH_STEP, from.y + dir.y * LAUNCH_STEP, from.z + dir.z * LAUNCH_STEP,
				dir.x * S25_SPEED + c.x, dir.y * S25_SPEED + c.y, dir.z * S25_SPEED + c.z};
	}

	/** One game tick of a gun or heavy round. Heavy rounds start at age zero. */
	static void step(int kind, double[] s, int age) {
		if (kind == GUN || kind == ROTARY) {
			s[0] += s[3];
			s[1] += s[4];
			s[2] += s[5];
			s[3] *= GUN_DRAG;
			s[4] = s[4] * GUN_DRAG + GUN_GRAVITY;
			s[5] *= GUN_DRAG;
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
	}
}
