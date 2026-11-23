import com.yourname.radaraddon.campaign.CampaignSingleZone;
import java.util.*;

/** ZONE-1 offline checks for CampaignSingleZone (run by tools/ai/test_campaign_single_zone.py). Exit 1 on the first failed group. */
public final class SingleZoneChecks {
    static int fails;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL " + what); } }

    public static void main(String[] a) throws Exception {
        shapes();
        sourcePure();
        mix();
        System.out.println(fails == 0 ? "single zone checks: all passed" : "single zone checks: " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }

    /** Card v2 section 4: 1000 seeds. */
    static void shapes() {
        int[] quads = new int[4];
        Set<String> distinct = new HashSet<>();
        int bad = 0;
        double minD = 1e18, maxD = 0, maxFar = 0;
        for (long seed = 0; seed < 1000; seed++) {
            long sd = seed * 0x9E3779B97F4A7C15L + 12345;
            CampaignSingleZone.Shape s = CampaignSingleZone.shape(sd), t = CampaignSingleZone.shape(sd);
            double[] xs = s.xs(), zs = s.zs();
            String tag = "seed " + sd;
            int before = fails;
            check(xs.length == 12 && zs.length == 12, tag + ": 12 points");
            double area = CampaignSingleZone.area(xs, zs);
            check(Math.abs(area - 590e6) <= 5.9e6, tag + ": area 590 km2 +-1%, was " + area / 1e6);
            check(!CampaignSingleZone.inside(xs, zs, 0, 0), tag + ": origin outside");
            double near = CampaignSingleZone.distance(xs, zs, 0, 0);
            check(Math.abs(near - 5000) <= 5, tag + ": nearest point 5000 +-5 from origin, was " + near);
            check(Arrays.equals(xs, t.xs()) && Arrays.equals(zs, t.zs()) && s.quadrant == t.quadrant, tag + ": same seed, same shape bit for bit");
            // angles round the centre strictly increasing (mod 2 pi, one turn) and no two non-adjacent edges cross
            double turn = 0;
            for (int i = 0; i < 12; i++) {
                int j = (i + 1) % 12;
                double d = Math.atan2(zs[j] - s.cz, xs[j] - s.cx) - Math.atan2(zs[i] - s.cz, xs[i] - s.cx);
                while (d <= -Math.PI) d += 2 * Math.PI; while (d > Math.PI) d -= 2 * Math.PI;
                check(d > 0, tag + ": angle " + i + "->" + j + " increases");
                turn += d;
            }
            check(Math.abs(turn - 2 * Math.PI) < 1e-6, tag + ": one turn round the centre");
            check(!selfCrossing(xs, zs), tag + ": not self-intersecting");
            // the zone lies in its quadrant's direction: its centre has the quadrant's signs
            check(Math.signum(s.cx) == CampaignSingleZone.qx(s.quadrant) && Math.signum(s.cz) == CampaignSingleZone.qz(s.quadrant), tag + ": centre in quadrant " + s.quadrant);
            quads[s.quadrant]++;
            distinct.add(Arrays.toString(xs));
            if (fails > before) bad++;
            double cd = Math.hypot(s.cx, s.cz); minD = Math.min(minD, cd); maxD = Math.max(maxD, cd);
            for (int i = 0; i < 12; i++) maxFar = Math.max(maxFar, Math.hypot(xs[i], zs[i]));
            if (bad > 5) break;   // keep the output short
        }
        for (int q = 0; q < 4; q++) check(quads[q] >= 150, "quadrant " + q + " at least 15% of 1000 seeds, was " + quads[q]);
        check(distinct.size() == 1000 || bad > 0, "different seeds, different shapes: " + distinct.size() + " distinct of 1000");
        System.out.printf("shapes: quadrants %s, centre %.0f-%.0f m from origin, farthest vertex %.0f m%n", Arrays.toString(quads), minD, maxD, maxFar);
    }

    static boolean selfCrossing(double[] xs, double[] zs) {
        int n = xs.length;
        for (int i = 0; i < n; i++)
            for (int j = i + 2; j < n; j++) {
                if (i == 0 && j == n - 1) continue;   // adjacent through the wrap
                if (cross(xs[i], zs[i], xs[(i + 1) % n], zs[(i + 1) % n], xs[j], zs[j], xs[(j + 1) % n], zs[(j + 1) % n])) return true;
            }
        return false;
    }

    static boolean cross(double ax, double az, double bx, double bz, double cx, double cz, double dx, double dz) {
        double d1 = (dx - cx) * (az - cz) - (dz - cz) * (ax - cx), d2 = (dx - cx) * (bz - cz) - (dz - cz) * (bx - cx);
        double d3 = (bx - ax) * (cz - az) - (bz - az) * (cx - ax), d4 = (bx - ax) * (dz - az) - (bz - az) * (dx - ax);
        return (d1 > 0) != (d2 > 0) && (d3 > 0) != (d4 > 0);
    }

    /** The pure class imports nothing from Minecraft. */
    static void sourcePure() throws Exception {
        String path = System.getProperty("zone1.src");
        if (path == null) { check(false, "zone1.src not given"); return; }
        String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), java.nio.charset.StandardCharsets.UTF_8);
        check(!src.contains("net.minecraft"), "CampaignSingleZone uses no net.minecraft class");
        for (String line : src.split("\n")) if (line.startsWith("import ")) check(line.startsWith("import java."), "only java.* imports: " + line);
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
