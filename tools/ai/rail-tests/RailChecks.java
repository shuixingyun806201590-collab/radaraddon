import com.yourname.radaraddon.campaign.city.*;
import com.yourname.radaraddon.campaign.rail.*;

import java.io.File;
import java.util.*;

/**
 * RAIL-1 checks (user 11-03 "路你再补一个路 是铁路 差不多就在公路附近 ... 城市也要增加一个必定有的建筑 火车站"): on each town scene
 * (CityChecks' terrain), the town planned with its station, then the railway from the station's outer end out of town beside the
 * road's way in, to near the scene's edge. Gates on the laid result (terrain, the town's blocks, the line's works and track):
 * the track one connected line from the buffer stop to the line's last block; bends 45 degrees, slopes within Create's rules and
 * 1 in 8; nothing in a train's way; every point of the line borne; the line beside the road, never on it.
 * Usage: java RailChecks [--blocks dir] [--no-mutations] [--mutation N]
 */
final class RailChecks {
    static int checks, failed;
    static final List<String> failures = new ArrayList<>();

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; failures.add(what); System.out.println("  FAIL " + what); }
    }

    public static void main(String[] args) throws Exception {
        RailRepairCheck.main(new String[0]);
        File blocks = null;
        int only = -1;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--blocks")) blocks = new File(args[++i]);
            else if (args[i].equals("--mutation")) only = Integer.parseInt(args[++i]);
        }
        if (only >= 0) {
            RailParams rp = new RailParams(); rp.mutation = only;
            run(rp, null);
            System.out.println((failed == 0 ? "PASS" : "FAIL") + " checks=" + checks + " failed=" + failed + " (mutation " + only + ")");
            System.exit(failed == 0 ? 0 : 1);
        }
        run(new RailParams(), blocks);
        if (Arrays.asList(args).contains("--no-mutations")) { System.out.println("production: checks=" + checks + " failed=" + failed); System.exit(failed == 0 ? 0 : 1); }
        int pc = checks, pf = failed;
        List<String> pfs = new ArrayList<>(failures);
        int[] muts = {RailParams.MUT_STEEP, RailParams.MUT_SHARP, RailParams.MUT_NO_BRIDGE, RailParams.MUT_LOW_CLEARANCE, RailParams.MUT_NO_ROAD, RailParams.MUT_GAP, RailParams.MUT_LOOSE_END};
        String[] names = {"steep", "sharp", "no-bridge", "low-clearance", "no-road", "gap", "loose-end"};
        int caught = 0;
        System.out.println("| mutation | result | first failure |");
        for (int m = 0; m < muts.length; m++) {
            checks = 0; failed = 0; failures.clear();
            RailParams rp = new RailParams(); rp.mutation = muts[m];
            java.io.PrintStream o = System.out;
            System.setOut(new java.io.PrintStream(java.io.OutputStream.nullOutputStream()));
            try { run(rp, null); } catch (RuntimeException ex) { failed++; failures.add("exception " + ex); }
            System.setOut(o);
            if (failed > 0) caught++;
            System.out.printf("| %-14s | %s | %s |%n", names[m], failed > 0 ? "caught" : "MISSED", failures.isEmpty() ? "" : failures.get(0));
        }
        System.out.println("production: checks=" + pc + " failed=" + pf + (pfs.isEmpty() ? "" : " " + pfs));
        System.out.println("mutations caught: " + caught + "/" + muts.length);
        System.exit(pf == 0 && caught == muts.length ? 0 : 1);
    }

    /**
     * A line across country with no town: a ridge it must cut through (or tunnel under), a valley too deep to fill (a viaduct), a river
     * (a viaduct over the water); a road alongside the whole way.
     */
    static void country(RailParams rp, File blocks) throws Exception {
        CityChecks.Scene s = new CityChecks.Scene("country", 0, 0, 0, (x, z) -> {
            double ridge = 34 * Math.exp(-Math.pow((x - 260) / 32.0, 2)), valley = -22 * Math.exp(-Math.pow((x - 560) / 30.0, 2));
            return 86 + (int) Math.round(ridge + valley + 1.5 * CityChecks.noise(x, z, 20, 7));   // the valley floor above the sea (63)
        }, (x, z) -> Math.abs(x - 760) <= 9);
        HALF = 1000;
        List<int[]> road = new ArrayList<>();
        for (int x = 0; x <= 1000; x += 3) road.add(new int[]{x, 0});
        RailTerrain terrain = new RailTerrain() {
            public int ground(int x, int z) { return s.ground(x, z); }
            public int water(int x, int z) { return s.water(x, z); }
            public boolean blocked(int x, int z) { return x < 0 || x > 1000 || Math.abs(z) > 200; }
        };
        RailPlanner planner = new RailPlanner(terrain, rp, road);
        RailBuild b = planner.plan(0, s.ground(0, 20) + 1, 20, 0, 960, 20, 16);
        audit(s, b, rp, road, 960, 20, null, blocks);
    }

    /**
     * RAIL-2 (user 11-05 "还要包括对路和铁路的升级 ... 主动修改地形"): station to station across country - a ridge, a deep valley, a river,
     * a road alongside - from station A's outer end into station B's (RailPlanner.link). {@code turn}: B's station lies across the
     * line's way (its axis north-south), the line comes round into it. One track from A's buffer stop to B's, B's last stretch on its
     * axis at its level, and RAIL-1's gates over the whole line. {@code grid} (part B, as the game plans it: CampaignRailLines): the
     * route and its levels found on the ground read at 8-block grid corners (the town search's memo of the generator), the track
     * and earthworks then built along that route on every column's own ground.
     */
    static void link(RailParams rp, File blocks, boolean turn, boolean grid) throws Exception {
        String name = grid ? "link-grid" : turn ? "link-turn" : "link";
        CityChecks.Scene s = new CityChecks.Scene(name, 0, 0, 0, (x, z) -> {
            double ridge = 34 * Math.exp(-Math.pow((x - 300) / 32.0, 2)), valley = -22 * Math.exp(-Math.pow((x - 600) / 30.0, 2));
            return 86 + (int) Math.round(ridge + valley + 1.5 * CityChecks.noise(x, z, 20, 9));
        }, (x, z) -> Math.abs(x - 780) <= 9);
        HALF = 1100;
        // A heads east from (0, 20); B's outer end at (1000, 20) heading west (straight), or at (960, -180) heading south (turn)
        int ax = 0, az = 20, bx = turn ? 960 : 1000, bz = turn ? -180 : 20, aux = 1, auz = 0, bux = turn ? 0 : -1, buz = turn ? 1 : 0;
        CityStation sa = new CityStation(ax - aux * CityStation.LENGTH, az - auz * CityStation.LENGTH, aux, auz, -auz, aux, s.ground(ax, az) + 3);
        CityStation sb = new CityStation(bx - bux * CityStation.LENGTH, bz - buz * CityStation.LENGTH, bux, buz, -buz, bux, s.ground(bx, bz) + 3);
        List<int[]> road = new ArrayList<>();
        for (int x = 0; x <= 1000; x += 3) road.add(new int[]{x, turn ? 40 : 0});        // turn: the road south of the line (B lies north)
        if (turn) for (int z = 40; z >= -180; z -= 3) road.add(new int[]{1000, z});
        RailTerrain terrain = new RailTerrain() {
            public int ground(int x, int z) { return s.ground(x, z); }
            public int water(int x, int z) { return s.water(x, z); }
            public boolean blocked(int x, int z) {   // the scene's edge; the two stations' grounds behind their outer ends
                if (x < -60 || x > 1060 || Math.abs(z) > 400) return true;
                for (CityStation st : new CityStation[]{sa, sb})
                    for (int a = 0; a < CityStation.LENGTH; a++) if (Math.abs(x - st.x(a, 0)) <= 4 && Math.abs(z - st.z(a, 0)) <= 4 && Math.abs((x - st.x(a, 0)) * st.ux + (z - st.z(a, 0)) * st.uz) == 0) return true;
                return false;
            }
        };
        RailPlanner planner = new RailPlanner(terrain, rp, road);
        StringBuilder why = new StringBuilder();
        RailBuild b;
        if (!grid) b = planner.link(sa.outerX(), sa.trackY(), sa.outerZ(), RailGeom.heading(aux, auz), sb.outerX(), sb.trackY(), sb.outerZ(), RailGeom.heading(bux, buz), why);
        else {
            RailTerrain coarse = new RailTerrain() {
                public int ground(int x, int z) { return terrain.ground(x & ~7, z & ~7); }
                public int water(int x, int z) { return terrain.water(x & ~7, z & ~7); }
                public boolean blocked(int x, int z) { return terrain.blocked(x, z); }
            };
            RailBuild route = new RailPlanner(coarse, rp, road).link(sa.outerX(), sa.trackY(), sa.outerZ(), RailGeom.heading(aux, auz), sb.outerX(), sb.trackY(), sb.outerZ(), RailGeom.heading(bux, buz), why);
            b = null;
            if (route != null) {
                List<int[]> nodes = new ArrayList<>();                 // RailBuild's {x, z, h, y, move} as buildLevelled takes them (CampaignRailData.levelled)
                for (int[] nd : route.nodes) nodes.add(new int[]{nd[0], nd[1], nd[2], nd[4], nd[3]});
                b = planner.buildLevelled(nodes);
                b.log.addAll(route.log);
                b.log.add("grid: route on 8-block corners (" + route.track.size() + " track), earthworks on every column (viaduct " + route.viaduct + " -> " + b.viaduct + ", tunnel " + route.tunnel + " -> " + b.tunnel + ")");
            }
        }
        if (b == null) { check(false, name + ": RAIL-2 a line from station A into station B (" + why + ")"); return; }
        audit(s, b, rp, road, sb.outerX(), sb.outerZ(), new Object[]{null, null, sa}, blocks);
        // into B: the last node is B's outer end at its level, heading in; the line's last 8 track blocks on B's axis at its level
        int[] last = b.nodes.get(b.nodes.size() - 1);
        int in = RailGeom.heading(-bux, -buz), onAxis = 0;
        for (int[] tb : b.track) {
            int along = (tb[0] - sb.outerX()) * bux + (tb[2] - sb.outerZ()) * buz, across = (tb[0] - sb.outerX()) * -buz + (tb[2] - sb.outerZ()) * bux;
            if (along >= 0 && along < 8 && across == 0 && tb[1] == sb.trackY() && (tb[3] & 3) == (in & 3)) onAxis++;
        }
        boolean end = last[0] == sb.outerX() && last[1] == sb.outerZ() && last[3] == sb.trackY() && last[2] == in;
        check(end && onAxis >= 8, name + ": RAIL-2 the line comes into station B on its axis at its level (last node " + last[0] + "," + last[1] + " level " + last[3] + " heading " + last[2]
                + ", B's end " + sb.outerX() + "," + sb.outerZ() + " level " + sb.trackY() + " heading in " + in + "; " + onAxis + " of the last 8 blocks on its axis)");
        // one track from A's buffer stop to B's: both stations' tracks and the line
        Map<Long, int[]> tracks = new HashMap<>();
        for (CityStation st : new CityStation[]{sa, sb})
            for (int a = 0; a <= CityStation.LENGTH; a++) tracks.put(key(st.x(a, 0), st.trackY(), st.z(a, 0)), new int[]{st.x(a, 0), st.trackY(), st.z(a, 0), st.ux != 0 ? 0 : 2});
        for (int[] tb : b.track) tracks.put(key(tb[0], tb[1], tb[2]), tb);
        Map<Long, List<Long>> links = new HashMap<>();
        for (int[] tb : tracks.values())
            for (int sg = -1; sg <= 1; sg += 2) {
                long nk = key(tb[0] + RailGeom.DX[tb[3]] * sg, tb[1], tb[2] + RailGeom.DZ[tb[3]] * sg);
                int[] o = tracks.get(nk);
                if (o != null && (o[3] & 3) == (tb[3] & 3)) links.computeIfAbsent(key(tb[0], tb[1], tb[2]), k -> new ArrayList<>()).add(nk);
            }
        for (double[] c : b.curves) {
            long ka = key((int) c[0], (int) c[1], (int) c[2]), kb = key((int) c[3], (int) c[4], (int) c[5]);
            links.computeIfAbsent(ka, k -> new ArrayList<>()).add(kb);
            links.computeIfAbsent(kb, k -> new ArrayList<>()).add(ka);
        }
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        long from = key(sa.x(0, 0), sa.trackY(), sa.z(0, 0)), to = key(sb.x(0, 0), sb.trackY(), sb.z(0, 0));
        q.add(from); seen.add(from);
        while (!q.isEmpty()) for (long nk : links.getOrDefault(q.poll(), List.of())) if (seen.add(nk)) q.add(nk);
        check(seen.contains(to) && seen.size() == tracks.size(), name + ": RAIL-2 one track from A's buffer stop to B's (B's reached " + seen.contains(to) + ", " + (tracks.size() - seen.size()) + " blocks off it)");
    }

    static void run(RailParams rp, File blocks) throws Exception {
        if (System.getenv("RAIL_ONLY") == null || Arrays.asList(System.getenv("RAIL_ONLY").split(",")).contains("country")) country(rp, blocks);
        for (boolean turn : new boolean[]{false, true})
            if (System.getenv("RAIL_ONLY") == null || Arrays.asList(System.getenv("RAIL_ONLY").split(",")).contains(turn ? "link-turn" : "link")) link(rp, blocks, turn, false);
        if (System.getenv("RAIL_ONLY") == null || Arrays.asList(System.getenv("RAIL_ONLY").split(",")).contains("link-grid")) link(rp, blocks, false, true);
        for (CityChecks.Scene s : CityChecks.scenes()) {
            if (System.getenv("RAIL_ONLY") != null && !Arrays.asList(System.getenv("RAIL_ONLY").split(",")).contains(s.name)) continue;
            CityParams sp = new CityParams();
            if (s.name.startsWith("mc-")) sp.radius = CitySiting.radius(s, s.cx, s.cz, sp.radius);
            sp.province = CityChecks.PROVINCE.getOrDefault(s.name, -1);
            if (s.name.equals("capital")) { sp.radius = CityParams.CAPITAL_RADIUS; sp.capital = true; }   // CITY-21: the capital as the city checks plan it
            CityPlan plan = CityPlanner.plan(s, sp, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
            CityStation st = plan.station;
            if (st == null) { check(false, s.name + ": a station to start from"); continue; }
            scene(s, sp, plan, st, rp, blocks);
        }
    }

    /** The scene's edge: the terrain dumps reach 204 from the centre; the synthetic scenes go on (a longer line). */
    static int HALF = 200;

    static void scene(CityChecks.Scene s, CityParams sp, CityPlan plan, CityStation st, RailParams rp, File blocks) throws Exception {
        // Keep the same distance outside the city as in the original 120-block town scene.
        HALF = Math.max(s.name.startsWith("mc-") ? 360 : 460, sp.radius + (s.name.startsWith("mc-") ? 240 : 340));
        double ex = Math.cos(s.entry), ez = Math.sin(s.entry);
        // the road's way in: a straight line from the town's edge out along the entry (the campaign road arrives that way)
        List<int[]> road = new ArrayList<>();
        for (int d = sp.radius + 4; d <= HALF + 40; d += 3) road.add(new int[]{(int) Math.round(s.cx + ex * d), (int) Math.round(s.cz + ez * d)});
        RailTerrain terrain = new RailTerrain() {
            public int ground(int x, int z) { return s.ground(x, z); }
            public int water(int x, int z) { return s.water(x, z); }
            public boolean blocked(int x, int z) {
                double d = Math.hypot(x - s.cx, z - s.cz);
                return d < sp.radius + 1 || Math.abs(x - s.cx) > HALF || Math.abs(z - s.cz) > HALF;   // the station's track ends 1-2 past the rim
            }
        };
        int h0 = st.ux > 0 ? 0 : st.ux < 0 ? 4 : st.uz > 0 ? 2 : 6;
        // the goal: near the scene's edge beside the road's way out, on the station's side of it
        double side = Math.signum((st.outerX() - s.cx) * -ez + (st.outerZ() - s.cz) * ex);
        int gd = HALF - 24, gx = (int) Math.round(s.cx + ex * gd - ez * side * 20), gz = (int) Math.round(s.cz + ez * gd + ex * side * 20);
        RailPlanner planner = new RailPlanner(terrain, rp, road);
        RailBuild b = planner.plan(st.outerX(), st.trackY(), st.outerZ(), h0, gx, gz, 16);
        audit(s, b, rp, road, gx, gz, new Object[]{sp, plan, st}, blocks);
    }

    /** The gates on a planned line; {@code town}: {CityParams, CityPlan, CityStation} when it leaves a town's station. */
    static void audit(CityChecks.Scene s, RailBuild b, RailParams rp, List<int[]> road, int gx, int gz, Object[] town, File blocks) throws Exception {
        CityPlan plan = town == null ? null : (CityPlan) town[1];
        CityStation st = town == null ? null : (CityStation) town[2];
        String n = s.name;
        check(b.reached, n + ": RAIL-1 the line reaches its goal (" + b.expanded + " expanded)");
        // ---- the world after the town and the line
        Map<Long, String> world = new HashMap<>();
        if (plan != null) plan.forEach((x, y, z, id) -> world.put(key(x, y, z), id));
        String[] style = RailBuild.OFFLINE;
        for (int[] o : b.ops) world.put(key(o[0], o[1], o[2]), style[o[3]]);
        for (int[] tb : b.track) world.put(key(tb[0], tb[1], tb[2]), RailBuild.trackState(rp.track, tb[3], tb[4] == 1));
        java.util.function.Function<int[], String> at = q -> {
            String id = world.get(key(q[0], q[1], q[2]));
            if (id != null) return id;
            int g = s.ground(q[0], q[2]);
            if (q[1] > g) return s.wet(q[0], q[2]) && q[1] <= s.water(q[0], q[2]) ? "minecraft:water" : null;
            return q[1] == g ? "minecraft:grass_block" : "minecraft:dirt";
        };
        // ---- connected: from the buffer stop along the station's track and the line to its last node
        Map<Long, int[]> tracks = new HashMap<>();
        int[] n0 = b.nodes.get(0);
        if (st != null) for (int a = 0; a <= CityStation.LENGTH; a++) tracks.put(key(st.x(a, 0), st.trackY(), st.z(a, 0)), new int[]{st.x(a, 0), st.trackY(), st.z(a, 0), st.ux != 0 ? 0 : 2});
        else tracks.put(key(n0[0], n0[3], n0[1]), new int[]{n0[0], n0[3], n0[1], n0[2]});
        for (int[] tb : b.track) tracks.put(key(tb[0], tb[1], tb[2]), tb);
        Map<Long, List<Long>> links = new HashMap<>();
        for (int[] tb : tracks.values()) {
            int h = tb[3];
            for (int sg = -1; sg <= 1; sg += 2) {
                long nk = key(tb[0] + RailGeom.DX[h] * sg, tb[1], tb[2] + RailGeom.DZ[h] * sg);
                int[] o = tracks.get(nk);
                if (o != null && (o[3] & 3) == (h & 3)) links.computeIfAbsent(key(tb[0], tb[1], tb[2]), k -> new ArrayList<>()).add(nk);
            }
        }
        int badCurves = 0;
        String badAt = "";
        for (double[] c : b.curves) {
            long ka = key((int) c[0], (int) c[1], (int) c[2]), kb = key((int) c[3], (int) c[4], (int) c[5]);
            if (!tracks.containsKey(ka) || !tracks.containsKey(kb)) { badCurves++; if (badAt.isEmpty()) badAt = "curve end missing at " + (int) c[0] + "," + (int) c[2]; continue; }
            links.computeIfAbsent(ka, k -> new ArrayList<>()).add(kb);
            links.computeIfAbsent(kb, k -> new ArrayList<>()).add(ka);
            double ang = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, c[12] * -c[14] + c[13] * -c[15]))));
            double run = Math.hypot(c[3] - c[0], c[5] - c[2]), rise = Math.abs(c[4] - c[1]);
            if (c[16] == 0 && Math.abs(ang - 45) > 0.5) { badCurves++; if (badAt.isEmpty()) badAt = "bend of " + Math.round(ang) + " degrees at " + (int) c[0] + "," + (int) c[2]; }
            if (c[16] == 1 && (rise > rp.maxRise || run > rp.maxRamp + 0.5 || run + 1 < Math.max(rise < 4 ? 4 * rise : 3 * rise, 6))) { badCurves++; if (badAt.isEmpty()) badAt = "slope " + rise + " over " + run + " at " + (int) c[0] + "," + (int) c[2]; }
        }
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        long first = st != null ? key(st.x(0, 0), st.trackY(), st.z(0, 0)) : key(n0[0], n0[3], n0[1]);
        q.add(first); seen.add(first);
        while (!q.isEmpty()) for (long nk : links.getOrDefault(q.poll(), List.of())) if (seen.add(nk)) q.add(nk);
        int[] last = b.nodes.get(b.nodes.size() - 1);
        boolean reachedEnd = seen.contains(key(last[0], last[3], last[1]));
        int stray = 0;
        String strayAt = "";
        for (Map.Entry<Long, int[]> en : tracks.entrySet()) if (!seen.contains(en.getKey())) { stray++; if (strayAt.isEmpty()) { int[] tb = en.getValue(); strayAt = ", first " + tb[0] + "," + tb[1] + "," + tb[2] + " heading " + tb[3] + (tb.length > 4 ? " turn " + tb[4] : ""); } }
        check(reachedEnd && stray == 0, n + ": RAIL-1 one track from the buffer stop to the line's end (end reached " + reachedEnd + ", blocks off the line " + stray + strayAt + ")");
        check(badCurves == 0, n + ": RAIL-1 bends of 45 degrees, slopes within Create's rules (" + badCurves + (badAt.isEmpty() ? "" : ", first " + badAt) + ")");
        check(b.worstGrade <= 1.0 / 8 + 1e-9, n + ": RAIL-1 no steeper than 1 in 8 (" + String.format("%.3f", b.worstGrade) + ")");
        // ---- a train's way: 3 wide, 4 high over the track's level, free of anything solid; every point of the line borne
        int blocked = 0, unborne = 0;
        String bAt = "", uAt = "";
        for (int i = 0; i < b.line.size(); i++) {
            double[] c = b.line.get(i);
            double dx = i + 1 < b.line.size() ? b.line.get(i + 1)[0] - c[0] : c[0] - b.line.get(i - 1)[0], dz = i + 1 < b.line.size() ? b.line.get(i + 1)[2] - c[2] : c[2] - b.line.get(i - 1)[2];
            double l = Math.hypot(dx, dz);
            if (l < 1e-9) continue;
            double nx = -dz / l, nz = dx / l;
            int y = (int) Math.floor(c[1]);
            for (double lat = -1; lat <= 1; lat += 1)
                for (int yy = y + 1; yy <= y + new RailParams().clearance; yy++) {
                    int x = (int) Math.floor(c[0] + nx * lat), z = (int) Math.floor(c[2] + nz * lat);
                    String id = at.apply(new int[]{x, yy, z});
                    if (id != null && !id.endsWith(":air") && !id.contains("track") && !id.contains("buffer")) { blocked++; if (bAt.isEmpty()) bAt = id + " at " + x + "," + yy + "," + z; }
                }
            // the surface under the point: the top of the first solid block (or bottom slab) below it; the track no more than a quarter
            // block (and a hair) over it or into it
            double surf = Double.NaN;
            String under = null;
            for (int yy = (int) Math.floor(c[1]) + 1; yy >= (int) Math.floor(c[1]) - 3 && Double.isNaN(surf); yy--) {
                String o = at.apply(new int[]{(int) Math.floor(c[0]), yy, (int) Math.floor(c[2])});
                if (o == null || o.endsWith(":air") || o.contains("track") || o.contains("buffer")) continue;
                under = o;
                surf = o.equals("minecraft:water") ? Double.NEGATIVE_INFINITY : o.contains("_slab[type=bottom") ? yy + 0.5 : yy + 1;
            }
            if (Double.isNaN(surf) || c[1] - surf > 0.3 || surf - c[1] > 0.3) {
                unborne++;
                if (uAt.isEmpty()) {
                    int ux = (int) Math.floor(c[0]), uz = (int) Math.floor(c[2]);
                    StringBuilder col = new StringBuilder();
                    for (int yy = y + 2; yy >= y - 4; yy--) { String o = at.apply(new int[]{ux, yy, uz}); col.append(yy).append('=').append(o == null ? "-" : o.replace("minecraft:", "").replaceAll("\\[.*", "")).append(' '); }
                    StringBuilder ys = new StringBuilder();
                    for (double[] o : b.line) if ((int) Math.floor(o[0]) == ux && (int) Math.floor(o[2]) == uz) ys.append(String.format(Locale.ROOT, "%.2f@%.2f,%.2f ", o[1], o[0], o[2]));
                    uAt = ux + "," + uz + " line y " + String.format("%.2f", c[1]) + " surface " + surf + " flags " + (int) c[3] + " ground " + s.ground(ux, uz) + " column " + col + " samples " + ys;
                }
            }
        }
        check(blocked == 0, n + ": RAIL-1 nothing in a train's way, 3 wide and " + new RailParams().clearance + " high (" + blocked + (bAt.isEmpty() ? "" : ", first " + bAt) + ")");
        // ---- earthworks within bounds: an embankment no higher than fillMax (a viaduct beyond), a cutting no deeper than cutMax (a tunnel)
        int high = 0, deep = 0;
        String hAt = "";
        RailParams std = new RailParams();
        for (double[] c : b.line) {
            int x = (int) Math.floor(c[0]), z = (int) Math.floor(c[2]), top = (int) Math.floor(c[1]) - 1, gr = s.ground(x, z);
            if (c[3] != 0 || s.wet(x, z)) continue;
            if (top - gr > std.fillMax) { high++; if (hAt.isEmpty()) hAt = "embankment " + (top - gr) + " at " + x + "," + z; }
            if (gr - top > std.cutMax) { deep++; if (hAt.isEmpty()) hAt = "cutting " + (gr - top) + " at " + x + "," + z; }
        }
        check(high + deep == 0, n + ": RAIL-1 embankments within " + std.fillMax + " and cuttings within " + std.cutMax + " (viaducts and tunnels beyond) (" + (high + deep) + (hAt.isEmpty() ? "" : ", first " + hAt) + ")");
        check(unborne == 0, n + ": RAIL-1 every point of the line borne by ballast or a deck, within 0.3 (" + unborne + (uAt.isEmpty() ? "" : ", first " + uAt) + ")");
        // ---- beside the road: never on it, near it (the last 40 blocks to the goal aside)
        int onRoad = 0, far = 0, counted = 0;
        double sum = 0;
        boolean joined = false;   // until the line first comes beside the road (a station on the town's far side goes round first)
        for (double[] c : b.line) {
            if (Math.hypot(c[0] - gx, c[2] - gz) < 40) continue;
            double d = 1e9;
            for (int[] r : road) d = Math.min(d, Math.hypot(r[0] - c[0], r[1] - c[2]));
            if (d < rp.near - 4) onRoad++;
            joined |= d <= rp.far;
            if (!joined) continue;
            counted++; sum += d;
            if (d > rp.far + 24) far++;
        }
        check(onRoad == 0, n + ": RAIL-1 the line keeps off the road (" + onRoad + " points within " + (rp.near - 4) + ")");
        check(joined && far * 10 <= Math.max(1, counted), n + ": RAIL-1 the line comes beside the road and stays there (" + (joined ? far + "/" + counted + " points over " + (rp.far + 24) + " away, mean " + Math.round(counted == 0 ? 0 : sum / counted) : "never within " + rp.far) + ")");
        System.out.println("  " + n + " rail: " + String.join("; ", b.log));
        if (blocks != null) dump(s, b, world, at, rp, new File(blocks, "rail-" + s.name));
    }

    static long key(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | (y & 0xFFFL);
    }

    /** Blocks (x y z state, relative to the centre) and curves (JSON) for tools/ai/mc-render. */
    static void dump(CityChecks.Scene s, RailBuild b, Map<Long, String> world, java.util.function.Function<int[], String> at, RailParams rp, File base) throws Exception {
        base.getParentFile().mkdirs();
        // the line and 40 round it, and the station's ground (its outer end is the line's first node)
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (double[] c : b.line) { x0 = Math.min(x0, (int) c[0]); x1 = Math.max(x1, (int) c[0]); z0 = Math.min(z0, (int) c[2]); z1 = Math.max(z1, (int) c[2]); }
        int[] n0 = b.nodes.get(0);
        x0 = Math.min(x0, n0[0] - 70); x1 = Math.max(x1, n0[0] + 70); z0 = Math.min(z0, n0[1] - 70); z1 = Math.max(z1, n0[1] + 70);
        x0 -= 40; x1 += 40; z0 -= 40; z1 += 40;
        try (java.io.Writer w = new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(base.getPath() + "-blocks.txt.gz")), java.nio.charset.StandardCharsets.UTF_8)) {
            for (int x = x0 - s.cx; x <= x1 - s.cx; x++)
                for (int z = z0 - s.cz; z <= z1 - s.cz; z++) {
                    int wx = s.cx + x, wz = s.cz + z, g = s.ground(wx, wz);
                    for (int y = Math.min(g, 63) - 4; y <= g + 64; y++) {
                        String id = at.apply(new int[]{wx, y, wz});
                        if (id == null || id.endsWith("air")) continue;
                        // only what can be seen: something open next to it
                        boolean shows = false;
                        for (int[] d : new int[][]{{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}}) {
                            String o = at.apply(new int[]{wx + d[0], y + d[1], wz + d[2]});
                            if (o == null || o.endsWith("air") || o.contains("water") || o.contains("[") || o.contains("glass")) { shows = true; break; }
                        }
                        if (!shows) continue;
                        w.write(x + " " + y + " " + z + " " + id + "\n");
                    }
                }
        }
        StringBuilder js = new StringBuilder("[");
        for (double[] c : b.curves) {
            if (js.length() > 1) js.append(",");
            js.append(String.format(Locale.ROOT, "{\"s1\":[%.4f,%.4f,%.4f],\"s2\":[%.4f,%.4f,%.4f],\"a1\":[%.6f,0,%.6f],\"a2\":[%.6f,0,%.6f],\"track\":\"%s\"}",
                    c[6] - s.cx, c[7], c[8] - s.cz, c[9] - s.cx, c[10], c[11] - s.cz, c[12], c[13], c[14], c[15], rp.track));
        }
        js.append("]");
        java.nio.file.Files.writeString(new File(base.getPath() + "-curves.json").toPath(), js.toString());
        System.out.println("  wrote " + base.getPath() + "-blocks.txt.gz and -curves.json");
    }
}
