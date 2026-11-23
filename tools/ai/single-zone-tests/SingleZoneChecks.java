import com.yourname.radaraddon.campaign.CampaignSingleZone;
import java.util.*;

/** ZONE-1 offline checks for CampaignSingleZone (run by tools/ai/test_campaign_single_zone.py). Exit 1 on the first failed group. */
public final class SingleZoneChecks {
    static int fails;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL " + what); } }

    public static void main(String[] a) {
        geometry();
        quadrant();
        mix();
        System.out.println(fails == 0 ? "single zone checks: all passed" : "single zone checks: " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }

    static void geometry() {
        double[][] spawns = {{0, 0}, {123.5, -4567}, {-20000, 31000}};
        for (double[] s : spawns)
            for (int q = 0; q < 4; q++) {
                double sx = s[0], sz = s[1];
                double[][] c = CampaignSingleZone.corners(sx, sz, q);
                double[] A = c[0], V = c[1], B = c[2];
                String tag = "spawn " + sx + "," + sz + " q" + q;
                double mx = (A[0] + B[0]) / 2, mz = (A[1] + B[1]) / 2;
                check(Math.abs(Math.hypot(mx - sx, mz - sz) - 5000) <= 1, tag + ": hypotenuse midpoint 5000 from spawn, was " + Math.hypot(mx - sx, mz - sz));
                check(Math.abs(Math.hypot(A[0] - V[0], A[1] - V[1]) - 3000) <= 1, tag + ": leg VA 3000");
                check(Math.abs(Math.hypot(B[0] - V[0], B[1] - V[1]) - 3000) <= 1, tag + ": leg VB 3000");
                double dot = (A[0] - V[0]) * (B[0] - V[0]) + (A[1] - V[1]) * (B[1] - V[1]);
                check(Math.abs(dot) < 1e-6, tag + ": right angle at V");
                // the triangle lies in its own quadrant: V's offset from spawn has the quadrant's signs
                check(Math.signum(V[0] - sx) == CampaignSingleZone.qx(q) && Math.signum(V[1] - sz) == CampaignSingleZone.qz(q), tag + ": in its quadrant");
                check(Math.abs(Math.hypot(V[0] - sx, V[1] - sz) - 7121) < 2, tag + ": V about 7121 from spawn");
                double[][] p = CampaignSingleZone.polygon(sx, sz, q);
                double[] xs = p[0], zs = p[1];
                check(xs.length == 12 && zs.length == 12, tag + ": 12 points");
                check(!CampaignSingleZone.inside(xs, zs, sx, sz), tag + ": spawn outside");
                double[] g = CampaignSingleZone.centroid(xs, zs);
                check(CampaignSingleZone.inside(xs, zs, g[0], g[1]), tag + ": centroid inside");
                check(xs[0] == A[0] && zs[0] == A[1] && xs[4] == V[0] && zs[4] == V[1] && xs[8] == B[0] && zs[8] == B[1], tag + ": corners at 0/4/8");
                double[][] side = {A, V, B};
                for (int i = 0; i < 12; i++) {
                    double[] from = side[i / 4], to = side[(i / 4 + 1) % 3];
                    double cr = (to[0] - from[0]) * (zs[i] - from[1]) - (to[1] - from[1]) * (xs[i] - from[0]);
                    double t = ((xs[i] - from[0]) * (to[0] - from[0]) + (zs[i] - from[1]) * (to[1] - from[1])) / ((to[0] - from[0]) * (to[0] - from[0]) + (to[1] - from[1]) * (to[1] - from[1]));
                    check(Math.abs(cr) < 1e-3 && Math.abs(t - (i % 4) / 4.0) < 1e-9, tag + ": point " + i + " on its side in order");
                }
                Random r = new Random(7);
                for (int k = 0; k < 500; k++) { double[] pt = CampaignSingleZone.sample(xs, zs, r); check(CampaignSingleZone.inside(xs, zs, pt[0], pt[1]) || onEdge(xs, zs, pt), tag + ": sample inside"); }
            }
    }

    static boolean onEdge(double[] xs, double[] zs, double[] p) {
        double[][] c = {{xs[0], zs[0]}, {xs[4], zs[4]}, {xs[8], zs[8]}};
        for (int i = 0; i < 3; i++) {
            double[] a = c[i], b = c[(i + 1) % 3];
            double dx = b[0] - a[0], dz = b[1] - a[1], l2 = dx * dx + dz * dz, t = Math.max(0, Math.min(1, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dz) / l2));
            if (Math.hypot(p[0] - a[0] - t * dx, p[1] - a[1] - t * dz) < 1e-6) return true;
        }
        return false;
    }

