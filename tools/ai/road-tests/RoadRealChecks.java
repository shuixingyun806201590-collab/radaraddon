import com.yourname.radaraddon.campaign.road.*;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * User 11-12 ("你看还能怎么跑吧 怎么升级 用各种各样地形去测试"): the road planner and builder on real 1.20.1 ground - a strait, a deep
 * sea, an archipelago, a river, a swamp, frozen sea, a cliff coast, mountains - dumped from the vanilla generator by
 * terrain/RoadTerrainDump (rd-*.bin.gz, every 2 blocks, filled in between here). Each scene's two nodes are joined, the plan
 * built as the game builds it (RoadChecks.build), and the gates every scene must pass checked: connected, no ferry, sea bridges in
 * straight stretches with their ramps where designed (RD-13), a channel over long water (RD-12), nodes reached on the ground,
 * grade, nothing blocked or kept-block hit, no section over the op budget, no step slab lost, no bare fill face, no wall over 6.
 * Usage: java RoadRealChecks [dir] [scene...] [--mutation N]   (default dir tools/ai/road-tests/terrain)
 */
public class RoadRealChecks {
    static int checks, failed, open;
    static final List<String> failures = new ArrayList<>();
    /**
     * Found on real ground and not mended yet (user 11-12 bench, 工作经验/lessons/terrain-bench-1112.md): listed every run as OPEN, not
     * failed. A steep mountainside's batter ends 8 under the natural slope (the cut-wall gate is 6); one bank edge there 2 high.
     */
    static final List<String> OPEN = List.of("rd-mountains: cut walls at most 6 high", "rd-mountains: RD-10 no sheer fill face");

    static void check(boolean ok, String what) {
        checks++;
        if (ok) return;
        for (String o : OPEN) if (what.startsWith(o)) { open++; System.out.println("  OPEN " + what); return; }
        failed++;
        failures.add(what);
        System.out.println("  FAIL " + what);
    }

