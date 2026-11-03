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
 * Usage: java RailChecks [--blocks dir] [--mutation N]
 */
final class RailChecks {
    static int checks, failed;
    static final List<String> failures = new ArrayList<>();

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; failures.add(what); System.out.println("  FAIL " + what); }
    }

    public static void main(String[] args) throws Exception {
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
        int pc = checks, pf = failed;
        List<String> pfs = new ArrayList<>(failures);
        int[] muts = {RailParams.MUT_STEEP, RailParams.MUT_SHARP, RailParams.MUT_NO_BRIDGE, RailParams.MUT_LOW_CLEARANCE, RailParams.MUT_NO_ROAD, RailParams.MUT_GAP};
        String[] names = {"steep", "sharp", "no-bridge", "low-clearance", "no-road", "gap"};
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

    static void run(RailParams rp, File blocks) throws Exception {
        for (CityChecks.Scene s : CityChecks.scenes()) {
            if (System.getenv("RAIL_ONLY") != null && !Arrays.asList(System.getenv("RAIL_ONLY").split(",")).contains(s.name)) continue;
            CityParams sp = new CityParams();
            if (s.name.startsWith("mc-")) sp.radius = CitySiting.radius(s, s.cx, s.cz, sp.radius);
            sp.province = CityChecks.PROVINCE.getOrDefault(s.name, -1);
            CityPlan plan = CityPlanner.plan(s, sp, s.cx, s.cz, s.entry, CityChecks.SEED);
            CityStation st = plan.station;
            if (st == null) { check(false, s.name + ": a station to start from"); continue; }
            scene(s, sp, plan, st, rp, blocks);
        }
    }

    /** The scene's edge: the terrain dumps reach 204 from the centre; the synthetic scenes are unbounded (keep the same). */
    static final int HALF = 200;

    static void scene(CityChecks.Scene s, CityParams sp, CityPlan plan, CityStation st, RailParams rp, File blocks) throws Exception {
        double ex = Math.cos(s.entry), ez = Math.sin(s.entry);
        // the road's way in: a straight line from the town's edge out along the entry (the campaign road arrives that way)
        List<int[]> road = new ArrayList<>();
        for (int d = sp.radius + 4; d <= HALF + 40; d += 3) road.add(new int[]{(int) Math.round(s.cx + ex * d), (int) Math.round(s.cz + ez * d)});
        RailTerrain terrain = new RailTerrain() {
            public int ground(int x, int z) { return s.ground(x, z); }
            public int water(int x, int z) { return s.water(x, z); }
            public boolean blocked(int x, int z) {
                double d = Math.hypot(x - s.cx, z - s.cz);
                return d < sp.radius + 3 || Math.abs(x - s.cx) > HALF || Math.abs(z - s.cz) > HALF;
            }
        };
        int h0 = st.ux > 0 ? 0 : st.ux < 0 ? 4 : st.uz > 0 ? 2 : 6;
        // the goal: near the scene's edge beside the road's way out, on the station's side of it
        double side = Math.signum((st.outerX() - s.cx) * -ez + (st.outerZ() - s.cz) * ex);
        int gd = HALF - 24, gx = (int) Math.round(s.cx + ex * gd - ez * side * 20), gz = (int) Math.round(s.cz + ez * gd + ex * side * 20);
        RailPlanner planner = new RailPlanner(terrain, rp, road);
        RailBuild b = planner.plan(st.outerX(), st.trackY(), st.outerZ(), h0, gx, gz, 16);
        String n = s.name;
        System.out.println("  " + n + " rail: " + String.join("; ", b.log));
        check(b.reached, n + ": RAIL-1 the line reaches its goal (" + b.expanded + " expanded)");
        // ---- the world after the town and the line
        Map<Long, String> world = new HashMap<>();
        plan.forEach((x, y, z, id) -> world.put(key(x, y, z), id));
        String[] style = {"minecraft:air", "minecraft:dirt", "minecraft:stone", "minecraft:gravel", "minecraft:gravel", "minecraft:grass_block",
                "minecraft:stone_bricks", "minecraft:stone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]", "minecraft:stone_bricks", "minecraft:stone_bricks", "minecraft:air"};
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
        for (int a = 0; a <= CityStation.LENGTH; a++) tracks.put(key(st.x(a, 0), st.trackY(), st.z(a, 0)), new int[]{st.x(a, 0), st.trackY(), st.z(a, 0), st.ux != 0 ? 0 : 2});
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
        long first = key(st.x(0, 0), st.trackY(), st.z(0, 0));
        q.add(first); seen.add(first);
        while (!q.isEmpty()) for (long nk : links.getOrDefault(q.poll(), List.of())) if (seen.add(nk)) q.add(nk);
        int[] last = b.nodes.get(b.nodes.size() - 1);
        boolean reachedEnd = seen.contains(key(last[0], last[3], last[1]));
        int stray = 0;
        for (long k : tracks.keySet()) if (!seen.contains(k)) stray++;
        check(reachedEnd && stray == 0, n + ": RAIL-1 one track from the buffer stop to the line's end (end reached " + reachedEnd + ", blocks off the line " + stray + ")");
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
                for (int yy = y + 1; yy <= y + 4; yy++) {
                    int x = (int) Math.floor(c[0] + nx * lat), z = (int) Math.floor(c[2] + nz * lat);
                    String id = at.apply(new int[]{x, yy, z});
                    if (id != null && !id.endsWith(":air") && !id.contains("track") && !id.contains("buffer")) { blocked++; if (bAt.isEmpty()) bAt = id + " at " + x + "," + yy + "," + z; }
                }
            String under = at.apply(new int[]{(int) Math.floor(c[0]), y - 1, (int) Math.floor(c[2])});
            if (under == null || under.endsWith(":air") || under.contains("water")) { unborne++; if (uAt.isEmpty()) uAt = (int) Math.floor(c[0]) + "," + (y - 1) + "," + (int) Math.floor(c[2]) + " " + under; }
        }
        check(blocked == 0, n + ": RAIL-1 nothing in a train's way (" + blocked + (bAt.isEmpty() ? "" : ", first " + bAt) + ")");
        check(unborne == 0, n + ": RAIL-1 every point of the line borne by ballast or a deck (" + unborne + (uAt.isEmpty() ? "" : ", first " + uAt) + ")");
        // ---- beside the road: never on it, near it (the last 40 blocks to the goal aside)
        int onRoad = 0, far = 0, counted = 0;
        double sum = 0;
        for (double[] c : b.line) {
            if (Math.hypot(c[0] - gx, c[2] - gz) < 40) continue;
            double d = 1e9;
            for (int[] r : road) d = Math.min(d, Math.hypot(r[0] - c[0], r[1] - c[2]));
            counted++; sum += d;
            if (d < rp.near - 4) onRoad++;
            if (d > rp.far + 24) far++;
        }
        check(onRoad == 0, n + ": RAIL-1 the line keeps off the road (" + onRoad + " points within " + (rp.near - 4) + ")");
        check(far * 10 <= Math.max(1, counted), n + ": RAIL-1 the line runs beside the road (" + far + "/" + counted + " points over " + (rp.far + 24) + " away, mean " + Math.round(counted == 0 ? 0 : sum / counted) + ")");
        if (blocks != null) dump(s, sp, plan, b, world, at, rp, new File(blocks, "rail-" + s.name));
    }

    static long key(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | (y & 0xFFFL);
    }

    /** Blocks (x y z state, relative to the centre) and curves (JSON) for tools/ai/mc-render. */
    static void dump(CityChecks.Scene s, CityParams sp, CityPlan plan, RailBuild b, Map<Long, String> world, java.util.function.Function<int[], String> at, RailParams rp, File base) throws Exception {
        base.getParentFile().mkdirs();
        int r = HALF;
        try (java.io.Writer w = new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(base.getPath() + "-blocks.txt.gz")), java.nio.charset.StandardCharsets.UTF_8)) {
            for (int x = -r; x <= r; x++)
                for (int z = -r; z <= r; z++) {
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
