import com.yourname.radaraddon.campaign.road.*;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Compile with campaign/road/*.java and tools/ai/road-tests/*.java. Run from the source tree
 * with java -Xmx192m -XX:ActiveProcessorCount=1 RoadRoutingBench. No game or live chunks.
 */
public final class RoadRoutingBench {
    record Course(RoadZoneScene zone, RoadVertex a, RoadVertex b, RoadMask corridor) {}
    record Result(long nanos, long probes, long expansions, long blocks, int reached) {}

    static void check(boolean ok, String msg) { if (!ok) throw new AssertionError(msg); }

    // Use the very same 32-block corridor, not two separately chosen sets of start/end pairs.
    static List<Course> courses() {
        var courses = new ArrayList<Course>();
        for (int i = 0; i < 12; i++) {
            RoadZoneScene zone = new RoadZoneScene("zone" + i, 1025L + i, i & 3, 1.0).nodes(4, 2200);
            RoadVertex a = zone.vertices.get(0), b = zone.vertices.get(1);
            RoadParams p = new RoadParams();
            p.continental();
            RoadHeights h = new RoadHeights(zone, 32);
            RoadRouter r = new RoadRouter(h, p, null, null, h.cellOf(a.x), h.cellOf(a.z), h.cellOf(b.x), h.cellOf(b.z))
                .limit(p.coarseMaxExpansions).spanLimit(p.builtSpan());
            while (!r.step(256)) {}
            check(r.found(), "missing coarse corridor " + i);
            RoadMask mask = new RoadMask();
            for (var c : r.path()) for (int x = -p.corridor; x <= p.corridor; x++)
                for (int z = -p.corridor; z <= p.corridor; z++) mask.set(c[0] + x, c[1] + z);
            courses.add(new Course(zone, a, b, mask));
        }
        return courses;
    }

    static Result run(List<Course> courses, boolean cached, boolean detail) {
        long time = 0, probes = 0, expansions = 0, blocks = 0;
        int reached = 0;
        for (var c : courses) {
            RoadParams p = new RoadParams();
            p.continental();
            p.cachedRouting = cached;
            RoadHeights h = new RoadHeights(c.zone, p.cell, new RoadHeights.Columns(), p);
            long initial = c.zone.columns;
            long t = System.nanoTime();
            RoadRouter r = new RoadRouter(h, p, new RoadMask(), null, h.cellOf(c.a.x), h.cellOf(c.a.z),
                    h.cellOf(c.b.x), h.cellOf(c.b.z)).corridor(c.corridor, 4)
                    .weight(p.fineHeuristicWeight).spanLimit(p.builtSpan()).probeLimit(p.maxEdgeProbes);
            while (!r.step(8)) {}
            time += System.nanoTime() - t;
            probes += h.probes();
            expansions += r.expansions();
            check(h.probes() == c.zone.columns - initial, "exact probe accounting");
            if (r.found()) reached++;
            var path = r.path();
            double length = 0;
            for (int i = 1; i < path.size(); i++) {
                var a = path.get(i - 1);
                var b = path.get(i);
                length += p.cell * Math.hypot(a[0] - b[0], a[1] - b[1]);
            }
            blocks += Math.round(length);
            if (detail) System.out.printf("%s %s (%d,%d) -> (%d,%d) probes=%d expansions=%d length=%.0f%n",
                cached ? "cache" : "exact", c.zone.name, c.a.x, c.a.z, c.b.x, c.b.z, h.probes(), r.expansions(), length);
        }
        return new Result(time, probes, expansions, blocks, reached);
    }

    static void bench() {
        var courses = courses();
        int n = 7;
        long[][] times = new long[2][n];
        Result[] refs = new Result[2];
        // Fresh per-search memo every run. Alternate order, exclude two warmup rounds.
        for (int round = -2; round < n; round++) for (int j = 0; j < 2; j++) {
            int k = (round + j) & 1;
            Result r = run(courses, k == 1, round == 0);
            if (refs[k] == null) refs[k] = r;
            check(r.probes == refs[k].probes && r.expansions == refs[k].expansions &&
                  r.blocks == refs[k].blocks && r.reached == refs[k].reached, "unstable " + k);
            if (round >= 0) times[k][round] = r.nanos;
        }
        for (int k = 0; k < 2; k++) {
            Arrays.sort(times[k]);
            Result r = refs[k];
            System.out.printf("%s A* median=%.3fms n=%d probes=%d expansions=%d blocks=%d reached=%d/%d%n",
                    k == 0 ? "exact" : "cache", times[k][n / 2] / 1e6, n, r.probes, r.expansions, r.blocks, r.reached, courses.size());
        }
        check(refs[1].probes < refs[0].probes && refs[1].reached == refs[0].reached, "routing regression");
    }

    static void terrain() throws Exception {
        File[] files = new File("tools/ai/road-tests/terrain").listFiles((d, f) -> f.endsWith(".bin.gz"));
        check(files != null && files.length == 8, "terrain fixtures");
        Arrays.sort(files);
        long[] probes = new long[2];
        for (File file : files) {
            RoadScene s = RoadRealChecks.load(file);
            for (int k = 0; k < 2; k++) {
                RoadParams p = new RoadParams();
                p.cachedRouting = k != 0;
                RoadPlanner planner = new RoadPlanner(s.vertices, null, s, p.copy());
                while (!planner.step(1_000_000L)) {}
                RoadGraph g = planner.result();
                RoadMetrics m = RoadMetrics.of(g, p);
                probes[k] += m.planProbes;
                check(m.components == 1 && m.unroutable == 0 && m.ferries == 0, s.name + " connection");
                check(RoadChecks.waypointGrade(g) <= p.maxGrade + 1e-9, s.name + " grade");
                check(RoadChecks.maxBridgeSegments(s, g, p) <= 3 && RoadChecks.profileLag(g, p) <= 2, s.name + " bridge");
                check(RoadRealChecks.longestWet(s, g, p) < 60 || RoadChecks.wetLift(s, g, p) >= p.navMin, s.name + " water clearance");
                for (RoadEdge e : g.edges) for (int i = 0; i < e.px.length; i++) {
                    int x = e.px[i], z = e.pz[i];
                    int[] v = planner.heights().fine(x, z);
                    check(v[0] == s.floor(x, z) && v[1] == s.surface(x, z), s.name + " inexact profile");
                }
                System.out.printf("  %s length=%.0f bridges=%d probes=%d%n", k == 0 ? "exact" : "cache", m.roadLength, m.bridges, m.planProbes);
            }
        }
        System.out.printf("terrain routes=%d exact-probes=%d cached-probes=%d%n", files.length, probes[0], probes[1]);
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        bench();
        terrain();
    }
}
