import com.yourname.radaraddon.campaign.road.*;

import java.util.ArrayList;
import java.util.List;

/**
 * RD-2 scale and timing gates: real-size control zones (RoadZoneScene: 12-gon radius 6200–7800, nodes 1800–4000 from the centre
 * and ≥2200 apart, gate on the border; sea, rivers, mountains) planned by the real planner. In game every generator column is a
 * vanilla noise column — measured 2.2–2.5 ms on 1.20.1 (RD-2 card §2) — so the worker time is modelled as columns × MS_PER_COLUMN
 * and gated; the planner's own CPU per column is measured and gated too, so the model stays honest.
 */
final class RoadZoneChecks {
    /** getBaseColumn on vanilla 1.20.1 overworld, one thread (RD-2 card §2: 2.48–2.51 ms; getBaseHeight 2.18–2.39 ms). */
    static final double MS_PER_COLUMN = 2.5;
    /** Per-zone and mean column gates (≈ 250 s and 160 s of worker time at MS_PER_COLUMN). */
    // RD-3: coast detours (a land route round a bay instead of a ferry) and ring roads cost columns: 130 000 worst / 72 000 mean
    // (≈ 5.4 / 3 min of worker time at 2.5 ms per column; the 300 s soft budget still warns in game). Round 13b: the narrows search
    // joins zone2-seed2 with a 570-block sea bridge instead of a 1983-block ferry (one component, was two): its longer route and the
    // loop it then makes cost 10 500 columns more (137 343): worst 140 000 (≈ 5.8 min), mean unchanged
    static final int ZONE_MAX_COLUMNS = 140_000, ZONE_MEAN_COLUMNS = 72_000;
    /** A zone still planning past this many columns is aborted (keeps the RD-1-behaviour mutations from running for minutes). */
    static final long ABORT_COLUMNS = 160_000;
    /** Planner CPU per generator column, excluding the column itself (µs; thread CPU time, so machine load does not count). */
    static final double MAX_OVERHEAD_US = 100;
    static final java.lang.management.ThreadMXBean THREADS = java.lang.management.ManagementFactory.getThreadMXBean();

    static List<RoadZoneScene> zones() {
        List<RoadZoneScene> out = new ArrayList<>();
        for (int s = 1; s <= 3; s++)
            for (int zone = 0; zone < 4; zone++)
                out.add(new RoadZoneScene("zone" + zone + "-seed" + s, 1000 + s, zone, 1.0).nodes(3 + (s % 3), 2200));
        return out;
    }

    static void run(RoadParams p, boolean verbose) {
        long sum = 0;
        int n = 0, worst = 0;
        if (verbose) System.out.printf("%-14s %3s %5s %4s %6s %6s %6s %5s %4s %4s %6s %7s %6s %6s %5s%n",
                "zone", "v", "pairs", "edge", "ferry", "unrout", "len", "det", "grd", "span", "cols", "model s", "wall", "ovh us", "maxPr");
        for (RoadZoneScene z : zones()) {
            z.columnCap = ABORT_COLUMNS;
            RoadPlanner planner = new RoadPlanner(z.vertices, null, z, p);
            long t0 = System.nanoTime(), cpu0 = THREADS.getCurrentThreadCpuTime();
            boolean aborted = false;
            try { while (!planner.step(50_000_000L)) { } }
            catch (RoadZoneScene.CapReached ex) { aborted = true; }
            long wall = System.nanoTime() - t0, cpu = THREADS.getCurrentThreadCpuTime() - cpu0;
            n++;
            sum += z.columns;
            worst = (int) Math.max(worst, z.columns);
            check(!aborted, z.name + ": planning finished within " + ABORT_COLUMNS + " generator columns (stopped at " + z.columns + ")");
            if (aborted) continue;
            RoadGraph g = planner.result();
            RoadMetrics m = RoadMetrics.of(g, p);
            double overheadUs = z.columns == 0 ? 0 : Math.max(0, cpu - planner.heights().probeNanos()) / 1000.0 / z.columns;
            double maxPair = 0;
            for (RoadVertex a : z.vertices) for (RoadVertex b : z.vertices) maxPair = Math.max(maxPair, a.dist(b));
            if (verbose) System.out.printf("%-14s %3d %5d %4d %6d %6d %6d %5.2f %4.2f %4d %6d %7.0f %6d %6.1f %5.0f%n",
                    z.name, m.vertices, planner.pairsTotal(), m.usable, m.ferries, m.unroutable, (int) m.roadLength, m.detour, m.maxGrade, m.maxBridgeSpan,
                    z.columns, z.columns * MS_PER_COLUMN / 1000, wall / 1_000_000, overheadUs, maxPair);
            if (verbose && !planner.log().isEmpty()) System.out.println("  log: " + planner.log().replace("\n", "; "));
            check(z.columns <= ZONE_MAX_COLUMNS, z.name + ": generator columns " + z.columns + " ≤ " + ZONE_MAX_COLUMNS + " (model " + (int) (z.columns * MS_PER_COLUMN / 1000) + " s)");
            check(planner.heights().probes() == z.columns, z.name + ": probe counter matches the columns fetched (" + planner.heights().probes() + " vs " + z.columns + ")");
            check(m.unroutable == 0, z.name + ": no unroutable edge (" + m.unroutable + ")");
            check(ferryConnected(g) == 1, z.name + ": every vertex reached by road or ferry");
            check(m.maxGrade <= p.maxGrade + 1e-9, z.name + ": grade " + m.maxGrade);
            check(m.maxBridgeSpan <= p.builtSpan(), z.name + ": bridge span " + m.maxBridgeSpan);
            check(overheadUs <= MAX_OVERHEAD_US, z.name + ": planner CPU per column " + String.format("%.1f", overheadUs) + " µs ≤ " + MAX_OVERHEAD_US);
        }
        double mean = n == 0 ? 0 : sum / (double) n;
        System.out.printf("zones: %d, generator columns mean %.0f worst %d → modelled worker time at %.1f ms/column: mean %.0f s, worst %.0f s%n",
                n, mean, worst, MS_PER_COLUMN, mean * MS_PER_COLUMN / 1000, worst * MS_PER_COLUMN / 1000);
        check(mean <= ZONE_MEAN_COLUMNS, "zones: mean generator columns " + (int) mean + " ≤ " + ZONE_MEAN_COLUMNS);
    }

    /** Components when ferries count as links (a ferry edge connects its two shores' vertices for the network's purpose). */
    static int ferryConnected(RoadGraph g) {
        int n = g.vertices.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            int ia = -1, ib = -1;
            for (int i = 0; i < n; i++) { if (g.vertices.get(i).id == e.a) ia = i; if (g.vertices.get(i).id == e.b) ib = i; }
            if (ia >= 0 && ib >= 0) parent[find(parent, ia)] = find(parent, ib);
        }
        int c = 0;
        for (int i = 0; i < n; i++) if (find(parent, i) == i) c++;
        return c;
    }

    static int find(int[] p, int i) {
        while (p[i] != i) { p[i] = p[p[i]]; i = p[i]; }
        return i;
    }

    static void check(boolean ok, String what) {
        RoadChecks.check(ok, what);
    }
}
