import com.yourname.radaraddon.campaign.city.*;

import java.io.File;
import java.util.*;

/**
 * A campaign world in miniature: four town sites of real 1.20.1 terrain for a world seed - terrain/CityWorldSim's (sited in the
 * four zones as the game does) or terrain/CityTerrainDump's (river, river in hills, coast, hills) - taken as campaign zones 0-3 - zone = province, the town's seed as CampaignCities gives it
 * (world seed ^ 0xC17 * (zone + 1)), its radius as CitySiting gives it - each planned and described: name, kind, province,
 * skyline, houses, street walls, and the generic soundness rules of the city checks (nothing in the water but harbour works,
 * every street cell connected, 5 clear over the carriageways). As the game does, a site its siting would not take (score NaN) is
 * passed over, and a site whose plan comes out empty is given up (RD-5) for the next one of its kind (mc-kind-1, mc-kind-2 from
 * CityTerrainDump's ranks). With a blocks directory it also writes the previews and block dumps (city.blocks) for
 * tools/ai/mc-render.
 * Usage: java -Dcity.blocks=<dir> ... CitySimulate <worldSeed> <terrainDir> [previewDir]
 */
public class CitySimulate {
    public static void main(String[] a) throws Exception {
        long world = Long.parseLong(a[0]);
        File dir = new File(a[1]), previews = a.length > 2 ? new File(a[2]) : null;
        if (previews != null) previews.mkdirs();
        // terrain/CityWorldSim's zones (sited the game's way), or terrain/CityTerrainDump's four kinds of site
        boolean zones = new File(dir, "zone0.bin.gz").exists();
        String[] sites = zones ? new String[]{"zone0", "zone1", "zone2", "zone3"} : new String[]{"mc-river", "mc-river-hills", "mc-coast", "mc-hills"};
        int bad = 0;
        for (int zone = 0; zone < sites.length; zone++) {
            long seed = world ^ (0xC17L * (zone + 1));
            CityChecks.Scene s = null;
            CityParams p = null;
            CityPlan plan = null;
            long ms = 0;
            for (int rank = 0; rank < 3 && plan == null; rank++) {
                File f = new File(dir, sites[zone] + (rank > 0 ? "-" + rank : "") + ".bin.gz");
                if (!f.exists()) continue;
                CityChecks.Scene q = load(f, zones ? sites[zone] : "zone" + zone + "-" + sites[zone].substring(3) + (rank > 0 ? "-" + rank : ""));
                double score = CitySiting.score(q, q.cx, q.cz, new CityParams().radius);
                if (Double.isNaN(score)) { System.out.printf("区 %d  城址 %d,%d：游戏的选址评分不收（水太多或城心是水），跳过%n", zone, q.cx, q.cz); continue; }
                CityParams qp = new CityParams();
                qp.radius = CitySiting.radius(q, q.cx, q.cz, qp.radius);
                qp.province = zone;
                long t0 = System.nanoTime();
                CityPlan qplan = CityPlanner.plan(q, qp, q.cx, q.cz, q.entry, seed);
                ms = (System.nanoTime() - t0) / 1_000_000;
                if (qplan.houses.isEmpty()) { System.out.printf("区 %d  城址 %d,%d：规划为空（%s），游戏会放弃这里换下一个城址%n", zone, q.cx, q.cz, qplan.log.get(qplan.log.size() - 1)); continue; }
                s = q; p = qp; plan = qplan;
            }
            if (plan == null) { System.out.printf("区 %d：没有可用的城址%n", zone); bad++; continue; }
            List<String> marks = new ArrayList<>();
            for (CityPlan.House h : plan.houses) if (h.type.matches("angled:(spire|lighthouse|windmill|watertower|gasworks).*")) marks.add(h.type.substring(7) + " " + h.height);
            System.out.printf("区 %d  %s（%s）  城址 %d,%d  半径 %d  种子 %d  规划 %d ms%n", zone, plan.name, CityIdentity.zh(plan.kind, plan.province), s.cx, s.cz, p.radius, seed, ms);
            System.out.printf("  天际线 %s%n  配色 %s%n  地标 %s%n", plan.skyline, plan.character, marks);
            if (!plan.fort.isEmpty()) System.out.printf("  要塞遗址 在 %d,%d（相对城心），地面 %d，土路 %d 格%n", plan.fortX - s.cx, plan.fortZ - s.cz, plan.fortFloor, plan.fortPath);
            int[] garden = CityChecks.gardenShare(s, p, plan);
            System.out.printf("  街 %d 条，房 %d 户，方块 %d；临街盖满 %.0f%%，后院种植 %d/%d%n", plan.streets.size(), plan.houses.size(), plan.size(), CityChecks.frontage(s, p, plan) * 100, garden[0], garden[1]);
            // the generic soundness rules
            int[] wet = {0};
            final CityChecks.Scene fs = s;
            final CityPlan fp = plan;
            plan.forEach((x, y, z, id) -> { if (fs.wet(x, z) && !fp.harbour.contains(CityPlan.cell(x, z)) && !fp.ponds.contains(CityPlan.cell(x, z))) wet[0]++; });
            int connected = connected(plan), blocked = headroom(plan);
            boolean ok = wet[0] == 0 && connected == plan.street.size() && blocked == 0;
            if (!ok) bad++;
            System.out.printf("  检查：水里的方块 %d，连通的街格 %d/%d，车行道 5 格净空内的方块 %d -> %s%n", wet[0], connected, plan.street.size(), blocked, ok ? "通过" : "不通过");
            if (!ok || plan.houses.isEmpty() || System.getenv("CITY_LOG") != null) System.out.println("  规划日志：" + String.join("; ", plan.log));
            if (previews != null) CityPreview.render(s, plan, new File(previews, "city1-" + s.name));
        }
        System.out.println(bad == 0 ? "四座城全部通过" : bad + " 座城未通过");
    }

