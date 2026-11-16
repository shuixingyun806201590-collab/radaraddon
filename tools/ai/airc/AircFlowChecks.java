import com.yourname.radaraddon.airc.AircBox;
import com.yourname.radaraddon.airc.AircFlow;
import com.yourname.radaraddon.airc.AircFlowReport;
import com.yourname.radaraddon.airc.AircGrid;
import com.yourname.radaraddon.airc.AircHydro;
import com.yourname.radaraddon.airc.AircParams;
import com.yourname.radaraddon.airc.AircPortal;
import com.yourname.radaraddon.airc.AircPose;
import com.yourname.radaraddon.airc.AircState;
import com.yourname.radaraddon.airc.AircTopology;

import java.util.ArrayList;
import java.util.Random;

/**
 * AIRC-2a offline checks (run from AircCoreChecks): the flooding network against closed forms (an orifice filling a tank, a
 * trapped pocket of air squeezed by the sea, a chain of full rooms), the cases the reviews of the design broke it with, the
 * leak from an upper cabin into a lower one, and real segmented hulls with random holes in moving poses. Few and whole: each
 * runs the production solver over a stretch of time and looks at what a player would see.
 */
public final class AircFlowChecks {
	static final int OFF = 64;
	static final double DT = 0.05;

	/** A hull put together by hand: pools as stacks of blocks (area, from, to in metres above the sea when upright), openings between them. */
	static final class Net {
		final ArrayList<AircBox> units = new ArrayList<>();
		final ArrayList<Integer> pool = new ArrayList<>();
		final ArrayList<int[]> open = new ArrayList<>();
		final ArrayList<Integer> first = new ArrayList<>();

		/** A pool of blocks {area, z0, z1}...; its number. */
		int room(int... blocks) {
			first.add(units.size());
			for (int i = 0; i < blocks.length; i += 3) {
				units.add(new AircBox(0, blocks[i + 1] + OFF, 0, blocks[i], blocks[i + 2] + OFF, 1));
				pool.add(first.size() - 1);
			}
			return first.size() - 1;
		}

		/** An upright opening `width` wide from zlo to zhi between a and b (-1 = the sea). */
		Net door(int a, int b, int width, int zlo, int zhi) {
			open.add(new int[]{0, a, b, width, zlo, zhi});
			return this;
		}

		/** A flat opening of `area` at height z, `lower` under it and `upper` over it. */
		Net hatch(int lower, int upper, int area, int z) {
			open.add(new int[]{1, lower, upper, area, z});
			return this;
		}

		AircTopology build() {
			AircPortal[] portals = new AircPortal[open.size()];
			for (int i = 0; i < portals.length; i++) {
				int[] o = open.get(i);
				int ua = o[1] < 0 ? -1 : first.get(o[1]), ub = o[2] < 0 ? -1 : first.get(o[2]);
				portals[i] = o[0] == 0 ? new AircPortal(0, 3, o[4] + OFF, 0, o[5] + OFF, o[3], ua, ub) : new AircPortal(1, o[4] + OFF, 0, 0, o[3], 1, ua, ub);
			}
			AircBox[] boxes = units.toArray(new AircBox[0]);
			int[] of = new int[boxes.length];
			for (int i = 0; i < of.length; i++) of[i] = pool.get(i);
			return new AircTopology(AircGrid.ofBounds(0, 0, 0, 1, 1, 1), boxes, portals, boxes, new int[0], of, 0, 0);
		}
	}

	static AircPose upright(double seaOverZero) {
		return new AircPose(0, 1, 0, -seaOverZero - OFF);
	}

	static final double[] S = new double[8];

	/** The height of a pool's water surface above the sea. */
	static double level(AircTopology t, AircState st, AircPose pose, int q) {
		return AircHydro.poolLevel(t, q, pose, st.volume(t, q), Double.NaN, S) + pose.h0;
	}

	/** The absolute pressure of the gas in a pool, atmospheres (the same floor under the volume as the solver's). */
	static double pressure(AircTopology t, AircState st, AircParams par, int q) {
		double cap = t.poolVolume[q], e = par.gasFloor * cap;
		return (st.air[q] + e) / (cap - st.volume(t, q) + e);
	}

	static void check(boolean ok, String what) {
		AircCoreChecks.check(ok, what);
	}

	static void run() {
		tiltedOpening();
		orifice();
		twoRooms();
		pocket();
		deepPocket();
		fullChain();
		emptiedPocket();
		upperToLower();
		starved();
		steadyInflow();
		recut();
		realHulls();
	}

