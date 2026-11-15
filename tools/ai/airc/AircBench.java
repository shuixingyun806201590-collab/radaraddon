import com.yourname.radaraddon.airc.AircBox;
import com.yourname.radaraddon.airc.AircForce;
import com.yourname.radaraddon.airc.AircGrid;
import com.yourname.radaraddon.airc.AircHydro;
import com.yourname.radaraddon.airc.AircPose;
import com.yourname.radaraddon.airc.AircSegmenter;
import com.yourname.radaraddon.airc.AircTopology;

import java.util.Arrays;

/**
 * AIRC-1 benchmark (python tools/ai/test_airc_core.py --bench): a curved warship hull of about fifty thousand solid cells and a small
 * one; the cost of cutting them into units, and of one hydrostatic evaluation intact and with 64 half-full units. Exits 1 when a
 * budget of the card is missed.
 */
public final class AircBench {
	static boolean ok = true;
	/** Cells of segmentation work a call: what the game side would give a tick. */
	static final int STEP = 10000;

	static void budget(boolean met, String what) {
		System.out.println((met ? "BUDGET ok   " : "BUDGET MISS ") + what);
		ok &= met;
	}

	/**
	 * A hull L long (x), D deep (y), B wide (z): one-cell plating on a curved form, an inner bottom, two decks with hatches, transverse
	 * bulkheads with doors above the lower deck, a deckhouse with a door.
	 */
	static AircGrid ship(int L, int D, int B, int bulkheads) {
		int top = D + Math.max(4, D / 5);
		AircGrid g = AircGrid.ofBounds(0, 0, 0, L - 1, top - 1, B - 1);
		boolean[] in = new boolean[L * D * B];
		for (int y = 0; y < D; y++) {
			double section = Math.pow(Math.min(1.0, (y + 1) / (0.3 * D)), 0.5);
			for (int x = 0; x < L; x++) {
				double plan = 1 - Math.pow(Math.abs(2 * (x + 0.5) / L - 1), 2.5);
				double half = 0.5 * B * Math.pow(Math.max(0, plan), 0.7) * section;
				if (half < 0.5) continue;
				for (int z = 0; z < B; z++) if (Math.abs(z + 0.5 - 0.5 * B) <= half) in[x + L * (z + B * y)] = true;
			}
		}
		int innerBottom = Math.max(2, D / 13), deck1 = (int) (0.35 * D), deck2 = (int) (0.65 * D), mid = B / 2;
		int spacing = L / (bulkheads + 1);
		for (int y = 0; y < D; y++) for (int z = 0; z < B; z++) for (int x = 0; x < L; x++) {
			if (!in[x + L * (z + B * y)]) continue;
			boolean edge = y == D - 1 || y == 0 || x == 0 || x == L - 1 || z == 0 || z == B - 1 || !in[x - 1 + L * (z + B * y)] || !in[x + 1 + L * (z + B * y)]
					|| !in[x + L * (z - 1 + B * y)] || !in[x + L * (z + 1 + B * y)] || !in[x + L * (z + B * (y - 1))];
			boolean plate = edge || y == innerBottom;
			if (y == deck1 || y == deck2) plate |= !(x % 25 == 12 && (z == mid || z == mid + 1));
			if (x % spacing == spacing / 2 && x / spacing < bulkheads) {
				boolean door = z == mid && ((y > deck1 && y <= deck1 + 2) || (y > deck2 && y <= deck2 + 2));
				plate |= !door;
			}
			if (plate) g.setBlock(x, y, z, true);
		}
		// deckhouse: a shell on the main deck with a 1x2 door
		int hx0 = L / 2 - L / 10, hx1 = L / 2 + L / 10, hz0 = mid - B / 5, hz1 = mid + B / 5;
		for (int y = D; y < top; y++) for (int z = hz0; z < hz1; z++) for (int x = hx0; x < hx1; x++) {
			boolean wall = y == top - 1 || x == hx0 || x == hx1 - 1 || z == hz0 || z == hz1 - 1;
			boolean door = x == hx0 && z == mid && y < D + 2;
			if (wall && !door) g.setBlock(x, y, z, true);
		}
		return g;
	}

	/**
	 * {best total ns, the longest step ns, steps, the stage of that step}: 3 warm-up runs, then 9 measured. A step's time is taken as
	 * its shortest over the measured runs (the same work every run: what is left is the work, not a pause of the JVM), the longest step
	 * is the largest of those.
	 */
	static long[] segment(AircGrid g, AircTopology[] out) {
		long best = Long.MAX_VALUE;
		long[] stepMin = null;
		int[] stepPhase = null;
		for (int run = 0; run < 12; run++) {
			AircSegmenter s = new AircSegmenter(g);
			long t0 = System.nanoTime();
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
		int worst = 0;
		for (int i = 0; i < stepMin.length; i++) if (stepMin[i] > stepMin[worst]) worst = i;
		return new long[]{best, stepMin[worst], stepMin.length, stepPhase[worst]};
	}

	/**
	 * {mean ns, p99 ns, boxes cut, pools solved} of the hydrostatic evaluation about a mean heel (deg) and 3 degrees of trim, the
	 * hull rolling 3 degrees and pitching half a degree round it and heaving a little: every call a new pose.
	 */
	static double[] hydro(AircTopology t, double[] water, double draft, double heelDeg, int calls) {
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
				AircHydro.buoyancy(t, p, f);
				if (water != null) AircHydro.floodWeight(t, water, p, level, f);
				ns[i] = System.nanoTime() - a;
				sink += f.dispVol + f.waterMx;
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
		System.out.printf("%s: segmentation %.2f ms in %d steps of %d cells, the longest step %.3f ms (stage %d)%n", name, seg[0] / 1.0e6, seg[2], STEP, seg[1] / 1.0e6, seg[3]);
		double worstIntact = 0, worstWet = 0;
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
				if (count == 64) worstWet = Math.max(worstWet, wet[0]);
				System.out.printf("%s: hydrostatics with %d pools half full, heel %2.0f deg: mean %.2f us, p99 %.2f us%n", name, (int) wet[3], heel, wet[0] / 1000, wet[1] / 1000);
			}
		}
		long alloc = allocated(t, halfFull(t, 64));
		System.out.println(name + ": 20000 evaluations allocated " + alloc + " bytes");
		if (budgets) {
			budget(seg[0] <= 60_000_000L, name + " segmentation <= 60 ms in all");
			budget(seg[1] <= 500_000L, name + " no segmentation step of " + STEP + " cells over 0.5 ms");
			budget(worstIntact <= 20_000, name + " hydrostatics intact <= 20 us a call (mean, the worst of heel 0 / 10 / 30)");
			budget(worstWet <= 60_000, name + " hydrostatics with 64 pools half full <= 60 us a call (mean, the worst of the three heels)");
			budget(t.units.length <= 4096, name + " at most 4096 units");
			budget(alloc == 0, name + " the hydrostatic evaluation allocates nothing");
		}
	}

	public static void main(String[] args) {
		System.out.println("java " + System.getProperty("java.version") + ", " + Runtime.getRuntime().availableProcessors() + " cpus, " + System.getProperty("os.arch"));
		report("ship B (60 x 10 x 12)", ship(60, 10, 12, 4), 4, false);
		report("ship A (300 x 40 x 50)", ship(300, 40, 50, 12), 14, true);
		report("ship C (360 x 46 x 56, over a million cells)", ship(360, 46, 56, 16), 16, true);
		if (!ok) System.exit(1);
	}
}
