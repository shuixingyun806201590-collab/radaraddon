import com.yourname.radaraddon.airc.AircBox;
import com.yourname.radaraddon.airc.AircForce;
import com.yourname.radaraddon.airc.AircGrid;
import com.yourname.radaraddon.airc.AircHydro;
import com.yourname.radaraddon.airc.AircLift;
import com.yourname.radaraddon.airc.AircPose;
import com.yourname.radaraddon.airc.AircSegmenter;
import com.yourname.radaraddon.airc.AircTopology;

import java.util.Arrays;
import java.util.Locale;

/**
 * AIRC-1 benchmark (python tools/ai/test_airc_core.py --bench): curved warship hulls (AircTestShips) of about a million grid cells and
 * a small one; the cost of cutting them into pools and units, and of one hydrostatic evaluation intact and with pools half full; the
 * longest step of the job on awkward geometry. Exits 1 when a budget of the card is missed.
 */
public final class AircBench {
	static boolean ok = true;
	/** Cells of segmentation work a call: what the game side would give a tick. */
	static final int STEP = 10000;

	static void budget(boolean met, String what) {
		System.out.println((met ? "BUDGET ok   " : "BUDGET MISS ") + what);
		ok &= met;
	}

	/** The job's first calls only make its four lists as long as the grid, one a call. */
	static final int LIST_CALLS = 4;

	/**
	 * {best total ns (making the job included), the longest step ns, steps, the stage of that step, the longest step but the last and
	 * its stage, the last step, the longest of the first calls that make the job's lists}: 3 warm-up runs, then 9 measured. A step's
	 * time is taken as its shortest over the measured runs (the same work every run: what is left is the work, not a pause of the
	 * JVM), the longest step is the largest of those. The calls that make the lists are told apart: what they take is the JVM
	 * clearing a list as long as the grid, which no smaller budget shortens.
	 */
	static long[] segment(AircGrid g, AircTopology[] out) {
		long best = Long.MAX_VALUE;
		long[] stepMin = null;
		int[] stepPhase = null;
		for (int run = 0; run < 12; run++) {
			long t0 = System.nanoTime();
			AircSegmenter s = new AircSegmenter(g);
			int n = 0;
			long[] times = new long[stepMin == null ? 1 << 16 : stepMin.length];
			int[] phases = new int[times.length];
			boolean done = false;
			while (!done) {
				int ph = s.phase();
				long a = System.nanoTime();
				done = s.step(STEP);
				times[n] = System.nanoTime() - a;
				phases[n++] = ph;
			}
			long total = System.nanoTime() - t0;
			out[0] = s.result();
			if (run < 3) continue;
			best = Math.min(best, total);
			if (stepMin == null) {
				stepMin = Arrays.copyOf(times, n);
				stepPhase = Arrays.copyOf(phases, n);
			} else {
				if (stepMin.length != n) throw new IllegalStateException("the job is not the same every run");
				for (int i = 0; i < n; i++) stepMin[i] = Math.min(stepMin[i], times[i]);
			}
		}
		int worst = LIST_CALLS, before = LIST_CALLS;
		long lists = 0;
		for (int i = 0; i < stepMin.length; i++) {
			if (i < LIST_CALLS) {
				lists = Math.max(lists, stepMin[i]);
				continue;
			}
			if (stepMin[i] > stepMin[worst]) worst = i;
			if (i < stepMin.length - 1 && stepMin[i] > stepMin[before]) before = i;
		}
		// the last call is the putting together of the result, one piece of work
		return new long[]{best, stepMin[worst], stepMin.length, stepPhase[worst], stepMin[before], stepPhase[before], stepMin[stepMin.length - 1], lists};
	}

	/**
	 * {mean ns, p99 ns, boxes cut, pools solved} of the hydrostatic evaluation about a mean heel (deg) and 3 degrees of trim, the
	 * hull rolling 3 degrees and pitching half a degree round it and heaving a little: every call a new pose.
	 */
	static double[] hydro(AircTopology t, double[] water, double draft, double heelDeg, int calls) {
		return hydro(t, water, draft, heelDeg, calls, true);
	}

	/** The same; without the displaced volume it is the water weight alone (what a physics step runs when the buoyancy is left to the game). */
	static double[] hydro(AircTopology t, double[] water, double draft, double heelDeg, int calls, boolean displaced) {
		return hydro(t, water, draft, heelDeg, calls, displaced, 0);
	}