	/**
	 * An opening in a tilted hull: how its area is spread over height, and the square root law summed over a stretch of it,
	 * against the rectangle itself cut into 250 000 pieces. And a hatch lying flat spreads its area evenly over the band.
	 */
	static void tiltedOpening() {
		Random r = new Random(77);
		com.yourname.radaraddon.airc.AircPortalFlow shape = new com.yourname.radaraddon.airc.AircPortalFlow();
		double worstArea = 0, worstJet = 0, worstGas = 0;
		for (int trial = 0; trial < 60; trial++) {
			int axis = r.nextInt(3), w = 1 + r.nextInt(3), h = 1 + r.nextInt(3);
			AircPortal p = new AircPortal(axis, 5, 2, 3, 2 + w, 3 + h, 0, 1);
			AircPose pose = new AircPose(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble());
			shape.set(p, pose, 0.05);
			double span = shape.hi - shape.lo;
			double uu = axis == 0 ? pose.uy : pose.ux, uv = axis == 2 ? pose.uy : pose.uz, un = axis == 0 ? pose.ux : axis == 1 ? pose.uy : pose.uz;
			if (Math.min(Math.abs(uu) * w, Math.abs(uv) * h) < 0.02 || span < 0.1) continue;
			double low = shape.lo + span * 0.6 * r.nextDouble(), high = low + (shape.hi - low) * r.nextDouble(), neutral = high + 0.3 * r.nextDouble(), under = low - 0.3 * r.nextDouble();
			double area = 0, jet = 0, gas = 0;
			final int n = 500;
			for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
				double z = pose.h0 + un * 5 + uu * (2 + (i + 0.5) * w / n) + uv * (3 + (j + 0.5) * h / n);
				if (z < low || z > high) continue;
				area++;
				jet += Math.sqrt(neutral - z);
				gas += Math.sqrt(z - under);
			}
			double piece = (double) w * h / n / n;
			worstArea = Math.max(worstArea, Math.abs(shape.areaBetween(low, high) - area * piece) / (w * h));
			worstJet = Math.max(worstJet, Math.abs(shape.rootSum(low, high, neutral, true) - jet * piece) / (w * h));
			worstGas = Math.max(worstGas, Math.abs(shape.rootSum(low, high, under, false) - gas * piece) / (w * h));
		}
		shape.set(new AircPortal(1, 5, 2, 3, 4, 5, 0, 1), new AircPose(0, 1, 0, -5), 0.05);
		boolean flat = shape.lo == 0 && Math.abs(shape.hi - 0.05) < 1.0e-15 && Math.abs(shape.areaBetween(0, 0.0125) - 1.0) < 1.0e-12 && shape.normalUp == 1 && shape.bAbove;
		check(worstArea < 2.0e-3 && worstJet < 2.0e-3 && worstGas < 2.0e-3 && flat, "2a.0 a tilted opening: its area between two heights and the square root law summed over it are the rectangle's own (to " + String.format("%.1e, %.1e, %.1e", worstArea, worstJet, worstGas)
				+ " of the opening); a hatch lying flat is spread evenly over 5 cm");
	}

	/** A small room 200 m down, its whole floor open: the air is squeezed to a twentieth and the water never falls back on the way. */
	static void deepPocket() {
		Net n = new Net();
		int room = n.room(4, -200, -198);
		AircTopology t = n.hatch(-1, room, 4, -200).build();
		AircPose pose = upright(0);
		AircParams tight = AircParams.of(10.0, Double.POSITIVE_INFINITY);
		AircState st = AircState.dry(t);
		AircFlow flow = new AircFlow();
		AircFlowReport rep = new AircFlowReport();
		// x m of water in 2 m of room: 2 / (2 - x) = 1 + (200 - x) / 10
		double lo = 0, hi = 2;
		for (int i = 0; i < 100; i++) {
			double x = 0.5 * (lo + hi);
			if (2 / (2 - x) < 1 + (200 - x) / 10) lo = x;
			else hi = x;
		}
		boolean ok = true;
		double before = 0, back = 0;
		int refines = 0, asleepAt = -1;
		for (int s = 1; s <= 2000 && asleepAt < 0; s++) {
			flow.step(t, st, pose, tight, DT, rep);
			ok &= rep.converged;
			refines += rep.refines;
			back = Math.max(back, before - st.water[room]);
			before = st.water[room];
			if (rep.asleep) asleepAt = s;
		}
		double got = level(t, st, pose, room) + 200;
		check(ok && asleepAt > 0 && Math.abs(got - lo) < 1.0e-5 && back < 1.0e-9 && refines > 0,
				"2a.3 a pocket 200 m down: the water stops " + String.format("%.6f", got) + " m up (Boyle " + String.format("%.6f", lo) + ") and never falls back on the way (" + String.format("%.1e", back) + " m3); the gas's pressure was corrected " + refines + " times");
	}

	/** A tank open to the sky filled through a hole in its floor: the root of the head falls in a straight line with time. */
	static void orifice() {
		Net n = new Net();
		int tank = n.room(9, -4, 2);
		AircTopology t = n.hatch(-1, tank, 1, -4).door(tank, -1, 1, 1, 2).build();
		AircParams par = AircParams.of(10.0, Double.POSITIVE_INFINITY);
		AircState st = AircState.dry(t);
		AircFlow flow = new AircFlow();
		AircFlowReport rep = new AircFlowReport();
		AircPose pose = upright(0);
		double k = par.cd * Math.sqrt(2 * par.g) / (2 * 9.0), worst = 0, in = 0;
		boolean ok = true;
		int levelAt = -1, asleepAt = -1;
		for (int s = 1; s <= 3000 && asleepAt < 0; s++) {
			flow.step(t, st, pose, par, DT, rep);
			ok &= rep.converged && rep.solves <= 3;
			in += rep.seaIn - rep.seaOut;
			double root = Math.max(2.0 - k * s * DT, 0), exact = -root * root, z = level(t, st, pose, tank);
			// (the hole is given 5 cm of height: over the first centimetres the level is that much behind)
			if (s * DT >= 1) worst = Math.max(worst, Math.abs(z - exact));
			if (levelAt < 0 && z > -0.01) levelAt = s;
			if (asleepAt < 0 && rep.asleep) asleepAt = s;
		}
		double full = 1.9 / k;
		check(ok && worst < 0.02, "2a.1 a tank filling through a hole in its floor follows sqrt(head) = 2 - k t to " + String.format("%.4f", worst) + " m (< 0.02), every step in at most 3 solves");
		check(Math.abs(levelAt * DT - full) < 0.02 * full && Math.abs(level(t, st, pose, tank)) < 1.0e-6 && Math.abs(st.water[tank] - in) < 1.0e-10,
				"2a.1 it is within a centimetre of the sea after " + String.format("%.2f", levelAt * DT) + " s (closed form " + String.format("%.2f", full) + " s), ends level with it and holds what came in");
		check(asleepAt > 0, "2a.1 ... and the solver goes to sleep (step " + asleepAt + ")");
	}

	/** Two rooms and a door, one with water in it: the levels meet, nothing is lost, the solver goes to sleep; the same with the hull heeled. */
	static void twoRooms() {
		for (int tilt = 0; tilt < 2; tilt++) {
			AircPoolChecks.Model m = new AircPoolChecks.Model(15, 6, 7);
			m.carve(1, 1, 1, 7, 5, 6).carve(8, 1, 1, 14, 5, 6).door(7, 1, 3, 8, 3, 4);
			// a way to the sky for both, above the sea
			m.carve(3, 5, 3, 4, 6, 4).carve(10, 5, 3, 11, 6, 4);
			AircTopology t = AircPoolChecks.segment(m).result();
			int a = AircPoolChecks.poolAt(m, t, 2, 2, 2), b = AircPoolChecks.poolAt(m, t, 10, 2, 2);
			AircParams par = AircParams.of(10.0, 60.0);
			AircState st = AircState.dry(t);
			st.set(t, a, 70.0);
			AircPose pose = tilt == 0 ? new AircPose(0, 1, 0, 30.0 - t.ny) : AircPose.ofAngles(0.17, 0.05, 0, t.nx * 0.5, t.ny * 0.5, t.nz * 0.5, 30.0);
			AircFlow flow = new AircFlow();
			AircFlowReport rep = new AircFlowReport();
			boolean ok = t.pools() == 2 && a != b;
			int asleepAt = -1;
			for (int s = 1; s <= 4000 && asleepAt < 0; s++) {
				flow.step(t, st, pose, par, DT, rep);
				ok &= rep.converged;
				if (rep.asleep) asleepAt = s;
			}
			double la = level(t, st, pose, a), lb = level(t, st, pose, b);
			check(ok && asleepAt > 0 && Math.abs(la - lb) < 1.0e-6 && Math.abs(st.water[a] + st.water[b] - 70.0) < 1.0e-10,
					"2a.2 two rooms and a door" + (tilt == 0 ? "" : ", heeled 10 degrees") + ": the levels meet (" + String.format("%.2e", Math.abs(la - lb)) + " m apart), the 70 m3 are all there, asleep at step " + asleepAt);
		}
	}

	/** A room with no way out for its air, a hole in its floor 10 m down: the water stops where Boyle's law says; with a leak it fills. */
	static void pocket() {
		Net n = new Net();
		int room = n.room(9, -10, -6);
		AircTopology t = n.hatch(-1, room, 1, -10).build();
		AircPose pose = upright(0);
		// x m of water in 4 m of room: 4 / (4 - x) = 1 + (10 - x) / 10
		double x = 12 - Math.sqrt(104);
		AircParams tight = AircParams.of(10.0, Double.POSITIVE_INFINITY);
		AircState st = AircState.dry(t);
		AircFlow flow = new AircFlow();
		AircFlowReport rep = new AircFlowReport();
		boolean ok = true;
		int asleepAt = -1, most = 0;
		double high = 0;
		for (int s = 1; s <= 3000 && asleepAt < 0; s++) {
			flow.step(t, st, pose, tight, DT, rep);
			ok &= rep.converged;
			most = Math.max(most, rep.solves);
			high = Math.max(high, level(t, st, pose, room) + 10);
			if (rep.asleep) asleepAt = s;
		}
		double got = level(t, st, pose, room) + 10;
		check(ok && asleepAt > 0 && Math.abs(got - x) < 1.0e-5 && high < x + 1.0e-5,
				"2a.3 a pocket of air 10 m down: the water stops " + String.format("%.6f", got) + " m up (Boyle " + String.format("%.6f", x) + "), never over it, asleep at step " + asleepAt + ", at most " + most + " solves a step");
		AircParams leaky = AircParams.of(10.0, 5.0);
		int fullAt = -1;
		for (int s = 1; s <= 12000 && fullAt < 0; s++) {
			flow.step(t, st, pose, leaky, DT, rep);
			ok &= rep.converged;
			if (st.water[room] >= t.poolVolume[room] * (1 - 1.0e-6)) fullAt = s;
		}
		check(ok && fullAt > 0, "2a.3 ... and with the air seeping away (5 s) the room fills to the top (" + String.format("%.0f", fullAt * DT) + " s)");
	}

	/** Full rooms in a row between the sea and a big tank: the pressure is passed along at once, Q = k sqrt(D / (n + 1)). */
	static void fullChain() {
		for (int rooms : new int[]{5, 20}) {
			Net n = new Net();
			for (int i = 0; i < rooms; i++) n.room(9, -10, -6);
			int tank = n.room(40000, -12, 3);
			n.door(-1, 0, 1, -10, -9);
			for (int i = 0; i + 1 < rooms; i++) n.door(i, i + 1, 1, -10, -9);
			AircTopology t = n.door(rooms - 1, tank, 1, -10, -9).door(tank, -1, 1, 1, 2).build();
			AircParams par = AircParams.of(10.0, Double.POSITIVE_INFINITY);
			AircState st = AircState.dry(t);
			for (int i = 0; i < rooms; i++) st.set(t, i, t.poolVolume[i]);
			st.set(t, tank, 9.0 * 40000);
			AircFlow flow = new AircFlow();
			AircFlowReport rep = new AircFlowReport();
			AircPose pose = upright(0);
			int steadyFrom = -1, most = 0;
			boolean ok = true;
			for (int s = 1; s <= 60; s++) {
				flow.step(t, st, pose, par, DT, rep);
				ok &= rep.converged;
				most = Math.max(most, rep.solves);
				double drop = -level(t, st, pose, tank), q = par.cd * Math.sqrt(2 * par.g) * Math.sqrt(drop / (rooms + 1));
				boolean steady = Math.abs(rep.water[0] - q) < 1.0e-5 * q && Math.abs(rep.water[rooms] - q) < 1.0e-5 * q;
				if (!steady) steadyFrom = -1;
				else if (steadyFrom < 0) steadyFrom = s;
			}
			double short_ = 0;
			for (int i = 0; i < rooms; i++) short_ = Math.max(short_, t.poolVolume[i] - st.water[i]);
			check(ok && steadyFrom > 0 && steadyFrom <= 25 && short_ < 1.0e-4 * 36,
					"2a.4 " + rooms + " full rooms in a row: the flow in at the first hole and out at the last is k sqrt(D / " + (rooms + 1) + ") from step " + steadyFrom + " on, the rooms stay full, at most " + most + " solves a step");
		}
	}

	/**
	 * The case the review of the design broke it with: a pocket whose gas is all driven out in one step. Two rooms low in
	 * the hull and one over them with a window at the waterline; no pool may ever start a step with gas pressed beyond what
	 * the water around could do.
	 */
	static void emptiedPocket() {
		Net n = new Net();
		int a = n.room(12, -4, -1), b = n.room(6, -4, -1), c = n.room(16, -1, 2);
		AircTopology t = n.hatch(-1, a, 2, -4).door(a, b, 1, -4, -2).hatch(b, c, 1, -1).door(c, -1, 1, 0, 1).build();
		AircParams par = AircParams.of(10.0, Double.POSITIVE_INFINITY);
		AircState st = AircState.dry(t);
		AircFlow flow = new AircFlow();
		AircFlowReport rep = new AircFlowReport();
		AircPose pose = upright(0.5);
		double high = 0, in = 0;
		boolean ok = true;
		for (int s = 1; s <= 800; s++) {
			flow.step(t, st, pose, par, DT, rep);
			ok &= rep.converged;
			in += rep.seaIn - rep.seaOut;
			for (int q = 0; q < 3; q++) high = Math.max(high, pressure(t, st, par, q));
		}
		double held = st.water[a] + st.water[b] + st.water[c], la = level(t, st, pose, a), pa = pressure(t, st, par, a);
		// the door of the first room ends a metre under its ceiling: the air over it stays, pressed by the sea standing over its water
		check(ok && high < 1.46 && Math.abs(held - in) < 1.0e-9 && st.water[b] >= t.poolVolume[b] && Math.abs(level(t, st, pose, c)) < 1.0e-6 && Math.abs(pa - (1 - la / 10)) < 1.0e-5 && la > -2.5,
				"2a.5 a pocket driven empty inside a step: no gas is ever over " + String.format("%.3f", high) + " atmospheres (4.5 m of water could do 1.45), every step converges; the second room fills, the third stands level with the sea, the first keeps the air over its door at "
						+ String.format("%.4f", pa) + " atmospheres = 1 + " + String.format("%.4f", -la) + " m / 10");
	}

	/**
	 * What the player asked for (11-16): the sea comes into an upper cabin through a hole in its side; there is a hole in its
	 * floor into the cabin below. The water stands shallow on the upper floor, the deeper the larger the hole in the side,
	 * while it runs down and the lower cabin fills from its floor up; when the lower cabin is full the upper one fills.
	 */
	static void upperToLower() {
		double[] standing = new double[2];
		boolean ok = true;
		for (int big = 0; big < 2; big++) {
			AircPoolChecks.Model m = new AircPoolChecks.Model(10, 11, 8);
			m.carve(1, 1, 1, 9, 5, 7).carve(1, 6, 1, 9, 10, 7);
			m.door(4, 5, 3, 6, 6, 5);                                   // the hole in the upper floor, 2 x 2
			if (big == 0) m.carve(0, 6, 3, 1, 7, 4);                    // the hole in the upper cabin's side: 1 or 2 m wide
			else m.carve(0, 6, 3, 1, 7, 5);
			m.carve(8, 10, 5, 9, 11, 6);                                // a pipe to the sky, so the upper cabin's air can leave
			AircTopology t = AircPoolChecks.segment(m).result();
			int low = AircPoolChecks.poolAt(m, t, 2, 2, 2), up = AircPoolChecks.poolAt(m, t, 2, 7, 2);
			ok &= t.pools() == 2 && low != up;
			AircParams par = AircParams.of(10.0, 60.0);
			AircState st = AircState.dry(t);
			AircFlow flow = new AircFlow();
			AircFlowReport rep = new AircFlowReport();
			// the sea 0.8 m over the upper floor (model y = 6; the grid has a margin of P cells round the model)
			AircPose pose = new AircPose(0, 1, 0, -(6 + AircPoolChecks.P + 0.8));
			double floorUp = AircHydro.poolBottom(t, up, pose) + pose.h0, before = 0, deepest = 0;
			int lowFullAt = -1, upLevelAt = -1;
			boolean rising = true;
			for (int s = 1; s <= 40000 && upLevelAt < 0; s++) {
				flow.step(t, st, pose, par, DT, rep);
				ok &= rep.converged;
				if (lowFullAt < 0) {
					rising &= st.water[low] >= before - 1.0e-12;
					before = st.water[low];
					deepest = Math.max(deepest, level(t, st, pose, up) - floorUp);
					if (st.water[low] >= t.poolVolume[low] * (1 - 1.0e-9)) lowFullAt = s;
				} else if (Math.abs(level(t, st, pose, up)) < 1.0e-4) upLevelAt = s;
			}
			standing[big] = deepest;
			ok &= rising && lowFullAt > 0 && upLevelAt > lowFullAt;
			if (big == 1) {
				check(ok && standing[0] > 0.02 && standing[0] < 0.6 && standing[1] > 1.5 * standing[0] && standing[1] < 1.5,
						"2a.6 a hole in the side of the upper cabin, a hole in its floor: the water stands " + String.format("%.2f", standing[0]) + " m deep on the upper floor with a 1 m2 hole and " + String.format("%.2f", standing[1])
								+ " m with 4 m2 while the lower cabin fills from its floor; the upper one fills only after (" + String.format("%.0f", lowFullAt * DT) + " s, then " + String.format("%.0f", upLevelAt * DT) + " s)");
			}
		}
	}

	/** A step that is not allowed the solves it needs goes part of the way: nothing is lost or made, and the end is the same. */
	static void starved() {
		double[] end = new double[2];
		boolean ok = true;
		int given = 0;
		double worst = 0;
		for (int lean = 0; lean < 2; lean++) {
			Net n = new Net();
			int a = n.room(12, -4, -1), b = n.room(6, -4, -1), c = n.room(16, -1, 2);
			AircTopology t = n.hatch(-1, a, 2, -4).door(a, b, 1, -4, -2).hatch(b, c, 1, -1).door(c, -1, 1, 0, 1).build();
			AircParams par = lean == 0 ? AircParams.of(10.0, 30.0) : new AircParams(10.0, 0.6, 10.0, 30.0, 0.055, 1, 2);
			AircState st = AircState.dry(t);
			AircFlow flow = new AircFlow();
			AircFlowReport rep = new AircFlowReport();
			AircPose pose = upright(0.5);
			double in = 0;
			for (int s = 1; s <= 6000; s++) {
				flow.step(t, st, pose, par, DT, rep);
				if (!rep.converged) given++;
				in += rep.seaIn - rep.seaOut;
				double held = st.water[a] + st.water[b] + st.water[c];
				worst = Math.max(worst, Math.abs(held - in) - 0);
				for (int q = 0; q < 3; q++) ok &= st.water[q] >= 0 && st.water[q] <= t.poolVolume[q] * 1.001 && pressure(t, st, par, q) < 1.6;
			}
			end[lean] = st.volume(t, a) + st.volume(t, b) + st.volume(t, c);
		}
		check(ok && given > 20 && worst < 1.0e-9 && Math.abs(end[0] - end[1]) < 1.0e-2,
				"2a.7 a step cut short (2 solves at most; " + given + " steps were) goes part of the way: water in = water held to " + String.format("%.1e", worst) + " m3, and the hull ends as full as when given all it asks (" + String.format("%.4f", end[0]) + " / "
						+ String.format("%.4f", end[1]) + " m3)");
	}

	/**
	 * Three rooms one over another, all airtight but for a 2 x 2 hole in the middle one's side: the middle room fills, the
	 * air of the lower one bubbles up through it into the upper one. The inflow from the sea must go on evenly: not jump
	 * from step to step (r4 did: the gas came into the full middle room, made a pocket there at the wrong pressure, and left
	 * it in one step, every three steps).
	 */
	static void steadyInflow() {
		Net n = new Net();
		int a = n.room(23, -12, -10), c = n.room(16, -16, -12), b = n.room(18, -10, -6);
		AircTopology t = n.door(a, -1, 2, -12, -10).hatch(c, a, 1, -12).hatch(a, b, 4, -10).build();
		AircParams par = AircParams.of(10.0, Double.POSITIVE_INFINITY);
		AircState st = AircState.dry(t);
		AircFlow f = new AircFlow();
		AircFlowReport rep = new AircFlowReport();
		AircPose pose = upright(0);
		double q1 = 0, q2 = 0, in = 0, worstJump = 0;
		int zigzag = 0, mostSolves = 0;
		boolean ok = true;
		for (int s = 0; s < 4000; s++) {
			f.step(t, st, pose, par, 0.05, rep);
			ok &= rep.converged;
			mostSolves = Math.max(mostSolves, rep.solves);
			double q0 = (rep.seaIn - rep.seaOut) / 0.05;
			in += rep.seaIn - rep.seaOut;
			if (s >= 2) {
				double d1 = q0 - q1, d2 = q1 - q2, big = Math.max(Math.abs(q0), Math.max(Math.abs(q1), Math.abs(q2)));
				if (d1 * d2 < 0 && Math.abs(d1) > 0.2 * big && Math.abs(d2) > 0.2 * big && big > 0.05) {
					zigzag++;
					worstJump = Math.max(worstJump, Math.abs(d1));
				}
			}
			q2 = q1;
			q1 = q0;
		}
		// (all three rooms end full but for the air squeezed under the upper one's ceiling)
		check(ok && zigzag == 0 && mostSolves <= 6 && Math.abs(in - st.totalWater(t)) < 1.0e-6 * in && st.volume(t, a) + st.volume(t, c) > 105,
				"2a.9 a room filling while the air of the room under it bubbles up through it: the sea's inflow never jumps from step to step (" + zigzag + " zigzag steps of 4000, the worst " + String.format("%.2f", worstJump) + " m3/s; "
						+ mostSolves + " solves at most; " + String.format("%.2f m3 in, %.2f held: %.2f / %.2f / %.2f", in, st.totalWater(t), st.volume(t, a), st.volume(t, c), st.volume(t, b)) + ")");
	}

	/** A hull cut into pools anew keeps its water: a wall taken out joins two rooms' water, a wall put in shares a room's water by the cells. */
	static void recut() {
		AircPoolChecks.Model two = new AircPoolChecks.Model(15, 6, 7);
		two.carve(1, 1, 1, 7, 5, 6).carve(8, 1, 1, 14, 5, 6);
		AircTopology t2 = AircPoolChecks.segment(two).result();
		int a = AircPoolChecks.poolAt(two, t2, 2, 2, 2), b = AircPoolChecks.poolAt(two, t2, 10, 2, 2);
		AircState s2 = AircState.dry(t2);
		s2.set(t2, a, 50.0);
		s2.set(t2, b, 10.0);
		AircPoolChecks.Model one = new AircPoolChecks.Model(15, 6, 7);
		one.carve(1, 1, 1, 14, 5, 6);
		AircTopology t1 = AircPoolChecks.segment(one).result();
		AircState s1 = AircState.dry(t1);
		com.yourname.radaraddon.airc.AircCarry.between(t2, t1).apply(t2, s2, t1, s1);
		boolean joined = t2.pools() == 2 && t1.pools() == 1 && Math.abs(s1.water[0] - 60.0) < 1.0e-9 && Math.abs(s1.air[0] - (t1.poolVolume[0] - 60.0)) < 1.0e-9;
		// and back: the one room of 260 cells with 130 m3 in it, split by the wall into two of 120 cells
		AircState full = AircState.dry(t1);
		full.set(t1, 0, 130.0);
		AircState split = AircState.dry(t2);
		com.yourname.radaraddon.airc.AircCarry.between(t1, t2).apply(t1, full, t2, split);
		boolean shared = Math.abs(split.water[a] - 60.0) < 1.0e-9 && Math.abs(split.water[b] - 60.0) < 1.0e-9;
		// a hull whose box of blocks grew on the low side (a room added before the first): its grid starts elsewhere, and the
		// cells are matched by where they are, not by their numbers
		AircGrid g = AircGrid.ofBounds(-6, 0, 0, 14, 5, 6);
		for (int x = -6; x <= 14; x++) for (int y = 0; y <= 5; y++) for (int z = 0; z <= 6; z++) {
			boolean room = y >= 1 && y <= 4 && z >= 1 && z <= 5 && (x >= 1 && x <= 6 || x >= 8 && x <= 13 || x >= -5 && x <= -1);
			g.setBlock(x, y, z, !room);
		}
		AircTopology t3 = com.yourname.radaraddon.airc.AircSegmenter.run(g);
		AircState s3 = AircState.dry(t3);
		com.yourname.radaraddon.airc.AircCarry.between(t2, t3).apply(t2, s2, t3, s3);
		int a3 = t3.unitPool[t3.unitAt(2 - t3.ox, 2 - t3.oy, 2 - t3.oz)], b3 = t3.unitPool[t3.unitAt(10 - t3.ox, 2 - t3.oy, 2 - t3.oz)], c3 = t3.unitPool[t3.unitAt(-3 - t3.ox, 2 - t3.oy, 2 - t3.oz)];
		boolean moved = t3.pools() == 3 && t3.ox != t2.ox && Math.abs(s3.water[a3] - 50.0) < 1.0e-9 && Math.abs(s3.water[b3] - 10.0) < 1.0e-9 && s3.water[c3] == 0;
		// the gas goes over as the water does: a pocket squeezed to 1.6 atmospheres is one still when the hull has grown by a
		// room elsewhere (the new room's own air at one atmosphere), and a room at 2 atmospheres split in two is two at 2
		AircState tight = AircState.dry(t2);
		tight.set(t2, a, 50.0);
		tight.air[a] = 1.6 * (t2.poolVolume[a] - 50.0);
		AircState grown = AircState.dry(t3);
		com.yourname.radaraddon.airc.AircCarry.between(t2, t3).apply(t2, tight, t3, grown);
		AircState dense = AircState.dry(t1);
		dense.set(t1, 0, 130.0);
		dense.air[0] = 2.0 * (t1.poolVolume[0] - 130.0);
		AircState halves = AircState.dry(t2);
		com.yourname.radaraddon.airc.AircCarry.between(t1, t2).apply(t1, dense, t2, halves);
		boolean squeezed = Math.abs(grown.air[a3] - tight.air[a]) < 1.0e-9 && Math.abs(grown.air[c3] - t3.poolVolume[c3]) < 1.0e-9 && Math.abs(halves.air[a] - 2.0 * (t2.poolVolume[a] - halves.water[a])) < 1.0e-9
				&& Math.abs(halves.air[b] - 2.0 * (t2.poolVolume[b] - halves.water[b])) < 1.0e-9;
		check(joined && shared && moved && squeezed, "2b.1 a hull cut anew keeps its water: two rooms joined hold the sum (" + String.format("%.1f", s1.water[0]) + "), a room split shares it by the cells (" + String.format("%.1f / %.1f", split.water[a], split.water[b])
				+ "), a hull grown by a room keeps each room's own; and its gas: a pocket at 1.6 atm stays at " + String.format("%.3f", grown.air[a3] / (t3.poolVolume[a3] - grown.water[a3])) + ", a room at 2 atm split gives two at "
				+ String.format("%.3f", halves.air[a] / (t2.poolVolume[a] - halves.water[a])));
	}

	static AircTopology holed(long seed, Random r, int decks) {
		AircPoolChecks.Model m = AircPoolChecks.decks(seed, decks);
		int holes = 1 + r.nextInt(4), made = 0;
		for (int tries = 0; tries < 400 && made < holes; tries++) {
			int side = r.nextInt(6), x, y, z, dx = 0, dy = 0, dz = 0;
			if (side < 2) {
				x = side == 0 ? 0 : m.X - 1;
				dx = side == 0 ? 1 : -1;
				y = 1 + r.nextInt(m.Y - 2);
				z = 1 + r.nextInt(m.Z - 2);
			} else if (side < 4) {
				z = side == 2 ? 0 : m.Z - 1;
				dz = side == 2 ? 1 : -1;
				y = 1 + r.nextInt(m.Y - 2);
				x = 1 + r.nextInt(m.X - 2);
			} else {
				y = side == 4 ? 0 : m.Y - 1;
				dy = side == 4 ? 1 : -1;
				x = 1 + r.nextInt(m.X - 2);
				z = 1 + r.nextInt(m.Z - 2);
			}
			if (m.solid[m.i(x + dx, y + dy, z + dz)] || !m.solid[m.i(x, y, z)]) continue;
			// one cell of the plating, or a patch 2 x 2 of it where there is room behind
			int size = r.nextInt(3) == 0 ? 2 : 1;
			for (int a = 0; a < size; a++) for (int b = 0; b < size; b++) {
				int xx = x + (dx != 0 ? 0 : a), yy = y + (dy != 0 ? 0 : dx != 0 ? a : b), zz = z + (dz != 0 ? 0 : dx != 0 ? b : dy != 0 ? b : 0);
				if (xx < 1 && dx == 0 || xx > m.X - 2 && dx == 0 || yy < 1 && dy == 0 || yy > m.Y - 2 && dy == 0 || zz < 1 && dz == 0 || zz > m.Z - 2 && dz == 0) continue;
				if (!m.solid[m.i(xx + dx, yy + dy, zz + dz)]) m.solid[m.i(xx, yy, zz)] = false;
			}
			made++;
		}
		return AircPoolChecks.segment(m).result();
	}

	/**
	 * Real hulls (decks of rooms with doors and hatches, cut into pools by the production segmenter), holes knocked in at
	 * random, dry, part full or full, lying still, rolling, heaving or sinking: every step converges, the water held is the
	 * water that came in, no gas is pressed beyond what the sea could do, and the banded elimination gives what the plain one
	 * gives.
	 */
	static void realHulls() {
		long steps = 0, solves = 0, asleep = 0;
		int unconverged = 0, most = 0, unknowns = 0, bad = 0;
		double conserve = 0, high = 0, apart = 0;
		AircFlowReport rep = new AircFlowReport(), rep2 = new AircFlowReport();
		// the first 48 of the campaign, and the six that taught the solver something in its first thousand: 197 (every pool
		// exactly full: a corner where 53 pieces change), 253 (a film of water on a tilted floor: a piece of the level table
		// flatter than the sliver), 309, 452, 465, 488 (a gas corrected again and again while the pieces settle each time)
		int[] seeds = new int[54];
		for (int i = 0; i < 48; i++) seeds[i] = i;
		System.arraycopy(new int[]{197, 253, 309, 452, 465, 488}, 0, seeds, 48, 6);
		for (int seed : seeds) {
			Random r = new Random(seed * 7919L + 13);
			int decks = 1 + r.nextInt(3);
			AircTopology t = holed(seed, r, decks);
			int n = t.pools();
			AircState st = AircState.dry(t), st2 = AircState.dry(t);
			AircParams par = AircParams.of(10.0, new double[]{Double.POSITIVE_INFINITY, 5.0, 60.0}[r.nextInt(3)]);
			int start = r.nextInt(4);
			double capSum = 0;
			for (int q = 0; q < n; q++) {
				capSum += t.poolVolume[q];
				double w = start == 2 && r.nextBoolean() ? r.nextDouble() * t.poolVolume[q] : start == 3 ? t.poolVolume[q] : 0;
				st.set(t, q, w);
				st2.set(t, q, w);
			}
			int motion = r.nextInt(5);
			double heel0 = (r.nextDouble() - 0.5) * 0.7, trim0 = (r.nextDouble() - 0.5) * 0.3, depth = r.nextDouble() * (5 * decks + 2) - 1;
			if (r.nextInt(4) == 0) heel0 = trim0 = 0;
			AircFlow flow = new AircFlow(), plain = seed < 12 ? new AircFlow(true) : null;
			for (int s = 0; s < 400; s++) {
				double heel = heel0, h = -depth;
				if (motion == 2 && s >= 150) h += 2.3;
				if (motion == 3) {
					heel = heel0 + 0.2 * Math.sin(s * DT * 2 * Math.PI / 6.0);
					h += 0.5 * Math.sin(s * DT * 2 * Math.PI / 4.3);
				}
				if (motion == 4) h -= 0.0101 * s;
				AircPose pose = AircPose.ofAngles(heel, trim0, 0, t.nx * 0.5, t.ny * 0.5, t.nz * 0.5, h + t.ny * 0.5 - 4);
				double before = 0, after = 0;
				for (int q = 0; q < n; q++) before += st.water[q];
				flow.step(t, st, pose, par, DT, rep);
				for (int q = 0; q < n; q++) {
					after += st.water[q];
					double w = st.water[q], a = st.air[q];
					if (!(w >= 0 && w <= t.poolVolume[q] * 1.001) || !(a >= 0)) bad++;
					high = Math.max(high, pressure(t, st, par, q));
				}
				steps++;
				if (plain != null) {
					// the same step from the same state
					plain.step(t, st2, pose, par, DT, rep2);
					for (int q = 0; q < n; q++) apart = Math.max(apart, Math.abs(st.water[q] - st2.water[q]) / t.poolVolume[q]);
					System.arraycopy(st.water, 0, st2.water, 0, n);
					System.arraycopy(st.air, 0, st2.air, 0, n);
					st2.touch();
				}
				if (rep.asleep) {
					asleep++;
					continue;
				}
				solves += rep.solves;
				most = Math.max(most, rep.solves);
				unknowns = Math.max(unknowns, rep.unknowns);
				if (!rep.converged) unconverged++;
				conserve = Math.max(conserve, (Math.abs(after - before - rep.seaIn + rep.seaOut) - rep.loss) / capSum);
			}
		}
		check(unconverged == 0 && bad == 0, "2a.8 54 real hulls with holes, " + steps + " steps (" + asleep + " asleep): every step converges, on average in " + String.format("%.2f", solves / (double) (steps - asleep)) + " solves, at most " + most + " (up to " + unknowns
				+ " unknowns)");
		check(conserve < 1.0e-12 && high < 3.0, "2a.8 ... the water held is the water that came in (to " + String.format("%.1e", conserve) + " of the hull), no gas over " + String.format("%.2f", high) + " atmospheres");
		check(apart < 1.0e-7, "2a.8 ... the banded elimination and the plain one give the same water (" + String.format("%.1e", apart) + " of a pool apart at most, 12 hulls)");
	}
}