    static CityChecks.Scene load(File f, String name) throws java.io.IOException {
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.util.zip.GZIPInputStream(new java.io.FileInputStream(f))))) {
            byte[] magic = new byte[4];
            in.readFully(magic);
            int x0 = in.readInt(), z0 = in.readInt(), n = in.readInt(), sea = in.readInt();
            short[] g = new short[n * n], w = new short[n * n];
            for (int i = 0; i < g.length; i++) g[i] = in.readShort();
            for (int i = 0; i < w.length; i++) w[i] = in.readShort();
            int cx = x0 + n / 2, cz = z0 + n / 2;
            java.util.function.IntBinaryOperator ground = (x, z) -> g[Math.max(0, Math.min(n - 1, x - x0)) * n + Math.max(0, Math.min(n - 1, z - z0))];
            java.util.function.IntBinaryOperator water = (x, z) -> { short v = w[Math.max(0, Math.min(n - 1, x - x0)) * n + Math.max(0, Math.min(n - 1, z - z0))]; return v == Short.MIN_VALUE ? Integer.MIN_VALUE : v; };
            double entry = Math.PI;
            for (double e : new double[]{Math.PI, 0, -Math.PI / 2, Math.PI / 2, 3 * Math.PI / 4, -3 * Math.PI / 4, Math.PI / 4, -Math.PI / 4}) {
                int ex = (int) Math.round(cx + Math.cos(e) * (n / 2 - 34)), ez = (int) Math.round(cz + Math.sin(e) * (n / 2 - 34));
                if (water.applyAsInt(ex, ez) <= ground.applyAsInt(ex, ez) && ground.applyAsInt(ex, ez) >= sea) { entry = e; break; }
            }
            CityChecks.Scene s = new CityChecks.Scene(name, cx, cz, entry, ground, null);
            s.waterF = water;
            return s;
        }
    }

    /** Street cells reached from the main street's start in steps of one block at most. */
    static int connected(CityPlan plan) {
        if (plan.streets.isEmpty()) return 0;
        CityPlan.Street main = plan.streets.get(0);
        long start = CityPlan.cell((int) Math.round(main.x[0]), (int) Math.round(main.z[0]));
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        if (plan.street.containsKey(start)) { q.add(start); seen.add(start); }
        while (!q.isEmpty()) {
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = plan.street.get(c);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                Integer ml = plan.street.get(m);
                if (ml != null && Math.abs(ml - lev) <= 1 && seen.add(m)) q.add(m);
            }
        }
        return seen.size();
    }

    /** Solid blocks within 5 over a carriageway (pavements and pier decks aside, as the city checks). */
    static int headroom(CityPlan plan) {
        int n = 0;
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
            int kind = plan.streetKind.get(e.getKey());
            if (kind == 1 || kind == 3) continue;
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey()), lev = e.getValue();
            for (int y = lev + 1; y <= lev + 5; y++) {
                String b = plan.get(x, y, z);
                if (b == null || b.equals(CityPlan.AIR) || (y == lev + 1 && (b.contains("_slab") || b.startsWith("minecraft:rail")))) continue;   // tram rails lie in the street
                if (System.getenv("CITY_DEBUG") != null) System.out.println("    over carriageway: " + x + "," + y + "," + z + " " + b + " kind " + kind + " lev " + lev);
                n++;
                break;
            }
        }
        return n;
    }
}