	/** The same; lift 1: with the chambers' lift after the water weight, as a tick of the game runs the two (given the levels, reckoned anew only when the pose or the water has changed enough); 2: the lift at every call, solving the levels itself; 3: at every call, given the levels and every pool's own water. */
	static double[] hydro(AircTopology t, double[] water, double draft, double heelDeg, int calls, boolean displaced, int lift) {
		AircLift up = new AircLift();
		double[] each = new double[4 * t.pools()];
		AircForce f = new AircForce();
		double[] level = new double[t.pools()];
		long[] ns = new long[calls];
		double sink = 0;
		double cx = t.nx / 2.0, cz = t.nz / 2.0, cy = AircGrid.PAD + draft;
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < calls; i++) {
				double heel = Math.toRadians(heelDeg + 3 * Math.sin(i * 0.013)), trim = Math.toRadians(3 + 0.5 * Math.sin(i * 0.007));
				AircPose p = AircPose.ofAngles(heel, trim, 0, cx, cy, cz, 0.2 * Math.sin(i * 0.011));
				long a = System.nanoTime();
				if (displaced) AircHydro.buoyancy(t, p, f);
				if (water != null) AircHydro.floodWeight(t, water, p, level, f, lift == 0 ? null : each);
				if (lift == 1) up.update(t, water, p, level, each, f.waterVol);
				else if (lift == 2) up.of(t, water, p);
				else if (lift == 3) up.of(t, water, p, level, each);
				ns[i] = System.nanoTime() - a;
				sink += f.dispVol + f.waterMx + up.vol;
			}
		}
		if (Double.isNaN(sink)) throw new IllegalStateException("NaN in the hydrostatics");
		long sum = 0;
		for (long v : ns) sum += v;
		long[] sorted = ns.clone();
		Arrays.sort(sorted);
		return new double[]{sum / (double) calls, sorted[(int) (calls * 0.99)], f.cutBoxes, f.solvedUnits};
	}

	/** Bytes allocated by 20000 hydrostatic evaluations on this thread (the physics thread must not allocate). */
	static long allocated(AircTopology t, double[] water) {
		com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
		AircForce f = new AircForce();
		double[] level = new double[t.pools()];
		AircPose[] poses = new AircPose[64];
		for (int i = 0; i < poses.length; i++) poses[i] = AircPose.ofAngles(Math.toRadians(i - 20), Math.toRadians(i * 0.1), 0, t.nx / 2.0, t.ny / 2.0, t.nz / 2.0, 0.1 * i - 3);
		long id = Thread.currentThread().getId(), before = bean.getThreadAllocatedBytes(id);
		for (int i = 0; i < 20000; i++) {
			AircHydro.buoyancy(t, poses[i & 63], f);
			AircHydro.floodWeight(t, water, poses[i & 63], level, f);
		}
		return bean.getThreadAllocatedBytes(id) - before;
	}

	static double[] halfFull(AircTopology t, int count) {
		Integer[] order = new Integer[t.pools()];
		for (int i = 0; i < order.length; i++) order[i] = i;
		Arrays.sort(order, (a, b) -> Double.compare(t.poolVolume[b], t.poolVolume[a]));
		double[] water = new double[t.pools()];
		for (int i = 0; i < Math.min(count, order.length); i++) water[order[i]] = 0.5 * t.poolVolume[order[i]];
		return water;
	}

	static void report(String name, AircGrid g, double draft, boolean budgets) {
		AircTopology[] out = new AircTopology[1];
		long[] seg = segment(g, out);
		AircTopology t = out[0];
		int ext = 0, extArea = 0, between = 0, biggestPool = 0;
		for (var p : t.portals) {
			if (p.exterior()) {
				ext++;
				extArea += p.area();
			}
			if (!t.internal(p)) between++;
		}
		for (int[] q : t.poolUnits) biggestPool = Math.max(biggestPool, q.length);
		System.out.println(name + ": grid " + t.nx + "x" + t.ny + "x" + t.nz + " = " + g.cells() + " cells, solid " + t.solidCells + ", interior " + t.interiorCells
				+ ", units " + t.units.length + " in " + t.pools() + " pools (the largest pool " + biggestPool + " units), portals " + t.portals.length + " (between pools or to the sea "
				+ between + "; to the sea " + ext + ", area " + extArea + "), envelope boxes " + t.envelope.length + ", tree nodes " + t.bvh.nodeCount());
		System.out.printf("%s: segmentation %.2f ms (making the job included) in %d steps of %d cells, the longest step %.3f ms (stage %d); making a list as long as the grid, the longest %.3f ms%n", name, seg[0] / 1.0e6,
				seg[2], STEP, seg[1] / 1.0e6, seg[3], seg[7] / 1.0e6);
		double worstIntact = 0, worstWet = 0, worstLift = 0;
		for (double heel : new double[]{0, 10, 30}) {
			double[] intact = hydro(t, null, draft, heel, 60000);
			worstIntact = Math.max(worstIntact, intact[0]);
			System.out.printf("%s: hydrostatics intact, heel %2.0f deg, trim 3: mean %.2f us, p99 %.2f us (%d envelope boxes cut)%n", name, heel, intact[0] / 1000, intact[1] / 1000, (int) intact[2]);
		}
		for (int count : new int[]{64, 512, 4096}) {
			if (count > 64 && count / 8 >= t.pools()) continue;
			double[] water = halfFull(t, count);
			for (double heel : new double[]{0, 10, 30}) {
				double[] wet = hydro(t, water, draft, heel, 60000);
				System.out.printf("%s: hydrostatics with %d pools half full, heel %2.0f deg: mean %.2f us, p99 %.2f us%n", name, (int) wet[3], heel, wet[0] / 1000, wet[1] / 1000);
				if (count != 64) continue;
				double[] alone = hydro(t, water, draft, heel, 60000, false);
				worstWet = Math.max(worstWet, alone[0]);
				System.out.printf("%s: water weight alone, %d pools half full, heel %2.0f deg: mean %.2f us, p99 %.2f us%n", name, (int) alone[3], heel, alone[0] / 1000, alone[1] / 1000);
				double[] both = hydro(t, water, draft, heel, 60000, false, 1), twice = hydro(t, water, draft, heel, 60000, false, 2), each = hydro(t, water, draft, heel, 60000, false, 3);
				worstLift = Math.max(worstLift, both[0]);
				System.out.printf("%s: water weight and the chambers' lift, %d pools half full, heel %2.0f deg: mean %.2f us, p99 %.2f us (the lift reckoned at every call: mean %.2f us; and solving the levels again: mean %.2f us)%n", name, (int) both[3], heel, both[0] / 1000, both[1] / 1000, each[0] / 1000, twice[0] / 1000);
			}
		}
		// The two side by side on a machine whose speed wanders (a shared one's does, by a third from one minute to the next:
		// the same code's mean above moves by more than the lift costs): ten rounds each, taken in turns, 6000 calls a round;
		// the best and the middle round of each. Printed, not a budget: what the lift adds is the difference.
		{
			double[] water = halfFull(t, 64);
			double[] alone = new double[10], with = new double[10];
			for (int r = 0; r < 10; r++) {
				alone[r] = hydro(t, water, draft, 0, 6000, false, 0)[0];
				with[r] = hydro(t, water, draft, 0, 6000, false, 1)[0];
			}
			Arrays.sort(alone);
			Arrays.sort(with);
			System.out.printf("%s: in turns, ten rounds each, heel 0: water weight alone best %.2f us, middle %.2f us; with the chambers' lift best %.2f us, middle %.2f us%n", name, alone[0] / 1000, alone[5] / 1000, with[0] / 1000,
					with[5] / 1000);
		}
		long alloc = allocated(t, halfFull(t, 64));
		System.out.println(name + ": 20000 evaluations allocated " + alloc + " bytes");
		if (budgets) {
			// the whole job's budget is for the design scale of a million grid cells; a bigger grid gets it in proportion. What a tick or
			// a physics step pays (one step of the job, one evaluation) is not scaled.
			double scale = Math.max(1.0, g.cells() / 1.0e6);
			String note = scale > 1 ? String.format(" x %.2f for %d cells", scale, g.cells()) : "";
			budget(seg[0] <= 60_000_000L * scale, name + " segmentation <= 60 ms in all" + note);
			budget(seg[1] <= 500_000L, name + " no segmentation step of " + STEP + " cells over 0.5 ms (the " + LIST_CALLS + " calls that make the job's lists apart)");
			budget(worstIntact <= 20_000, name + " hydrostatics intact <= 20 us a call (mean, the worst of heel 0 / 10 / 30)");
			budget(worstWet <= 60_000, name + " water weight of 64 pools half full <= 60 us a call (alone, as a physics step runs it; mean, the worst of the three heels)");
			budget(worstLift <= 60_000, name + " water weight and the chambers' lift of 64 pools half full <= 60 us (as a tick of the game runs them; mean, the worst of the three heels)");
			budget(t.units.length <= 4096, name + " at most 4096 units");
			budget(alloc == 0, name + " the hydrostatic evaluation allocates nothing");
		}
	}

	/** Geometry made to be awkward: the job's longest step must stay under the same half millisecond. */
	static void awkward(String name, AircGrid g) {
		AircTopology[] out = new AircTopology[1];
		long[] seg = segment(g, out);
		System.out.printf("%s: grid %d cells, interior %d, %d units, %d portals, %d pools; segmentation %.2f ms, the longest step before the last %.3f ms (stage %d); the last (putting the result together) %.3f ms; making a list, the longest %.3f ms%n",
				name, g.cells(), out[0].interiorCells, out[0].units.length, out[0].portals.length, out[0].pools(), seg[0] / 1.0e6, seg[4] / 1.0e6, seg[5], seg[6] / 1.0e6, seg[7] / 1.0e6);
		budget(seg[4] <= 500_000L, name + " no segmentation step of " + STEP + " cells over 0.5 ms (but the last: one piece of work, linear in the units and portals)");
	}

	/**
	 * A room under the deck with sheets of air a cell thick hanging from it, every other cell (r4 review): in the planes across the
	 * sheets every sheet is a strip of its own until the row where they all meet.
	 */
	static AircGrid sheets(int nx, int ny, int nz, int room) {
		AircGrid g = AircGrid.ofBounds(0, 0, 0, nx - 1, ny - 1, nz - 1);
		for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
			boolean shell = x == 0 || y == 0 || z == 0 || x == nx - 1 || y == ny - 1 || z == nz - 1;
			if (shell || (y < ny - 1 - room && z % 2 == 0)) g.setBlock(x, y, z, true);
		}
		return g;
	}

	static AircGrid noise(int nx, int ny, int nz, double solid, long seed) {
		java.util.Random r = new java.util.Random(seed);
		AircGrid g = AircGrid.ofBounds(0, 0, 0, nx - 1, ny - 1, nz - 1);
		for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
			boolean shell = x == 0 || y == 0 || z == 0 || x == nx - 1 || y == ny - 1 || z == nz - 1;
			if (shell || r.nextDouble() < solid) g.setBlock(x, y, z, true);
		}
		return g;
	}

	public static void main(String[] args) {
		System.out.println("java " + System.getProperty("java.version") + ", " + Runtime.getRuntime().availableProcessors() + " cpus, " + System.getProperty("os.arch"));
		report("ship B (60 x 10 x 12)", AircTestShips.ship(60, 10, 12, 4).grid, 4, false);
		report("ship A (300 x 40 x 50)", AircTestShips.ship(300, 40, 50, 12).grid, 14, true);
		report("ship C (360 x 46 x 56, over a million cells)", AircTestShips.ship(360, 46, 56, 16).grid, 16, true);
		awkward("crossed beams, 60 layers of 20 slots", AircPoolChecks.lattice(60, 20).grid());
		awkward("crossed beams, 40 layers of 3 slots", AircPoolChecks.lattice(40, 3).grid());
		awkward("noise 96 x 40 x 96, a quarter solid", noise(96, 40, 96, 0.25, 11));
		awkward("noise 96 x 40 x 96, half solid", noise(96, 40, 96, 0.5, 12));
		awkward("sheets of air hanging 89 deep, 100 x 100 x 101", sheets(100, 100, 101, 9));
		awkward("sheets of air hanging 200 deep, 40 x 212 x 101", sheets(40, 212, 101, 9));
		flooding("ship A", AircTestShips.ship(300, 40, 50, 12).grid, 6);
		flooding("ship C", AircTestShips.ship(360, 46, 56, 16).grid, 10);
		if (!ok) System.exit(1);
	}

	/**
	 * AIRC-2a: a hull holed below the waterline in `holes` places along its side, settling by the head and rolling as it floods,
	 * the 60 s it takes most of its rooms to fill; and the same hull sound (a step then does no work).
	 */
	static void flooding(String name, AircGrid sound, int holes) {
		AircTopology[] out = new AircTopology[1];
		AircGrid g = sound.copy();
		// a hole 2 x 2 through the plating low on one side, at even stations: the cells of a column from the side inwards until air
		for (int k = 0; k < holes; k++) {
			int x = AircGrid.PAD + (g.nx - 2 * AircGrid.PAD) * (2 * k + 1) / (2 * holes);
			for (int y = AircGrid.PAD + 4; y < AircGrid.PAD + 6; y++) for (int dx = 0; dx < 2; dx++) {
				boolean plating = false;
				for (int z = 0; z < g.nz / 2; z++) {
					if (g.solid(x + dx, y, z)) {
						plating = true;
						g.set(x + dx, y, z, false);
					} else if (plating) break;
				}
			}
		}
		AircSegmenter seg = new AircSegmenter(g);
		while (!seg.step(Long.MAX_VALUE)) {
			// some stages end a call early
		}
		AircTopology t = seg.result();
		AircSegmenter seg0 = new AircSegmenter(sound);
		while (!seg0.step(Long.MAX_VALUE)) {
			// some stages end a call early
		}
		AircTopology t0 = seg0.result();
		com.yourname.radaraddon.airc.AircParams par = com.yourname.radaraddon.airc.AircParams.of(10.0, 60.0);
		com.yourname.radaraddon.airc.AircFlowReport rep = new com.yourname.radaraddon.airc.AircFlowReport();
		long best = Long.MAX_VALUE, worstStep = 0, soundNs = Long.MAX_VALUE;
		int unknowns = 0, active = 0, mostSolves = 0;
		long solves = 0;
		double filled = 0;
		boolean converged = true;
		final int steps = 1200;
		long[] stepMin = new long[steps];
		Arrays.fill(stepMin, Long.MAX_VALUE);
		for (int run = 0; run < 7; run++) {
			com.yourname.radaraddon.airc.AircState st = com.yourname.radaraddon.airc.AircState.dry(t);
			com.yourname.radaraddon.airc.AircFlow flow = new com.yourname.radaraddon.airc.AircFlow();
			long total = 0;
			for (int s = 0; s < steps; s++) {
				double time = s * 0.05;
				AircPose pose = AircPose.ofAngles(0.12 * Math.sin(time * 2 * Math.PI / 9.0), 0.0004 * time, 0, t.nx * 0.5, t.ny * 0.5, t.nz * 0.5, t.ny * 0.5 - AircGrid.PAD - 9 - 0.05 * time);
				long a = System.nanoTime();
				flow.step(t, st, pose, par, 0.05, rep);
				long ns = System.nanoTime() - a;
				total += ns;
				stepMin[s] = Math.min(stepMin[s], ns);
				if (run == 0) {
					unknowns = Math.max(unknowns, rep.unknowns);
					active = Math.max(active, rep.active);
					mostSolves = Math.max(mostSolves, rep.solves);
					solves += rep.solves;
					converged &= rep.converged;
				}
			}
			if (run == 0) filled = st.totalWater(t) / t.bvh.totalVolume();
			if (run >= 2) best = Math.min(best, total);
			com.yourname.radaraddon.airc.AircState st0 = com.yourname.radaraddon.airc.AircState.dry(t0);
			com.yourname.radaraddon.airc.AircFlow flow0 = new com.yourname.radaraddon.airc.AircFlow();
			long a = System.nanoTime();
			for (int s = 0; s < steps; s++) {
				double time = s * 0.05;
				flow0.step(t0, st0, AircPose.ofAngles(0.12 * Math.sin(time * 2 * Math.PI / 9.0), 0, 0, t.nx * 0.5, t.ny * 0.5, t.nz * 0.5, t.ny * 0.5 - AircGrid.PAD - 9), par, 0.05, rep);
			}
			if (run >= 2) soundNs = Math.min(soundNs, System.nanoTime() - a);
		}
		for (long ns : stepMin) worstStep = Math.max(worstStep, ns);
		System.out.printf(Locale.ROOT, "%s flooding through %d holes: %d pools, up to %d openings flowing and %d unknowns, %.2f solves a step (at most %d), %.0f%% of the hull full of water after 60 s%n", name, holes, t.pools(), active, unknowns,
				solves / (double) steps, mostSolves, 100 * filled);
		System.out.printf(Locale.ROOT, "   a step %.1f us on average, the longest %.1f us; the sound hull %.2f us a step%n", best / 1.0e3 / steps, worstStep / 1.0e3, soundNs / 1.0e3 / steps);
		budget(converged, name + " flooding: every step converges");
		budget(best / 1.0e3 / steps <= 300, name + " flooding: a step <= 300 us on average");
		budget(worstStep / 1.0e3 <= 1500, name + " flooding: the longest step <= 1.5 ms");
		budget(soundNs / 1.0e3 / steps <= 2.0, name + " sound: a step <= 2 us");
	}
}