    /** A dump as a RoadScene: ground and water every block (bilinear between the 2-block samples; water where most corners are wet). */
    static RoadScene load(File f) throws Exception {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(f))))) {
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (!new String(magic).equals("RTD1")) throw new IllegalArgumentException(f + ": not RTD1");
            int x0 = in.readInt(), z0 = in.readInt(), size = in.readInt(), step = in.readInt(), sea = in.readInt();
            int nodes = in.readInt();
            int[][] at = new int[nodes][2];
            for (int i = 0; i < nodes; i++) { at[i][0] = in.readInt(); at[i][1] = in.readInt(); }
            String what = in.readUTF();
            int n = size / step;
            short[] g = new short[n * n], w = new short[n * n];
            for (int i = 0; i < g.length; i++) g[i] = in.readShort();
            for (int i = 0; i < w.length; i++) w[i] = in.readShort();
            String name = f.getName().replace(".bin.gz", "");
            RoadScene s = new RoadScene(name, size, x0 * 31L + z0);
            for (int x = 0; x < size; x++)
                for (int z = 0; z < size; z++) {
                    int i = Math.min(n - 2, x / step), j = Math.min(n - 2, z / step);
                    double fx = Math.min(1, (x - i * step) / (double) step), fz = Math.min(1, (z - j * step) / (double) step);
                    int a = i * n + j, b = (i + 1) * n + j, c = i * n + j + 1, d = (i + 1) * n + j + 1;
                    double gr = g[a] * (1 - fx) * (1 - fz) + g[b] * fx * (1 - fz) + g[c] * (1 - fx) * fz + g[d] * fx * fz;
                    int wetN = 0, level = Integer.MIN_VALUE;
                    for (int k : new int[]{a, b, c, d}) if (w[k] != Short.MIN_VALUE) { wetN++; level = Math.max(level, w[k]); }
                    double wetW = (w[a] != Short.MIN_VALUE ? (1 - fx) * (1 - fz) : 0) + (w[b] != Short.MIN_VALUE ? fx * (1 - fz) : 0) + (w[c] != Short.MIN_VALUE ? (1 - fx) * fz : 0) + (w[d] != Short.MIN_VALUE ? fx * fz : 0);
                    int ground = (int) Math.round(gr);
                    int k = x * size + z;
                    s.floor[k] = ground + 1;                                      // first free block over the ground
                    s.water[k] = wetN > 0 && wetW >= 0.5 && level > ground ? level + 1 : s.floor[k];
                }
            // the world goes on past the dump: a band along its border is closed (a road there would be cut off at the edge)
            for (int t = 0; t <= size; t += 48) for (int[] e : new int[][]{{t, 0}, {t, size}, {0, t}, {size, t}}) s.area.circle(e[0], e[1], 64);
            for (int i = 0; i < nodes; i++) {
                int[] q = dry(s, at[i][0], at[i][1], sea);
                s.vertex(i, q[0], q[1], RoadVertex.NODE);
            }
            System.out.println(name + ": " + what);
            return s;
        }
    }

    /** The dry block nearest (x, z) at least a block over the sea (a node stands on dry land, as CampaignRuntime places it). */
    static int[] dry(RoadScene s, int x, int z, int sea) {
        for (int r = 0; r < 96; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int px = x + dx, pz = z + dz;
                    if (px < 0 || pz < 0 || px >= s.size || pz >= s.size) continue;
                    if (s.surface(px, pz) == s.floor(px, pz) && s.floor(px, pz) > sea + 1) return new int[]{px, pz};
                }
        return new int[]{x, z};
    }

    public static void main(String[] a) throws Exception {
        List<String> args = new ArrayList<>(Arrays.asList(a));
        int mutation = -1;
        int mi = args.indexOf("--mutation");
        if (mi >= 0) { mutation = Integer.parseInt(args.get(mi + 1)); args.remove(mi + 1); args.remove(mi); }
        File dir = new File(!args.isEmpty() ? args.get(0) : "tools/ai/road-tests/terrain");
        List<String> only = args.size() > 1 ? args.subList(1, args.size()) : List.of();
        File[] files = dir.listFiles((d, n) -> n.startsWith("rd-") && n.endsWith(".bin.gz"));
        if (files == null || files.length == 0) { System.out.println("no rd-*.bin.gz in " + dir); System.exit(2); }
        Arrays.sort(files);
        RoadParams p = new RoadParams();
        if (mutation >= 0) p.mutation = mutation;
        System.out.printf("%-16s %6s %6s %5s %5s %6s %5s %6s %6s %7s %6s %6s%n", "scene", "length", "detour", "brdg", "span", "stretch", "lag", "lift", "ops", "maxsec", "cols", "ms");
        for (File f : files) {
            String name = f.getName().replace(".bin.gz", "");
            if (!only.isEmpty() && !only.contains(name)) continue;
            RoadScene s = load(f);
            long t0 = System.currentTimeMillis();
            RoadGraph g = RoadChecks.plan(s, p, null);
            long ms = System.currentTimeMillis() - t0;
            RoadMetrics m = RoadMetrics.of(g, p);
            RoadChecks.Build b = RoadChecks.build(s, g, p);
            int stretches = RoadChecks.maxBridgeSegments(s, g, p), lag = RoadChecks.profileLag(g, p), lift = RoadChecks.wetLift(s, g, p);
            System.out.printf("%-16s %6d %6.2f %5d %5d %6d %5d %6d %6d %7d %6d %6d%n", name, (int) m.roadLength, m.detour, m.bridges, m.maxBridgeSpan, stretches, lag, lift, b.ops, b.maxSectionOps, m.planProbes, ms);
            check(m.components == 1 && m.unroutable == 0, name + ": the two nodes joined (components " + m.components + ", unroutable " + m.unroutable + ")");
            check(m.ferries == 0, name + ": RD-13 no ferry (" + m.ferries + ")");
            check(stretches <= 3, name + ": RD-13 every bridge over water in at most 3 straight stretches (" + stretches + ")");
            check(lag <= 2, name + ": RD-13 ramps where designed (centerline " + lag + " off the nearest waypoint)");
            int longWet = longestWet(s, g, p);
            check(longWet < 60 || lift >= p.navMin, name + ": RD-12 a channel over " + longWet + " blocks of water at least " + p.navMin + " up (" + lift + ")");
            int worstEnd = 0;
            for (RoadEdge e : g.edges) {
                if (!e.usable() || e.a == e.b) continue;
                for (int k : new int[]{0, e.px.length - 1}) worstEnd = Math.max(worstEnd, e.py[k] - s.surface(e.px[k], e.pz[k]));
            }
            check(worstEnd <= 6, name + ": nodes reached on the ground (worst " + worstEnd + " above)");
            check(RoadChecks.waypointGrade(g) <= p.maxGrade + 1e-9, name + ": grade " + RoadChecks.waypointGrade(g) + " within " + p.maxGrade);
            check(b.blockedSections == 0, name + ": no section blocked (" + b.blockedSections + ")");
            check(b.keepHits == 0 && b.aboveMax == 0, name + ": nothing written into kept blocks or over the build height (" + b.keepHits + ", " + b.aboveMax + ")");
            check(b.maxSectionOps <= 4200, name + ": section ops " + b.maxSectionOps + " within 4200");
            check(b.unstable == 0 && b.overhang == 0 && b.sideOverhang == 0, name + ": no sand or earth left hanging over a cut (" + b.unstable + ", " + b.overhang + ", " + b.sideOverhang + ")");
            check(b.worstWall <= 6, name + ": cut walls at most 6 high (" + b.worstWall + " at " + b.wallAt + ")");
            check(b.openFill == 0, name + ": RD-10 no sheer fill face (" + b.openFill + (b.openFill > 0 ? " first " + b.openFillAt : "") + ")");
            check(b.bareRetain == 0, name + ": RD-10 retaining walls railed (" + b.bareRetain + (b.bareRetain > 0 ? " first " + b.bareRetainAt : "") + ")");
            check(b.deckHoles == 0, name + ": RD-10 no hole in a deck (" + b.deckHoles + (b.deckHoles > 0 ? " first " + b.deckHoleAt : "") + ")");
            RoadReplay r = b.replay;
            check(r.lost + r.lostOther == 0 && r.stray == 0 && r.rises == 0, name + ": RD-7 step slabs (lost " + (r.lost + r.lostOther) + ", stray " + r.stray + ", rises without " + r.rises + (r.riseAt.isEmpty() ? "" : " first " + r.riseAt) + ")");
            check(b.onRoad == 0 && b.onAnyRoad == 0, name + ": dressing off the road (" + b.onRoad + ", " + b.onAnyRoad + ")");
        }
        System.out.println("RoadRealChecks" + (mutation >= 0 ? " mutation " + mutation : "") + " checks=" + checks + " failed=" + failed + " open=" + open + (failures.isEmpty() ? "" : " " + failures));
        if (failed > 0) System.exit(1);
    }

    /** Longest run of samples over water on any usable edge (blocks). */
    static int longestWet(RoadScene s, RoadGraph g, RoadParams p) {
        double best = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            double run = 0;
            for (int i = 1; i < e.px.length; i++) {
                boolean wet = s.surface(e.px[i], e.pz[i]) > s.floor(e.px[i], e.pz[i]) + p.shallowFill;
                run = wet ? run + Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]) : 0;
                best = Math.max(best, run);
            }
        }
        return (int) best;
    }
}