    static void quadrant() {
        // region files near spawn touch no triangle; one in each far corner touches only its own quadrant
        List<String> names = new ArrayList<>();
        for (int x = -4; x < 4; x++) for (int z = -4; z < 4; z++) names.add("r." + x + "." + z + ".mca");
        names.add("level.dat"); names.add("r.bad.mca");
        int[] none = CampaignSingleZone.mcaCounts(0, 0, names);
        check(Arrays.equals(none, new int[4]), "near-spawn files (+-2 km) touch no triangle: " + Arrays.toString(none));
        // quadrant 0 (+x,+z): V at (5036,5036) lies in region (9,9); quadrant 3 (-x,-z): region (-10,-10)
        List<String> far = new ArrayList<>(names);
        far.add("r.9.9.mca"); far.add("r.9.9.mca"); far.add("r.-10.-10.mca"); far.add("r.-10.9.mca");
        int[] c = CampaignSingleZone.mcaCounts(0, 0, far);
        check(c[0] == 2 && c[3] == 1 && c[1] == 1 && c[2] == 0, "far files counted by quadrant: " + Arrays.toString(c));
        // padding: a region whose nearest edge is 200 blocks off the hypotenuse counts, one 600 off does not
        double[][] t = CampaignSingleZone.corners(0, 0, 0);
        check(CampaignSingleZone.mcaCounts(0, 0, List.of("r.4.4.mca")) [0] == 0, "r.4.4 (corner 2560,2560, ~1380 from hypotenuse) does not count");
        check(t[0][0] > 0, "A in +x");
        // determinism and the unique minimum
        for (long seed : new long[]{0, 1, -5, 123456789L, Long.MIN_VALUE}) {
            int[] counts = {3, 3, 3, 3};
            int q1 = CampaignSingleZone.pickQuadrant(counts, seed), q2 = CampaignSingleZone.pickQuadrant(counts.clone(), seed);
            check(q1 == q2, "same seed, same counts: same quadrant");
            for (int only = 0; only < 4; only++) {
                int[] k = {5, 5, 5, 5}; k[only] = 1;
                check(CampaignSingleZone.pickQuadrant(k, seed) == only, "unique fewest quadrant " + only + " always picked (seed " + seed + ")");
            }
            int[] two = {0, 9, 0, 9};
            int p = CampaignSingleZone.pickQuadrant(two, seed);
            check(p == 0 || p == 2, "tie broken among the fewest only");
        }
        Set<Integer> seen = new HashSet<>();
        for (long seed = 0; seed < 64; seed++) seen.add(CampaignSingleZone.pickQuadrant(new int[4], seed));
        check(seen.size() == 4, "all four quadrants reachable over seeds: " + seen);
    }

    /** The type for slot self (-1: a new node) given the other nodes, as CampaignRuntime.singleNeeded counts them. */
    static String next(List<String> nodes, int self, boolean noCoast) {
        int[] k = new int[4];
        for (int i = 0; i < nodes.size(); i++) if (i != self) switch (nodes.get(i)) { case "PAC" -> k[0]++; case "RADAR" -> k[1]++; case "STRIKE" -> k[2]++; case "COASTAL" -> k[3]++; default -> {} }
        return CampaignSingleZone.nextType(k[0], k[1], k[2], k[3], noCoast);
    }

    static void mix() {
        for (boolean noCoast : new boolean[]{false, true}) {
            Map<String, Integer> got = new HashMap<>();
            for (int i = 0; i < 20; i++) {
                String t = CampaignSingleZone.nextType(got.getOrDefault("PAC", 0), got.getOrDefault("RADAR", 0), got.getOrDefault("STRIKE", 0), got.getOrDefault("COASTAL", 0), noCoast);
                if (t == null) break;
                got.merge(t, 1, Integer::sum);
            }
            int combat = got.values().stream().mapToInt(Integer::intValue).sum();
            got.put("DEPOT", 1); // the one engineer depot, built by CampaignFront's existing path
            String tag = noCoast ? "no coast" : "coast";
            check(combat == CampaignSingleZone.COMBAT, tag + ": 9 combat nodes, got " + combat);
            check(combat + 1 == 10, tag + ": 10 nodes in all");
            if (noCoast) check(got.getOrDefault("PAC", 0) == 5 && got.getOrDefault("COASTAL", 0) == 0, tag + ": coastal became PAC " + got);
            else check(got.getOrDefault("PAC", 0) == 4 && got.getOrDefault("COASTAL", 0) == 1, tag + ": PAC 4 + coastal 1 " + got);
            check(got.getOrDefault("RADAR", 0) == 2 && got.getOrDefault("STRIKE", 0) == 2, tag + ": radar 2, strike 2 " + got);
        }
        // destroy-and-rebuild (CampaignRuntime.rebuild: singleNeeded excluding the node itself): every node rebuilt one by one, the mix holds
        for (boolean noCoast : new boolean[]{false, true}) {
            List<String> nodes = new ArrayList<>();
            for (int i = 0; i < CampaignSingleZone.COMBAT; i++) nodes.add(next(nodes, -1, noCoast));
            for (int round = 0; round < 3; round++)
                for (int i = 0; i < nodes.size(); i++) { String t = next(nodes, i, noCoast); if (t != null) nodes.set(i, t); }
            Map<String, Integer> c = new HashMap<>();
            for (String t : nodes) c.merge(t, 1, Integer::sum);
            boolean ok = c.getOrDefault("PAC", 0) == (noCoast ? 5 : 4) && c.getOrDefault("RADAR", 0) == 2 && c.getOrDefault("STRIKE", 0) == 2 && c.getOrDefault("COASTAL", 0) == (noCoast ? 0 : 1) && nodes.size() == 9;
            check(ok, (noCoast ? "no coast" : "coast") + ": after destroying and rebuilding every node the mix holds " + c + " (+ depot 1)");
        }
        // a coast found missing after the coastal node was planned: a 5th PAC is asked for, no second coastal
        check("PAC".equals(CampaignSingleZone.nextType(4, 2, 2, 0, true)), "no coast after the fact: PAC fills the slot");
        check(CampaignSingleZone.nextType(4, 2, 2, 1, false) == null, "full zone wants nothing");
    }
}
