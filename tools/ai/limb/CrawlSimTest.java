import com.yourname.radaraddon.limb.LimbCrawlArm;
import com.yourname.radaraddon.limb.LimbCrawlPlan;
import com.yourname.radaraddon.limb.LimbCrawlProbe;
import com.yourname.radaraddon.limb.LimbTentacleAnchor;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * LIMB-12 offline check (card 2026-11-19-limb12-tentacle-crawl.md §4 item 1): a hull crawling on its tentacles, the plan
 * (LimbCrawlPlan) and the grip's pull (LimbTentacleAnchor GRIP) as the game runs them, on a rigid body in a block world:
 * gravity, the hull's corners against the blocks, arms whose claw takes a while to get to a hold. Courses: flat ground,
 * a cliff to climb, a pit crossed under a ceiling, four arms, three arms (stands, does not walk), a sixth arm left spare,
 * an arm borrowed for an order mid-walk. Run: javac -d out -sourcepath src/main/java CrawlSimTest.java; java -cp out
 * CrawlSimTest [-Dtrace=course]. Exit status 1 on any failure.
 */
public final class CrawlSimTest {
	static int pass, fail;

	static void check(boolean ok, String what) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL " + what);
		}
	}

	/** The block world: solid unit cells. */
	static final class World implements LimbCrawlProbe {
		final Set<Long> solid = new HashSet<>();

		static long key(int x, int y, int z) {
			return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
		}

		void fill(int x0, int y0, int z0, int x1, int y1, int z1) {
			for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) solid.add(key(x, y, z));
		}

		void clear(int x0, int y0, int z0, int x1, int y1, int z1) {
			for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) solid.remove(key(x, y, z));
		}

		boolean at(double x, double y, double z) {
			return solid.contains(key((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)));
		}

		@Override
		public double[] cast(double[] from, double[] dir, double max) {
			double step = 0.05;
			int px = (int) Math.floor(from[0]), py = (int) Math.floor(from[1]), pz = (int) Math.floor(from[2]);
			for (double t = step; t <= max; t += step) {
				double x = from[0] + dir[0] * t, y = from[1] + dir[1] * t, z = from[2] + dir[2] * t;
				int cx = (int) Math.floor(x), cy = (int) Math.floor(y), cz = (int) Math.floor(z);
				if (solid.contains(key(cx, cy, cz))) {
					double nx = cx != px ? -Math.signum(dir[0]) : 0, ny = cy != py ? -Math.signum(dir[1]) : 0, nz = cz != pz ? -Math.signum(dir[2]) : 0;
					if (nx != 0 && (ny != 0 || nz != 0) || ny != 0 && nz != 0) {
						// crossed an edge in one step: the axis crossed last
						double fx = Math.abs(dir[0]) > 1e-9 ? frac(x, dir[0]) / Math.abs(dir[0]) : 9, fy = Math.abs(dir[1]) > 1e-9 ? frac(y, dir[1]) / Math.abs(dir[1]) : 9;
						double fz = Math.abs(dir[2]) > 1e-9 ? frac(z, dir[2]) / Math.abs(dir[2]) : 9;
						nx = ny = nz = 0;
						if (fx <= fy && fx <= fz) nx = -Math.signum(dir[0]);
						else if (fy <= fz) ny = -Math.signum(dir[1]);
						else nz = -Math.signum(dir[2]);
					}
					return new double[] {x, y, z, nx, ny, nz};
				}
				px = cx;
				py = cy;
				pz = cz;
			}
			return null;
		}

		/** How far past the last cell boundary along the way of travel (0..1). */
		static double frac(double v, double d) {
			double f = v - Math.floor(v);
			return d > 0 ? f : 1 - f;
		}
	}

	/** A course's result. */
	static final class Run {
		double minGrips = 99, maxTilt, time = -1, gripsSum;
		int samples, maxInvolved;
		double[] end;
		String why = "";
	}

	static final double G = 9.81;

	/**
	 * One course: a cube of side {@code side} (iron, 7.8 per block as VS weighs it, arbitrary unit), arms at {@code rel}
	 * (hull frame, from the centre), reach {@code reach}, starting at {@code start} on the ground, going to {@code goal};
	 * {@code borrowAt} (s, or < 0) takes the first borrowable arm for an order for 4 s.
	 */
	static Run run(String name, World w, double[][] rel, double reach, double side, double[] start, double[] goal, double seconds, double borrowAt) {
		return run(name, w, rel, reach, side, start, goal, seconds, borrowAt, -1L);
	}

	/**
	 * {@code seed} >= 0: each reach takes a random 1.5..4 blocks/s and 0.5..1.5 s to shut (the real client's claws are as slow
	 * as their joints: scene L run 11 took 1-2 s a reach; with 2..8 blocks/s none of its stalls showed); else 6 blocks/s, 0.3 s.
	 */
	static Run run(String name, World w, double[][] rel, double reach, double side, double[] start, double[] goal, double seconds, double borrowAt, long seed) {
		return run(name, w, rel, reach, side, start, goal, seconds, borrowAt, seed, side / 2.0);
	}

	/** {@code planHalf}: the hull's half size the plan is told (the game's counts the bases on the cube: 2.5 for a 3-block cube). */
	static Run run(String name, World w, double[][] rel, double reach, double side, double[] start, double[] goal, double seconds, double borrowAt, long seed,
			double planHalf) {
		java.util.Random rnd = seed < 0 ? null : new java.util.Random(seed);
		boolean trace = name.equals(System.getProperty("trace"));
		double half = side / 2.0;
		double mass = side * side * side * 7.8 + rel.length * 8 * 7.8 * 0.6;   // the cube and the tentacles (8 joints, lighter)
		double inertia = mass * (side * side) / 6.0 * 2.5;                    // the tentacles spread it out
		double[] com = start.clone(), vel = new double[3], omega = new double[3];
		double[] q = {1, 0, 0, 0};
		LimbCrawlArm[] arms = new LimbCrawlArm[rel.length];
		// the way each tentacle leaves its base: as built in the game (LIMB-12 real client run 3: base and hinge blocks face
		// sideways only, so the top and the bottom tentacles lie along their faces - the top one north (-z), the bottom one
		// south (+z)); the side ones straight out
		for (int i = 0; i < rel.length; i++) {
			double[] face = Math.abs(rel[i][1]) > 1.0e-6 ? new double[] {0, 0, rel[i][1] > 0 ? -1 : 1} : rel[i];
			arms[i] = new LimbCrawlArm(rel[i], face, reach);
		}
		LimbCrawlPlan plan = new LimbCrawlPlan(arms, com, rot(q), planHalf, planHalf);
		plan.go(goal);
		double dt = 1.0 / 60.0;
		double[] clawAt = new double[rel.length];   // when each reaching arm's claw gets there (s)
		Run r = new Run();
		int borrowed = -1;
		boolean had3 = false;
		for (int step = 0; step < seconds * 60; step++) {
			double t = step * dt;
			double[] R = rot(q);
			if (step % 3 == 0) {   // the server's tick
				if (borrowAt >= 0 && borrowed < 0 && t >= borrowAt) {
					for (int i = 0; i < arms.length; i++) {
						if (plan.mayBorrow(i, com) && arms[i].state == LimbCrawlPlan.GRIPPING) {
							borrowed = i;
							plan.busy(i, true, com);
							break;
						}
					}
				}
				if (borrowed >= 0 && t >= borrowAt + 4.0 && arms[borrowed].state == LimbCrawlPlan.BUSY) plan.busy(borrowed, false, com);
				int[] before = new int[arms.length];
				for (int i = 0; i < arms.length; i++) before[i] = arms[i].state;
				plan.tick(com, R, w, 0.05);
				for (int i = 0; i < arms.length; i++) {
					LimbCrawlArm a = arms[i];
					if (a.state == LimbCrawlPlan.REACHING && before[i] != LimbCrawlPlan.REACHING) {
						double speed = rnd == null ? 6.0 : 1.5 + 2.5 * rnd.nextDouble(), shut = rnd == null ? 0.3 : 0.5 + rnd.nextDouble();
						clawAt[i] = t + LimbCrawlPlan.dist(LimbCrawlPlan.base(a, com, R), a.hold) / speed + shut;   // the claw on its way, then shut
					}
					if (a.state == LimbCrawlPlan.REACHING && t >= clawAt[i] && LimbCrawlPlan.dist(LimbCrawlPlan.base(a, com, R), a.hold) <= a.reach) plan.gripped(i);
				}
				int involved = 0;
				for (LimbCrawlArm a : arms) involved += a.state == LimbCrawlPlan.REACHING || a.state == LimbCrawlPlan.GRIPPING ? 1 : 0;
				r.maxInvolved = Math.max(r.maxInvolved, involved);
				if (trace && step % 30 == 0) {
					StringBuilder s = new StringBuilder();
					for (LimbCrawlArm a : arms) s.append(a.state);
					System.out.printf(Locale.ROOT, "%s t %.1f com %.2f %.2f %.2f target %s grips %d arms %s tilt %.1f %s%n", name, t, com[0], com[1], com[2],
							fmt(plan.target()), plan.grips(), s, tilt(R), plan.why());
				}
			}
			// forces: gravity, grips, the hull's corners on the blocks
			double[] f = {0, -mass * G, 0}, tq = new double[3];
			int n = plan.grips();
			for (int i = 0; i < arms.length; i++) {
				LimbCrawlArm a = arms[i];
				if (a.state != LimbCrawlPlan.GRIPPING) continue;
				double[] b = LimbCrawlPlan.base(a, com, R), tb = plan.pullTarget(i, com, R);
				double[] rr = LimbCrawlPlan.sub(b, com), vb = LimbCrawlPlan.add(vel, cross(omega, rr));
				double[] fg = LimbTentacleAnchor.grip(b[0], b[1], b[2], vb[0], vb[1], vb[2], tb[0], tb[1], tb[2], mass, G, n);
				add(f, fg);
				add(tq, cross(rr, fg));
			}
			for (int cx = -1; cx <= 1; cx += 2) for (int cy = -1; cy <= 1; cy += 2) for (int cz = -1; cz <= 1; cz += 2) {
				double[] rr = LimbCrawlPlan.mul(R, new double[] {cx * half, cy * half, cz * half});
				double[] p = LimbCrawlPlan.add(com, rr);
				if (!w.at(p[0], p[1], p[2])) continue;
				double[] nrm = exitNormal(w, p);
				double depth = nrm[3];
				double[] vp = LimbCrawlPlan.add(vel, cross(omega, rr));
				double vn = LimbCrawlPlan.dot(vp, nrm);
				double k = mass * 400.0, c = mass * 30.0;
				double fn = Math.max(0, k * depth - c * vn);
				double[] vt = LimbCrawlPlan.sub(vp, LimbCrawlPlan.scale(nrm, vn));
				double vtl = LimbCrawlPlan.len(vt);
				double ft = Math.min(0.8 * fn, c * vtl);
				double[] fc = LimbCrawlPlan.scale(new double[] {nrm[0], nrm[1], nrm[2]}, fn);
				if (vtl > 1e-6) fc = LimbCrawlPlan.sub(fc, LimbCrawlPlan.scale(vt, ft / vtl));
				add(f, fc);
				add(tq, cross(rr, fc));
			}
			for (int k = 0; k < 3; k++) {
				vel[k] += f[k] / mass * dt;
				omega[k] += tq[k] / inertia * dt;
				omega[k] *= 0.995;
				com[k] += vel[k] * dt;
			}
			q = integrate(q, omega, dt);
			r.maxTilt = Math.max(r.maxTilt, tilt(rot(q)));
			if (plan.grips() >= LimbCrawlPlan.MIN_GRIPS) {
				had3 = true;   // the hull moves only once three hold (slow claws: past 3 s - the real client's check counts from there too)
			}
			if (had3) {
				r.minGrips = Math.min(r.minGrips, plan.grips());
				r.gripsSum += plan.grips();
				r.samples++;
			}
			if (r.time < 0 && plan.arrived()) r.time = t;
		}
		r.end = com;
		r.why = plan.why();
		return r;
	}

	static String fmt(double[] v) {
		return String.format(Locale.ROOT, "%.2f %.2f %.2f", v[0], v[1], v[2]);
	}

	static void add(double[] a, double[] b) {
		a[0] += b[0];
		a[1] += b[1];
		a[2] += b[2];
	}

	static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	/** Out of the cell point {@code p} is in: the face toward air nearest it {nx, ny, nz, depth}. */
	static double[] exitNormal(World w, double[] p) {
		int cx = (int) Math.floor(p[0]), cy = (int) Math.floor(p[1]), cz = (int) Math.floor(p[2]);
		double[][] faces = {{1, 0, 0, cx + 1 - p[0]}, {-1, 0, 0, p[0] - cx}, {0, 1, 0, cy + 1 - p[1]}, {0, -1, 0, p[1] - cy}, {0, 0, 1, cz + 1 - p[2]}, {0, 0, -1, p[2] - cz}};
		double[] best = {0, 1, 0, 1};
		double bd = 9;
		for (double[] fc : faces) {
			if (w.solid.contains(World.key(cx + (int) fc[0], cy + (int) fc[1], cz + (int) fc[2]))) continue;
			if (fc[3] < bd) {
				bd = fc[3];
				best = fc;
			}
		}
		return best;
	}

	static double[] rot(double[] q) {
		double w = q[0], x = q[1], y = q[2], z = q[3];
		return new double[] {1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 2 * (x * z + w * y), 2 * (x * y + w * z), 1 - 2 * (x * x + z * z), 2 * (y * z - w * x),
				2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y)};
	}

	static double[] integrate(double[] q, double[] om, double dt) {
		double[] dq = {-q[1] * om[0] - q[2] * om[1] - q[3] * om[2], q[0] * om[0] + q[2] * om[2] - q[3] * om[1], q[0] * om[1] - q[1] * om[2] + q[3] * om[0],
				q[0] * om[2] + q[1] * om[1] - q[2] * om[0]};
		double[] n = new double[4];
		double l = 0;
		for (int i = 0; i < 4; i++) {
			n[i] = q[i] + 0.5 * dq[i] * dt;
			l += n[i] * n[i];
		}
		l = Math.sqrt(l);
		for (int i = 0; i < 4; i++) n[i] /= l;
		return n;
	}

	/** The hull's up from the world's up (degrees). */
	static double tilt(double[] R) {
		return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, R[4]))));
	}

	static World flat() {
		World w = new World();
		w.fill(-20, -3, -20, 40, -1, 20);   // the ground's top at y 0
		return w;
	}

	static void probing(double[][] six, double[] start) {
		double[] c = {.5, 2.5, .5}, m = rot(new double[] {1, 0, 0, 0});
		LimbCrawlArm[] a = new LimbCrawlArm[4];
		for (int j = 0; j < a.length; j++) a[j] = new LimbCrawlArm(six[j+1], 8);
		LimbCrawlPlan p = new LimbCrawlPlan(a, c, m, 1.5, 1.5);
		p.go(new double[] {14, 2.5, .5});
		World ledge = flat();
		ledge.fill(5, 0, -20, 20, 3, 20);
		int previous = -100, starts = 0, max = 0;
		boolean spaced = true, clear = true;
		double lift = 0;
		for (int t = 0; t < LimbCrawlArm.RELEASE + LimbCrawlArm.SWING; t++) {
			int[] calls = {0};
			p.tick(c, m, (from, dir, length) -> { calls[0]++; return ledge.cast(from, dir, length); }, .05);
			max = Math.max(calls[0], max);
			for (LimbCrawlArm arm : a) {
				if (arm.state != LimbCrawlPlan.REACHING || arm.ticks != 0) continue;
				spaced &= t - previous >= LimbCrawlPlan.PHASE_GAP;
				previous = t;
				starts++;
			}
			if (t == 0) {
				check(a[0].ground() && a[0].hold[1] >= 3.9, "front claw found high lip before hull hit the wall");
				p.gripped(0);
				check(p.grips() == 0 && p.pullTarget(0, c, m) == null, "cannot load a swinging claw");
			}
			if (a[0].extending()) {
				double[] at = a[0].swingPoint(.25);
				clear &= !ledge.at(at[0], at[1], at[2]);
				lift = Math.max(lift, at[1]);
			}
		}
		check(lift > 4.8 && clear, "swing clears the ledge, with visible lift");
		check(starts == 4 && spaced, "no simultaneous launches, including startup");
		check(max <= 2 * 64 + 5, "bounded initial fan (" + max + ")");
		p.tick(c, m, ledge, .05);
		p.gripped(0);
		double[] offset = {c[0] - 1, c[1], c[2]};
		double first = p.pullTarget(0, offset, m)[0];
		check(first > 1 && first < 1.5, "confirmed grip builds load gradually");
		p.tick(c, m, (from, dir, length) -> new double[]{from[0], from[1], from[2], 0, 1, 0, 1}, .05);
		check(p.grips() == 0 && a[0].hold == null, "a passing ship cannot replace a missing face");
		p.remount(1, 0, 0, 1);
		check(a[1].face[2] == 1 && a[1].face[0] == 0, "changing mount direction invalidates the old search");
		for (int h = 1; h <= 4; h++) {
			for (boolean stairs : new boolean[]{false, true}) {
				World terrain = flat();
				for (int j = 0; j < h; j++) terrain.fill(6 + (stairs ? 2 * j : 0), 0, -20, 40, j, 20);
				String name = (stairs ? "stairs" : "wall") + h;
				Run r = run(name, terrain, six, 8, 3, start, new double[] {stairs ? 15.5 : 12.5, 2.5 + h, .5}, 60, -1);
				check(r.time >= 0 && r.minGrips >= 3 && r.maxTilt < 15,
						name + " support transfer, tilt " + r.maxTilt + ", arrival " + r.time);
			}
		}
	}

	public static void main(String[] args) {
		double s = 3.0, h = 1.5;
		// a 3x3x3 cube with an arm on each face's middle
		double[][] six = {{0, -h, 0}, {h, 0, 0}, {-h, 0, 0}, {0, 0, h}, {0, 0, -h}, {0, h, 0}};
		double reach = 8.0;
		double[] start = {0.5, h, 0.5};
		// 1 flat ground, 12 blocks on
		Run r = run("flat", flat(), six, reach, s, start, new double[] {12.5, h + LimbCrawlPlan.HOVER, 0.5}, 40, -1);
		check(r.time >= 0 && r.time <= 30, String.format(Locale.ROOT, "flat: there in %.1f s (<= 30; end %s, %s)", r.time, fmt(r.end), r.why));
		check(r.minGrips >= 3, "flat: at least 3 holds all the way (" + r.minGrips + ")");
		check(r.maxTilt <= 15, String.format(Locale.ROOT, "flat: tilt at most %.1f (<= 15)", r.maxTilt));
		check(r.maxInvolved <= LimbCrawlPlan.MAX_CRAWL, "six arms: at most 5 take part, one left spare (" + r.maxInvolved + ")");
		check(r.samples > 0 && r.gripsSum / r.samples >= 3.5, String.format(Locale.ROOT, "flat: holds on average %.2f (>= 3.5)", r.gripsSum / Math.max(1, r.samples)));
		// 2 a cliff 6 high at x 6, the goal on top
		World cliff = flat();
		cliff.fill(6, 0, -20, 40, 5, 20);
		r = run("cliff", cliff, six, reach, s, start, new double[] {10.5, 6 + h + LimbCrawlPlan.HOVER, 0.5}, 60, -1);
		check(r.time >= 0, String.format(Locale.ROOT, "cliff: climbed 6 up and on (end %s, %s, %.1f s)", fmt(r.end), r.why, r.time));
		check(r.minGrips >= 3, "cliff: at least 3 holds all the way (" + r.minGrips + ")");
		check(r.maxTilt <= 20, String.format(Locale.ROOT, "cliff: tilt at most %.1f (<= 20)", r.maxTilt));
		// 3 a pit 6 wide (x 4..9) under a ceiling (its bottom at y 7): crossed hanging from it
		World pit = flat();
		pit.clear(4, -3, -20, 9, -1, 20);
		pit.fill(-2, 7, -6, 16, 8, 6);
		r = run("pit", pit, six, reach, s, start, new double[] {13.5, h + LimbCrawlPlan.HOVER, 0.5}, 60, -1);
		check(r.time >= 0, String.format(Locale.ROOT, "pit under a ceiling: crossed (end %s, %s, %.1f s)", fmt(r.end), r.why, r.time));
		check(r.minGrips >= 3, "pit: at least 3 holds all the way (" + r.minGrips + ")");
		check(r.end[1] > 0, "pit: did not fall in (" + fmt(r.end) + ")");
		// 4 four arms, one to each side (as a cube's four side faces; with the base and hinge blocks facing sideways only, the
		// first layout tried - the bottom and three sides - had two arms to the south and none to the north: the centre sat
		// on the east-west holds' line, no arm could let go)
		double[][] four = {{h, 0, 0}, {-h, 0, 0}, {0, 0, h}, {0, 0, -h}};
		r = run("four", flat(), four, reach, s, start, new double[] {12.5, h + LimbCrawlPlan.HOVER, 0.5}, 60, -1);
		check(r.time >= 0, String.format(Locale.ROOT, "four arms: got there (%.1f s; end %s, %s)", r.time, fmt(r.end), r.why));
		check(r.minGrips >= 3, "four arms: at least 3 holds all the way (" + r.minGrips + ")");
		// 5 three arms: holds itself, does not walk
		double[][] three = {{0, -h, 0}, {h, 0, 0}, {-h, 0, 0}};
		r = run("three", flat(), three, reach, s, start, new double[] {12.5, h + LimbCrawlPlan.HOVER, 0.5}, 20, -1);
		check(r.time < 0 && Math.abs(r.end[0] - start[0]) < 1.0, String.format(Locale.ROOT, "three arms: does not walk (end %s)", fmt(r.end)));
		check(LimbCrawlPlan.FEW_ARMS.equals(r.why), "three arms: says too few (" + r.why + ")");
		// 6 an arm borrowed mid-walk for an order, given back
		r = run("borrow", flat(), six, reach, s, start, new double[] {12.5, h + LimbCrawlPlan.HOVER, 0.5}, 45, 6.0);
		check(r.time >= 0 && r.minGrips >= 3, String.format(Locale.ROOT, "an arm borrowed mid-walk: still there (%.1f s), at least 3 holds (%s)", r.time, r.minGrips));
		// 7 the real client's cube (LIMB-12 scene L: bases 2 out from the centre, reach 7.4), the claws' times random, 24 seeds
		// (real client runs 4 and 6 stood still short of the goal, now and then)
		double[][] game = {{0, -2, 0}, {2, 0, 0}, {-2, 0, 0}, {0, 0, 2}, {0, 0, -2}, {0, 2, 0}};
		int there = 0;
		double worstGrips = 99;
		double slowest = 0, worstTilt = 0;
		StringBuilder late = new StringBuilder();
		for (long seed = 1; seed <= 24; seed++) {
			Run g = run("game" + seed, flat(), game, 7.4, s, start, new double[] {12.5, h + LimbCrawlPlan.HOVER, 0.5}, 45, -1, seed);
			if (g.time >= 0) {
				there++;
				slowest = Math.max(slowest, g.time);
			} else {
				late.append(' ').append(seed).append(':').append(fmt(g.end));
			}
			worstGrips = Math.min(worstGrips, g.minGrips);
			worstTilt = Math.max(worstTilt, g.maxTilt);
		}
		check(there == 24 && slowest <= 45, String.format(Locale.ROOT, "the game's cube, random claw times: 24 of 24 there in 45 s (%d; slowest %.1f s;%s)", there, slowest, late));
		check(worstGrips >= 3 && worstTilt <= 15, String.format(Locale.ROOT, "the game's cube, random claw times: at least 3 holds, tilt at most 15 (%.0f, %.1f)", worstGrips, worstTilt));
		// 8 as the game plans it - the hull 2.5 half high (its bases count), so 3.5 over the ground - both ways (real client run
		// 10: going back, the leading arm's hold 0.93 of its reach out and down; every step toward it read as "cannot follow")
		int both = 0;
		StringBuilder stuck = new StringBuilder();
		for (long seed = 1; seed <= 12; seed++) {
			double gh = 2.5 + LimbCrawlPlan.HOVER;
			Run east = run("gameE" + seed, flat(), game, 7.4, s, start, new double[] {12.5, gh, 0.5}, 45, -1, seed, 2.5);
			Run west = run("gameW" + seed, flat(), game, 7.4, s, new double[] {12.5, h, 0.5}, new double[] {0.5, gh, 0.5}, 45, -1, seed + 100, 2.5);
			both += (east.time >= 0 ? 1 : 0) + (west.time >= 0 ? 1 : 0);
			if (east.time < 0) stuck.append(" E").append(seed).append(':').append(fmt(east.end));
			if (west.time < 0) stuck.append(" W").append(seed).append(':').append(fmt(west.end));
		}
		check(both == 24, "the game's cube planned 2.5 half high, east and west, 12 seeds each: all there in 45 s (" + both + "/24;" + stuck + ")");
		// the support rule
		double[][] tri = {{0, 0, 0}, {4, 0, 0}, {0, 0, 4}};
		check(LimbCrawlPlan.inside(tri, 3, 1, 1, 0.25), "the centre over a triangle of holds: held");
		check(!LimbCrawlPlan.inside(tri, 3, 3, 3, 0.25), "the centre outside it: not held");
		check(!LimbCrawlPlan.inside(tri, 2, 1, 1, 0.25), "two holds: never a support");
		probing(six, start);
		System.out.println("crawl: " + pass + "/" + (pass + fail) + " checks passed");
		System.exit(fail == 0 ? 0 : 1);
	}
}
