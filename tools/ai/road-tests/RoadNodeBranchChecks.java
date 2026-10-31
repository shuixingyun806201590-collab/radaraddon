import com.yourname.radaraddon.campaign.road.*;
import java.nio.file.*;
import java.util.*;

/** Real production planner witnesses for the R3 open battery access roads (no hand drawn preview geometry). */
public final class RoadNodeBranchChecks {
    public static List<RoadVertex> vertices() {
        return List.of(new RoadVertex(0, 0, 0, RoadVertex.NODE), new RoadVertex(1, -380, -280, RoadVertex.NODE),
                new RoadVertex(2, 430, -120, RoadVertex.NODE), new RoadVertex(3, 80, 440, RoadVertex.NODE));
    }
    public static RoadTerrain terrain(boolean gentle, boolean protectedPad) {
        return new RoadTerrain() {
            public int floor(int x, int z) { return 65 + (gentle ? Math.floorDiv(x + z, 28) : 0); }
            public int surface(int x, int z) { return floor(x, z); }
            public boolean blocked(int x, int z) { return Math.abs(x) > 700 || Math.abs(z) > 700; }
            public double[][] nodeObstacles() { return protectedPad ? new double[][]{{-30, 38, 20}} : new double[0][]; }
        };
    }
    public static RoadGraph plan(RoadParams p, boolean gentle, boolean protectedPad) {
        RoadPlanner job = new RoadPlanner(vertices(), null, terrain(gentle, protectedPad), p);
        int slices = 0;
        while (!job.step(1_000_000L)) if (++slices > 30000) throw new AssertionError("node connector planning did not finish");
        return job.result();
    }
    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }
    public static void run(RoadParams p) {
        for (int scenario = 0; scenario < 3; scenario++) {
            RoadGraph graph = plan(p, scenario == 1, scenario == 2);
            String label = "node branches " + scenario + ": ";
            int links = 0; double min = Double.MAX_VALUE, max = 0; boolean obstacle = false;
            Map<Long, Integer> pavement = new HashMap<>();
            List<Long> approaches = new ArrayList<>();
            for (RoadEdge e : graph.edges) {
                if (!e.usable()) continue;
                RoadLine line = RoadCenterline.build(e, p);
                boolean atOrigin = e.a == 0 || e.b == 0;
                if (e.a == 0 && e.b == 0) links++;
                Long approach = null;
                for (int i = 0; i < line.n; i++) {
                    double radius = Math.hypot(line.x[i], line.z[i]);
                    if (!RoadKind.built(line.kind[i]) || radius > 150) continue;
                    if (e.a == 0 && e.b == 0) {
                        min = Math.min(min, radius); max = Math.max(max, radius);
                        if (scenario == 2 && Math.hypot(line.x[i] + 30, line.z[i] - 38) < 18) obstacle = true;
                    }
                    if (atOrigin && e.a != e.b && radius >= 65 && radius <= 80) approach = key(line.x[i], line.z[i]);
                    for (int dx = -p.halfWidth; dx <= p.halfWidth; dx++) for (int dz = -p.halfWidth; dz <= p.halfWidth; dz++)
                        pavement.put(key(line.x[i] + dx, line.z[i] + dz), line.y[i]);
                }
                if (approach != null) approaches.add(approach);
            }
            RoadChecks.check(links >= 2, label + "three approaches joined by access branches (" + links + ")");
            RoadChecks.check(max - min >= 8, label + "irregular radius range " + String.format(Locale.ROOT, "%.1f", max - min) + ", not constant-radius arcs");
            RoadChecks.check(min >= 32, label + "centre/legacy pads stay clear (radius " + min + ")");
            RoadChecks.check(!obstacle, label + "fixed root and defence-work clearance");
            Set<Long> seen = new HashSet<>(); ArrayDeque<Long> queue = new ArrayDeque<>();
            if (!approaches.isEmpty()) { queue.add(approaches.get(0)); seen.add(approaches.get(0)); }
            while (!queue.isEmpty()) {
                long point = queue.remove(); int x = (int) (point >> 32), z = (int) point;
                Integer y = pavement.get(point); if (y == null) continue;
                for (int[] d : new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                    long next = key(x + d[0], z + d[1]); Integer ny = pavement.get(next);
                    if (ny != null && Math.abs(ny - y) <= 1 && seen.add(next)) queue.add(next);
                }
            }
            RoadChecks.check(approaches.size() == 3 && seen.containsAll(approaches), label + "physical pavement paths connect all three approaches with <=1 block steps");
            RoadChecks.check(graph.planProbes < 12000, label + "bounded planning probes " + graph.planProbes);
        }
        RoadGraph before = plan(p, false, false);
        for (RoadEdge e : before.edges) if (e.usable()) { e.state = RoadEdge.BUILT; e.done = new long[]{1}; }
        RoadPlanner incremental = new RoadPlanner(vertices(), before, terrain(false, false), p);
        while (!incremental.step(1_000_000L)) { }
        int existing = 0, after = 0;
        for (RoadEdge e : before.edges) if (e.usable() && e.a == e.b) existing++;
        for (RoadEdge e : incremental.result().edges) if (e.usable() && e.a == e.b) after++;
        RoadChecks.check(after == existing, "node branches: incremental planning reuses built connectors (" + existing + " -> " + after + ")");
        snapshotRace();
        installedBattery(p, false);
        installedBattery(p, true);
        RoadChecks.check(RoadGraph.PLAN_VERSION >= 7, "node branches: planner upgrade safely rebuilds saved circles");
    }
    private static void snapshotRace() {
        double[][] noRoots = new double[0][], placed = {{-23,-17,26},{27,-14,26}};
        RoadPlanGuard running = new RoadPlanGuard(vertices(), noRoots);
        RoadGraph stale = plan(new RoadParams(), false, false); // worker completes its original empty snapshot
        RoadChecks.check(!running.accepts(stale.vertices, placed), "async snapshot: unit seated while worker ran rejects stale result before publication");
        RoadChecks.check(RoadPlanGuard.retryAt(200) >= 300, "async snapshot: retry is bounded by cooldown, no immediate loop");
        RoadPlanGuard fresh = new RoadPlanGuard(vertices(), placed);
        RoadChecks.check(fresh.accepts(vertices(), new double[][]{{27,-14,26},{-23,-17,26}}), "async snapshot: stable fresh plan accepted independent of map iteration order");
        placed[0][0] = -24;
        RoadChecks.check(!fresh.accepts(vertices(), placed), "async snapshot: repair changed actual root rejects captured plan");
        RoadChecks.check(fresh.accepts(vertices(), new double[][]{{-23,-17,26},{27,-14,26}}), "async snapshot: capture is a deep immutable copy");
        List<RoadVertex> moved = new ArrayList<>(vertices()); moved.set(0, new RoadVertex(0,1,0,RoadVertex.NODE));
        RoadChecks.check(!fresh.accepts(moved, new double[][]{{-23,-17,26},{27,-14,26}}), "async snapshot: moved node also invalidates the job");
    }

    /** Late roads and v6 upgrades must actually build a connected road outside occupied weapons/berms, not stop at KEEP. */
    private static void installedBattery(RoadParams p, boolean upgrade) {
        int[][] roots = upgrade ? new int[][]{{0,0},{-14,16},{14,16},{0,24}} : new int[][]{{-23,-17},{27,-14},{4,29},{-35,14}};
        RoadTerrain occupied = new RoadTerrain() {
            public int floor(int x, int z) { return 65; }
            public int surface(int x, int z) { return 65; }
            public boolean blocked(int x, int z) { return Math.abs(x) > 700 || Math.abs(z) > 700; }
            public double[][] nodeObstacles() {
                double[][] out = new double[roots.length][];
                for (int i = 0; i < roots.length; i++) out[i] = new double[]{roots[i][0], roots[i][1], 26};
                return out;
            }
        };
        RoadGraph previous = null;
        if (upgrade) {
            RoadParams old = p.copy(); old.mutation = RoadParams.MUT_REGULAR_LINKS;
            previous = plan(old, false, false);
            try {
                var method = RoadGraph.class.getDeclaredMethod("signatureAt", List.class, long.class);
                method.setAccessible(true); previous.signature = (long) method.invoke(null, vertices(), 6L);
            } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
            RoadChecks.check(RoadGraph.older(previous.signature, vertices()), "node branches: v6 signature requests safe fresh planning");
        }
        // Matches CampaignRoads.start(... fresh=true): old blocks remain in its CAS journal, old edges are not reused.
        RoadPlanner planner = new RoadPlanner(vertices(), previous != null && !RoadGraph.older(previous.signature, vertices()) ? previous : null, occupied, p);
        while (!planner.step(1_000_000L)) { }
        RoadGraph graph = planner.result();
        RoadGroundProbe world = new RoadGroundProbe() {
            public int floor(int x, int z) { return 65; }
            public int classify(int x, int y, int z) {
                if (y >= 64 && y < 75) for (int[] root : roots)
                    if (Math.abs(x - root[0]) <= 14 && Math.abs(z - root[1]) <= 14) return KEEP;
                return y < 65 ? NATURAL : AIR;
            }
            public int minY() { return 0; }
            public int maxY() { return 319; }
        };
        Map<Long, Integer> built = new HashMap<>(); List<Long> approaches = new ArrayList<>(); int blocked = 0; int[] keepHits = {0};
        for (RoadEdge edge : graph.edges) {
            if (!edge.usable()) continue;
            RoadLine line = RoadCenterline.build(edge, p); Long approach = null;
            for (int i = 0; i < line.n; i++) {
                double radius = Math.hypot(line.x[i], line.z[i]);
                if ((edge.a == 0 || edge.b == 0) && edge.a != edge.b && RoadKind.built(line.kind[i]) && radius > 100 && radius < 120)
                    approach = key(line.x[i], line.z[i]);
            }
            if (approach != null) approaches.add(approach);
            for (int section = 0; section < line.sections(RoadSection.SECTION); section++)
                // as CampaignRoadBuilder: dressing sees the road network; every pavement material counts (RD-3 round 9 paves town / wild
                // surfaces near and far from nodes, OP_SURFACE alone misses the whole approach)
                if (!RoadSection.ops(line, section, p, RoadGroundProbe.withRoads(world, graph.hardMask(p)), 1, (x,y,z,kind,lateral) -> {
                    if (world.classify(x,y,z) == RoadGroundProbe.KEEP) keepHits[0]++;
                    if (RoadKind.pavement(kind) || kind == RoadKind.OP_SHOULDER)
                        if (Math.hypot(x,z) < 150) built.put(key(x,z),y);
                })) blocked++;
        }
        Set<Long> seen = new HashSet<>(); ArrayDeque<Long> queue = new ArrayDeque<>();
        if (!approaches.isEmpty()) { queue.add(approaches.get(0)); seen.add(approaches.get(0)); }
        while (!queue.isEmpty()) {
            long point = queue.remove(); int x=(int)(point>>32), z=(int)point; Integer y=built.get(point); if(y==null)continue;
            for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                long next=key(x+d[0],z+d[1]); Integer ny=built.get(next);
                if(ny!=null&&Math.abs(ny-y)<=1&&seen.add(next))queue.add(next);
            }
        }
        String label=upgrade?"v6 occupied battery upgrade: ":"battery installed before roads: ";
        RoadChecks.check(blocked==0,label+"actual RoadSection construction has no blocked segment ("+blocked+")");
        RoadChecks.check(keepHits[0]==0,label+"weapons/fortifications untouched");
        RoadChecks.check(approaches.size()==3&&seen.containsAll(approaches),label+"all approaches physically connected after construction");
    }

    private static String json(RoadParams p, boolean gentle) {
        RoadGraph graph = plan(p, gentle, false);
        StringBuilder out = new StringBuilder("{\"name\":\"").append(gentle ? "gentle" : "flat").append("\",\"surface\":\"")
                .append(gentle ? "65+floor((x+z)/28)" : "65").append("\",\"edges\":[");
        boolean firstEdge = true;
        for (RoadEdge e : graph.edges) {
            if (!e.usable()) continue;
            if (!firstEdge) out.append(','); firstEdge = false;
            out.append("{\"id\":").append(e.id).append(",\"a\":").append(e.a).append(",\"b\":").append(e.b)
                    .append(",\"connector\":").append(e.a == e.b).append(",\"points\":[");
            RoadLine line = RoadCenterline.build(e, p);
            for (int i = 0; i < line.n; i++) {
                if (i > 0) out.append(',');
                out.append('[').append(line.x[i]).append(',').append(line.y[i]).append(',').append(line.z[i]).append(',').append(line.kind[i]).append(']');
            }
            out.append("]}");
        }
        return out.append("]}").toString();
    }
    public static void main(String[] args) throws Exception {
        RoadParams p = new RoadParams();
        if (args.length == 0 || args[0].equals("--check")) {
            if (args.length > 1) p.mutation = Integer.parseInt(args[1]);
            run(p);
            System.out.println("node branches checks=" + RoadChecks.checks + " failed=" + RoadChecks.failed);
            if (RoadChecks.failed > 0) System.exit(1);
            return;
        }
        StringBuilder out = new StringBuilder("{\"schema\":1,\"planner_version\":").append(RoadGraph.PLAN_VERSION)
                .append(",\"node\":[0,0],\"half_width\":").append(p.halfWidth).append(",\"shoulders\":").append(p.shoulders())
                .append(",\"vertices\":[");
        boolean first = true;
        for (RoadVertex v : vertices()) { if (!first) out.append(','); first = false; out.append('[').append(v.id).append(',').append(v.x).append(',').append(v.z).append(']'); }
        out.append("],\"scenarios\":[").append(json(p, false)).append(',').append(json(p, true)).append("]}\n");
        Files.writeString(Path.of(args[0]), out.toString());
    }
}
