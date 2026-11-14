import com.yourname.radaraddon.campaign.road.*;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * RD-1 offline checks: plan every scene with the real planner, build every section with the real cross-section code against the
 * scene's ground, assert the regression gates, print the metrics table, render previews, then prove each mutation breaks a gate.
 * Usage: java RoadChecks [previewDir] [--no-preview] [--mutation N]
 */
public final class RoadChecks {
    static int checks, failed;
    static final List<String> failures = new ArrayList<>();

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; failures.add(what); System.out.println("  FAIL " + what); }
    }

    public static void main(String[] args) throws Exception {
        File previewDir = null;
        boolean preview = true;
        int onlyMutation = -1;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--no-preview")) preview = false;
            else if (args[i].equals("--mutation")) onlyMutation = Integer.parseInt(args[++i]);
            else previewDir = new File(args[i]);
        }
        if (previewDir == null) previewDir = new File("docs/ai/previews/rd1-roads");
        RoadParams prod = new RoadParams();
        if (onlyMutation >= 0) {
            prod.mutation = onlyMutation;
            if (sceneMutation(onlyMutation)) runAll(prod, false, previewDir);
            else RoadZoneChecks.run(prod, true);
            System.out.println((failed == 0 ? "PASS" : "FAIL") + " checks=" + checks + " failed=" + failed + " (mutation " + onlyMutation + ")");
            System.exit(failed == 0 ? 0 : 1);
        }
        System.out.println("== production ==");
        runAll(prod, preview, previewDir);
        System.out.println("== full-size zones (RD-2) ==");
        RoadZoneChecks.run(prod, true);
        int prodChecks = checks, prodFailed = failed;
        List<String> prodFailures = new ArrayList<>(failures);
        // mutations: each must break at least one gate
        // RD-1 mutations run the scene gates; RD-2 mutations (the in-game stall's root causes) run the full-size zone gates
        int[] muts = {RoadParams.MUT_NO_GRADE, RoadParams.MUT_NO_BRIDGE_LIMIT, RoadParams.MUT_NO_REDUNDANCY, RoadParams.MUT_NO_BLOCKED,
                RoadParams.MUT_NO_SMOOTH, RoadParams.MUT_NO_REUSE, RoadParams.MUT_NO_INCREMENTAL, RoadParams.MUT_NO_APRON,
                RoadParams.MUT_SPLIT_COLUMN, RoadParams.MUT_COARSE_AS_FINE, RoadParams.MUT_FULL_GRID, RoadParams.MUT_ADMISSIBLE_H,
                RoadParams.MUT_NO_SEA_BRIDGE, RoadParams.MUT_NO_TREE, RoadParams.MUT_FLOATING_PLANTS, RoadParams.MUT_NARROW, RoadParams.MUT_LOW_DECK, RoadParams.MUT_NO_TUNNEL, RoadParams.MUT_NO_TRUSS, RoadParams.MUT_OVERHANG, RoadParams.MUT_NO_RING, RoadParams.MUT_SHORT_BATTER, RoadParams.MUT_PLAIN, RoadParams.MUT_DRESS_ON_ROADS, RoadParams.MUT_REGULAR_LINKS, RoadParams.MUT_NO_BATTERY_APRON, RoadParams.MUT_TRUST_UNLOADED, RoadParams.MUT_TALL_ANYWHERE, RoadParams.MUT_TUNNEL_GAPS, RoadParams.MUT_NARROW_TUNNEL, RoadParams.MUT_SHORT_CHANNEL_LOW, RoadParams.MUT_NO_NARROWS, RoadParams.MUT_TALL_OVERLONG, RoadParams.MUT_BUILD_UNVERIFIED, RoadParams.MUT_RETIRE_STARTED, RoadParams.MUT_FERRY_REROUTE, RoadParams.MUT_RAIL_ON_ROAD, RoadParams.MUT_SECTION_OVERLAP, RoadParams.MUT_SAMPLE_STEPS, RoadParams.MUT_NO_JUNCTION_MERGE, RoadParams.MUT_NO_SEAM_REPAIR, RoadParams.MUT_NO_TOWN_GATE, RoadParams.MUT_FILL_WALLS, RoadParams.MUT_BARE_RETAIN, RoadParams.MUT_DECK_ONE_PASS, RoadParams.MUT_NAV_FULL_ONLY, RoadParams.MUT_FERRY_GAPS_ALL, RoadParams.MUT_NO_GATE_PIN, RoadParams.MUT_WINDING_BRIDGES, RoadParams.MUT_SEA_LIMITS, RoadParams.MUT_SPLINE_PROFILE, RoadParams.MUT_SHORE_FACE, RoadParams.MUT_SHORT_BANK, RoadParams.MUT_SOFT_TIE};
        String[] names = {"no-grade", "no-bridge-limit", "no-redundancy", "no-blocked", "no-smooth", "no-reuse", "no-incremental", "no-apron",
                "split-column", "coarse-as-fine", "full-grid", "admissible-h", "no-sea-bridge", "no-tree", "floating-plants", "narrow", "low-deck", "no-tunnel", "no-truss", "overhang", "no-ring", "short-batter", "plain", "dress-on-roads", "regular-node-links", "no-battery-apron", "trust-unloaded", "tall-anywhere", "tunnel-gaps", "narrow-tunnel", "short-channel-low", "no-narrows", "tall-overlong", "build-unverified", "retire-started", "ferry-reroute", "rail-on-road", "section-overlap", "sample-steps", "no-junction-merge", "no-seam-repair", "no-town-gate", "fill-walls", "bare-retain", "deck-one-pass", "nav-full-only", "ferry-gaps-all", "no-gate-pin", "winding-bridges", "sea-limits", "spline-profile", "shore-face", "short-bank", "soft-tie"};
        int caught = 0;
        StringBuilder table = new StringBuilder();
        for (int m = 0; m < muts.length; m++) {
            checks = 0; failed = 0; failures.clear();
            RoadParams mp = new RoadParams();
            mp.mutation = muts[m];
            System.out.println("== mutation " + names[m] + " ==");
            try {
                if (sceneMutation(muts[m])) runAll(mp, false, previewDir);
                else RoadZoneChecks.run(mp, false);
            } catch (RuntimeException ex) { failed++; failures.add("exception " + ex); }
            boolean detected = failed > 0;
            if (detected) caught++;
            table.append(String.format("| %-16s | %s | %s |%n", names[m], detected ? "caught" : "MISSED", failures.isEmpty() ? "" : failures.get(0)));
        }
        System.out.println("\n== mutation table ==\n" + table);
        System.out.println("production: checks=" + prodChecks + " failed=" + prodFailed + (prodFailures.isEmpty() ? "" : " " + prodFailures));
        System.out.println("mutations caught: " + caught + "/" + muts.length);
        boolean pass = prodFailed == 0 && caught == muts.length;
        System.out.println(pass ? "PASS" : "FAIL");
        System.exit(pass ? 0 : 1);
    }

    /** RD-1 and RD-3 mutations break scene gates; RD-2 mutations (planning cost) break the full-size zone gates. */
    static boolean sceneMutation(int m) {
        return m < RoadParams.MUT_SPLIT_COLUMN || m >= RoadParams.MUT_NO_SEA_BRIDGE;
    }

    // ------------------------------------------------------------------ scenes
    static List<RoadScene> scenes() {
        List<RoadScene> out = new ArrayList<>();
        out.add(new RoadScene("plains", 1024, 11).terrain(70, 4, 180, 4)
                .vertex(0, 120, 140, RoadVertex.NODE).vertex(1, 880, 200, RoadVertex.NODE).vertex(2, 520, 860, RoadVertex.NODE).vertex(3, 160, 820, RoadVertex.DEPOT).vertex(200, 512, 40, RoadVertex.GATE));
        out.add(new RoadScene("hills", 1024, 12).terrain(80, 38, 260, 5).forest(0.0, 5)   // RD-3: grass only (deep cuts under it: floating-plants gate)
                .vertex(0, 110, 130, RoadVertex.NODE).vertex(1, 900, 180, RoadVertex.NODE).vertex(2, 560, 900, RoadVertex.NODE).vertex(3, 120, 880, RoadVertex.DEPOT).vertex(200, 980, 980, RoadVertex.GATE));
        out.add(new RoadScene("river", 1024, 13).terrain(72, 14, 220, 4).river(520, 90, 9, 4)
                .vertex(0, 120, 200, RoadVertex.NODE).vertex(1, 900, 260, RoadVertex.NODE).vertex(2, 860, 860, RoadVertex.NODE).vertex(3, 180, 800, RoadVertex.DEPOT));
        out.add(new RoadScene("canyon", 1024, 14).terrain(90, 10, 300, 4).canyon(500, 7, 26)
                .vertex(0, 140, 500, RoadVertex.NODE).vertex(1, 900, 420, RoadVertex.NODE).vertex(2, 880, 900, RoadVertex.NODE));
        RoadScene coast = new RoadScene("coast", 1024, 15).terrain(66, 30, 360, 4).sea(63);
        coast.vertex(0, 760, 90, RoadVertex.NODE).vertex(1, 860, 200, RoadVertex.NODE).vertex(2, 500, 880, RoadVertex.NODE).vertex(3, 160, 860, RoadVertex.DEPOT).vertex(4, 300, 560, RoadVertex.NODE);
        coast.sandy = true;
        out.add(coast);
        out.add(new RoadScene("forest", 1024, 16).terrain(74, 16, 240, 4).forest(0.08, 5)
                .vertex(0, 150, 150, RoadVertex.NODE).vertex(1, 870, 170, RoadVertex.NODE).vertex(2, 500, 880, RoadVertex.NODE));
        RoadScene village = new RoadScene("village", 1024, 17).terrain(70, 6, 200, 4).village(440, 420, 120, 100);
        village.vertex(0, 120, 480, RoadVertex.NODE).vertex(1, 880, 470, RoadVertex.NODE).vertex(2, 980, 520, RoadVertex.NODE);
        out.add(village);
        RoadScene base = new RoadScene("player-base", 1024, 18).terrain(72, 3, 240, 4).village(470, 470, 60, 60);
        base.area.circle(500, 500, 140);
        base.vertex(0, 120, 500, RoadVertex.NODE).vertex(1, 900, 500, RoadVertex.NODE).vertex(2, 900, 860, RoadVertex.NODE);
        out.add(base);
        // a lake wider than the bridge limit right between two nodes: the road must go round it (or, without the limit, bridge it)
        RoadScene lake = new RoadScene("lake", 1024, 20).terrain(70, 5, 220, 4);
        for (int x = 0; x < 1024; x++) for (int z = 0; z < 1024; z++) { double d = Math.hypot(x - 512, z - 512); if (d < 110) { int i = x * 1024 + z; lake.floor[i] = 60 - (int) ((110 - d) / 20); lake.water[i] = 69; } }
        lake.vertex(0, 140, 512, RoadVertex.NODE).vertex(1, 880, 512, RoadVertex.NODE).vertex(2, 512, 140, RoadVertex.NODE);
        out.add(lake);
        // an island node 200 blocks off shore: RD-3 sea bridge (with seaBridgeMaxSpan below the crossing it stays a ferry, see the island gate)
        RoadScene island = new RoadScene("island", 1024, 22).terrain(72, 6, 220, 4);
        for (int x = 0; x < 1024; x++) for (int z = 0; z < 1024; z++) { if (x > 600 && !(Math.hypot(x - 860, z - 512) < 90)) { int i = x * 1024 + z; island.floor[i] = 50; island.water[i] = 70; } }
        island.vertex(0, 140, 512, RoadVertex.NODE).vertex(1, 860, 512, RoadVertex.NODE).vertex(2, 300, 200, RoadVertex.NODE);
        out.add(island);
        // RD-3: a 30-block ridge across the whole map between two nodes: no way round, tunnelled under (portal + lined bore)
        RoadScene ridge = new RoadScene("ridge", 1024, 23).terrain(70, 2, 200, 3);
        for (int x = 0; x < 1024; x++) for (int z = 0; z < 1024; z++) { double d = (x - 512) / 45.0; ridge.floor[x * 1024 + z] += (int) Math.round(34 * Math.exp(-d * d)); ridge.water[x * 1024 + z] = ridge.floor[x * 1024 + z]; }
        ridge.vertex(0, 150, 500, RoadVertex.NODE).vertex(1, 880, 520, RoadVertex.NODE);
        out.add(ridge);
        // RD-3: a 420-block strait across the whole map: a steel truss sea bridge (300..800), at most trussPerZone per zone
        RoadScene strait = new RoadScene("strait", 1024, 24).terrain(70, 3, 200, 3);
        for (int x = 300; x < 720; x++) for (int z = 0; z < 1024; z++) { int i = x * 1024 + z; strait.floor[i] = 45; strait.water[i] = 63; }
        strait.vertex(0, 150, 500, RoadVertex.NODE).vertex(1, 880, 520, RoadVertex.NODE);
        out.add(strait);
        // RD-3: a 300-block bay 1700 deep between two nodes 800 apart (detour about 5x): the road follows the coast round it (no ferry, no sea bridge)
        RoadScene bay = new RoadScene("bay", 2048, 25).terrain(70, 3, 200, 3);
        for (int x = 700; x < 1000; x++) for (int z = 0; z < 1700; z++) { int i = x * 2048 + z; bay.floor[i] = 50; bay.water[i] = 63; }
        bay.vertex(0, 450, 200, RoadVertex.NODE).vertex(1, 1250, 200, RoadVertex.NODE);
        out.add(bay);
        RoadScene ring = new RoadScene("ring", 1024, 19).terrain(70, 5, 200, 4);
        for (int i = 0; i < 6; i++) ring.vertex(i, 512 + (int) (380 * Math.cos(i * Math.PI / 3)), 512 + (int) (380 * Math.sin(i * Math.PI / 3)), RoadVertex.NODE);
        out.add(ring);
        return out;
    }

    static RoadGraph plan(RoadScene s, RoadParams p, RoadGraph previous) {
        RoadPlanner planner = new RoadPlanner(s.vertices, previous, s, p);
        int slices = 0;
        while (!planner.step(2_000_000L)) slices++;   // 2 ms slices, as the in-game server-thread fallback would run
        RoadGraph g = planner.result();
        if (!planner.log().isEmpty()) System.out.print("  log: " + planner.log().replace("\n", "; ") + "\n");
        return g;
    }

    // ------------------------------------------------------------------ construction simulation
    static final class Build {
        int ops, sections, blockedSections, maxSectionOps, clear, fill, surface, deck, pier, rail, wall, keepHits, aboveMax, orderViolations, uncovered;
        // RD-3
        int post, lantern, stair, slab, verge, batter, treesLeft, floating, treeColumns, lining, portal, light, chord, web, girder;
        String floatingAt = "";
        int unstable, overhang, steps;
        // RD-3 round 6 (screenshot: a cut widened one layer, banks left as walls and pillars): cut columns opened to the sky, their
        // edge columns, walls > 3 high at the cut's edge (worst), lone pillars (≥ 3 over their open neighbours: a 2:1 terrace step is 2) left inside the cut, earth hanging over any cut column
        int cutCols, edgeCols, sheer, worstWall, pillars, sideOverhang;
        // RD-10: a road's raised column standing 2 and more over unbuilt ground beside it with no railing on top; retaining walls with
        // no railing on top; the bank's faces (topsoil laid above the natural ground beside the road)
        int openFill, bareRetain, bankFaces;
        String openFillAt = "", bareRetainAt = "";
        // RD-3 round 9 dressing counts and dressing ops found on the 9-wide road
        int town, wild, topsoil, vergePlant, lamp, sign, nav, beacon, bench, retain, sandbag, booth, flag, onRoad, onAnyRoad;
        String onRoadAt = "", onAnyRoadAt = "";
        String pillarAt = "", wallAt = "";
        final List<int[]> blockedAt = new ArrayList<>();
        final RoadMask pavement = new RoadMask();
        /** RD-10: deck columns laid; holes in them (a column no road laid, deck on all four sides) and notches (deck on three sides:
         *  the outer row of a truss side or a rail line steps one column in; reported, not gated) */
        final java.util.Set<Long> deckCols = new java.util.HashSet<>();
        int deckHoles, deckNotches;
        String deckHoleAt = "";
        /** RD-7: the sections laid one after the other as the builder does (a later op wins), step slabs audited on the result */
        final RoadReplay replay = new RoadReplay();
    }

    static long key3(int x, int y, int z) {
        return ((long) (x & 0x3ffffff) << 38) | ((long) (z & 0x3ffffff) << 12) | (y & 0xfff);
    }

    static Build build(RoadScene s, RoadGraph g, RoadParams p) {
        Build b = new Build();
        java.util.Set<Long> cleared = new java.util.HashSet<>(), removed = new java.util.HashSet<>(), blocked = new java.util.HashSet<>(), lined = new java.util.HashSet<>(), built = new java.util.HashSet<>();
        Map<Long, int[]> cut = new HashMap<>(); // column -> {lowest, highest} natural block removed
        Map<Long, Integer> bodyTop = new HashMap<>(), retainTop = new HashMap<>();   // RD-10: the road's earthworks' top per column, a retaining wall's
        java.util.Set<Long> rails = new java.util.HashSet<>();
        Map<Long, Integer> raisedBy = new HashMap<>();                       // RD-10: the edge whose earthworks topped a column
        Map<Long, java.util.Set<Integer>> cutBy = new HashMap<>();           // and the edges that dug into one
        // round 10: dressing sees every road of the network (as CampaignRoadBuilder does); what it places is checked afterwards against
        // the road body actually laid by all edges: pavement, shoulders, decks, and the two blocks of headroom over them
        RoadGroundProbe roads = RoadGroundProbe.withRoads(s, g.hardMask(p));
        Map<Long, java.util.Set<Integer>> bodyY = new HashMap<>();
        List<int[]> dressing = new ArrayList<>();
        // RD-8: the builder marks each section done once laid (or stopped); a junction column is left to another road only when that
        // road's section is done. Marked here as the sections are laid, the edges' own progress restored afterwards.
        Map<RoadEdge, long[]> progress = new java.util.IdentityHashMap<>();
        for (RoadEdge e : g.edges) progress.put(e, e.done);
        for (RoadEdge e : g.edges) if (e.usable()) e.done = new long[0];
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            int sections = line.sections(RoadSection.SECTION);
            for (int sec = 0; sec < sections; sec++) {
                List<int[]> ops = new ArrayList<>();
                boolean ok = RoadSection.ops(line, sec, p, RoadGroundProbe.forEdge(s, g, e.id, p), e.id * 977L, (x, y, z, kind, lateral) -> ops.add(new int[]{x, y, z, kind, lateral}));
                b.sections++;
                if (sec >> 6 >= e.done.length) e.done = java.util.Arrays.copyOf(e.done, (sec >> 6) + 1);
                e.done[sec >> 6] |= 1L << (sec & 63);
                if (!ok) { b.blockedSections++; blocked.add(e.id * 100_000L + sec); b.blockedAt.add(new int[]{line.x[sec * RoadSection.SECTION], line.z[sec * RoadSection.SECTION]}); continue; }
                b.ops += ops.size();
                b.maxSectionOps = Math.max(b.maxSectionOps, ops.size());
                Map<Long, Integer> lastYPerColumn = new HashMap<>();
                for (int[] o : ops) {
                    b.replay.op(e.id, sec, o[0], o[1], o[2], o[3], o[4], o[4] > p.halfWidth + p.shoulders() && s.tree(o[0], o[1], o[2]));
                    if (s.classify(o[0], o[1], o[2]) == RoadGroundProbe.KEEP) b.keepHits++;
                    if (o[1] > s.maxY() || o[1] < s.minY()) b.aboveMax++;
                    switch (o[3]) {
                        case RoadKind.OP_CLEAR -> b.clear++;
                        case RoadKind.OP_FILL -> b.fill++;
                        case RoadKind.OP_SURFACE, RoadKind.OP_SURFACE_EDGE -> { b.surface++; b.pavement.set(o[0], o[2]); }
                        case RoadKind.OP_DECK -> { b.deck++; b.pavement.set(o[0], o[2]); b.deckCols.add(RoadScene.key(o[0], o[2])); }
                        case RoadKind.OP_PIER -> b.pier++;
                        case RoadKind.OP_RAIL -> b.rail++;
                        case RoadKind.OP_WALL -> b.wall++;
                        case RoadKind.OP_POST -> b.post++;
                        case RoadKind.OP_LANTERN -> b.lantern++;
                        case RoadKind.OP_SLAB_TOP -> b.slab++;
                        case RoadKind.OP_LINING -> b.lining++;
                        case RoadKind.OP_PORTAL, RoadKind.OP_PORTAL_TRIM -> b.portal++;
                        case RoadKind.OP_LIGHT -> b.light++;
                        case RoadKind.OP_TRUSS_CHORD -> b.chord++;
                        case RoadKind.OP_TRUSS_WEB -> b.web++;
                        case RoadKind.OP_GIRDER -> b.girder++;
                        case RoadKind.OP_STEP_SLAB -> b.steps++;
                        case RoadKind.OP_SURFACE_TOWN -> { b.town++; b.surface++; b.pavement.set(o[0], o[2]); }
                        case RoadKind.OP_SURFACE_WILD -> { b.wild++; b.surface++; b.pavement.set(o[0], o[2]); }
                        case RoadKind.OP_TOPSOIL -> b.topsoil++;
                        case RoadKind.OP_VERGE_PLANT -> b.vergePlant++;
                        case RoadKind.OP_LAMP_POST -> b.lamp++;
                        case RoadKind.OP_NAV_LIGHT -> b.nav++;
                        case RoadKind.OP_BEACON -> b.beacon++;
                        case RoadKind.OP_RETAIN -> b.retain++;
                        case RoadKind.OP_SANDBAG -> b.sandbag++;
                        case RoadKind.OP_BOOTH -> b.booth++;
                        case RoadKind.OP_FLAG -> b.flag++;
                        default -> {
                            if (o[3] >= RoadKind.OP_STAIR_TOP && o[3] < RoadKind.OP_STAIR_TOP + 4) b.stair++;
                            if (o[3] >= RoadKind.OP_SIGN && o[3] < RoadKind.OP_SIGN + 4) b.sign++;
                            if (o[3] >= RoadKind.OP_BENCH && o[3] < RoadKind.OP_BENCH + 4) b.bench++;
                        }
                    }
                    if (o[3] >= RoadKind.OP_LAMP_POST && o[3] != RoadKind.OP_NAV_LIGHT && o[3] != RoadKind.OP_RETAIN && o[4] <= p.halfWidth + p.shoulders()) { if (b.onRoad++ == 0) b.onRoadAt = o[0] + "," + o[1] + "," + o[2] + " " + RoadKind.OP_NAMES[o[3]] + " lateral " + o[4]; }
                    if (RoadKind.pavement(o[3]) || o[3] == RoadKind.OP_SHOULDER || o[3] == RoadKind.OP_DECK) bodyY.computeIfAbsent(RoadScene.key(o[0], o[2]), k -> new java.util.HashSet<>()).add(o[1]);
                    if (o[3] >= RoadKind.OP_LAMP_POST && o[3] != RoadKind.OP_NAV_LIGHT && o[3] != RoadKind.OP_RETAIN) dressing.add(o);
                    cleared.add(key3(o[0], o[1], o[2]));
                    if (o[3] == RoadKind.OP_CLEAR) removed.add(key3(o[0], o[1], o[2]));
                    if (o[3] == RoadKind.OP_CLEAR && s.classify(o[0], o[1], o[2]) == RoadGroundProbe.NATURAL)
                        cutBy.computeIfAbsent(RoadScene.key(o[0], o[2]), k -> new java.util.HashSet<>()).add(e.id);
                    if (o[3] == RoadKind.OP_CLEAR && s.classify(o[0], o[1], o[2]) == RoadGroundProbe.NATURAL)
                        cut.merge(RoadScene.key(o[0], o[2]), new int[]{o[1], o[1]}, (a, c) -> new int[]{Math.min(a[0], c[0]), Math.max(a[1], c[1])});
                    if (o[3] != RoadKind.OP_CLEAR && o[3] != RoadKind.OP_TOPSOIL && o[3] != RoadKind.OP_VERGE_PLANT) built.add(RoadScene.key(o[0], o[2]));
                    if (o[3] == RoadKind.OP_LINING || o[3] == RoadKind.OP_PORTAL || o[3] == RoadKind.OP_PORTAL_TRIM) lined.add(RoadScene.key(o[0], o[2]));
                    switch (o[3]) {                                        // RD-10
                        case RoadKind.OP_FILL, RoadKind.OP_SHOULDER, RoadKind.OP_WALL, RoadKind.OP_TOPSOIL, RoadKind.OP_DRAIN, RoadKind.OP_SURFACE, RoadKind.OP_SURFACE_EDGE,
                             RoadKind.OP_SURFACE_TOWN, RoadKind.OP_SURFACE_WILD -> {
                            Integer was = bodyTop.get(RoadScene.key(o[0], o[2]));
                            if (was == null || o[1] >= was) { bodyTop.put(RoadScene.key(o[0], o[2]), o[1]); raisedBy.put(RoadScene.key(o[0], o[2]), e.id); }
                        }
                        case RoadKind.OP_RETAIN -> retainTop.merge(RoadScene.key(o[0], o[2]), o[1], Math::max);
                        case RoadKind.OP_RAIL -> rails.add(key3(o[0], o[1], o[2]));
                        default -> {}
                    }
                    if (o[3] == RoadKind.OP_TOPSOIL && o[4] > p.halfWidth + p.shoulders() && o[1] >= s.floor(o[0], o[2])) b.bankFaces++;
                    int hardG = p.halfWidth + p.shoulders();
                    if (o[4] == p.halfWidth + 2 && (o[3] == RoadKind.OP_SHOULDER || o[3] == RoadKind.OP_DRAIN || o[3] == RoadKind.OP_WALL)) b.verge++;
                    if (o[3] == RoadKind.OP_CLEAR && o[4] > hardG && s.classify(o[0], o[1], o[2]) == RoadGroundProbe.NATURAL) b.batter++;
                    // within a column, fill (below) must come before the pavement
                    long col = RoadScene.key(o[0], o[2]);
                    if (RoadKind.pavement(o[3]) || o[3] == RoadKind.OP_DECK) lastYPerColumn.put(col, 1);
                    else if (o[3] == RoadKind.OP_FILL && lastYPerColumn.containsKey(col)) b.orderViolations++;
                }
            }
            // every built centerline sample must have pavement under it
            for (int i = 0; i < line.n; i++)
                if (RoadKind.built(line.kind[i]) && !b.pavement.test(line.x[i], line.z[i])) {
                    int sec = i / RoadSection.SECTION;
                    List<int[]> probe = new ArrayList<>();
                    if (RoadSection.ops(line, sec, p, roads, e.id * 977L, (x, y, z, kind, lateral) -> probe.add(new int[]{x})) ) b.uncovered++;
                }
        }
        for (Map.Entry<RoadEdge, long[]> en : progress.entrySet()) en.getKey().done = en.getValue();
        b.replay.finish(g, p, blocked);
        // RD-10: holes in a deck — a column no road laid, all four 4-neighbours deck (the outer side of a tight bend, inside the
        // drivable deck); three of four is a notch in the outer row (truss side / rail line), counted apart
        {
            java.util.Set<Long> seen = new java.util.HashSet<>();
            int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (long k : b.deckCols) {
                int dx0 = (int) (k >> 32), dz0 = (int) k;
                for (int[] d : nb) {
                    int hx = dx0 + d[0], hz = dz0 + d[1];
                    long hk = RoadScene.key(hx, hz);
                    if (b.pavement.test(hx, hz) || !seen.add(hk)) continue;
                    int around = 0;
                    for (int[] e2 : nb) if (b.deckCols.contains(RoadScene.key(hx + e2[0], hz + e2[1]))) around++;
                    if (around == 4 && b.deckHoles++ == 0) b.deckHoleAt = hx + "," + hz;
                    else if (around == 3) b.deckNotches++;
                }
            }
        }
        // round 10: no dressing block on the surface or in the two blocks over the body of any road (another edge's lane included)
        for (int[] o : dressing) {
            java.util.Set<Integer> ys = bodyY.get(RoadScene.key(o[0], o[2]));
            if (ys == null) continue;
            for (int sy : ys)
                if (o[1] >= sy && o[1] <= sy + 2) { if (b.onAnyRoad++ == 0) b.onAnyRoadAt = o[0] + "," + o[1] + "," + o[2] + " " + RoadKind.OP_NAMES[o[3]]; break; }
        }
        // RD-3 audit: no natural tree block left in the felling corridor of a built ground section; nothing standing on ground the
        // road removed (a block replaced by road masonry still holds what stands on it)
        int reach = p.halfWidth + p.shoulders() + p.treeReach;
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int i = 0; i < line.n; i++) {
                if (!RoadKind.built(line.kind[i]) || RoadKind.elevated(line.kind[i]) || blocked.contains(e.id * 100_000L + i / RoadSection.SECTION)) continue;
                double nx = -line.dz[i], nz = line.dx[i];
                // centerline of an open cut: nothing natural left hanging over the road (tunnels are lined, excluded)
                int cx0 = line.x[i], cz0 = line.z[i], f0 = s.floor(cx0, cz0);
                if (!lined.contains(RoadScene.key(cx0, cz0)) && removed.contains(key3(cx0, line.y[i], cz0)))
                    for (int yy = line.y[i] + p.clearance; yy < f0; yy++) if (s.classify(cx0, yy, cz0) == RoadGroundProbe.NATURAL && !removed.contains(key3(cx0, yy, cz0))) { b.overhang++; break; }
                for (int l = -reach; l <= reach; l++) {
                    int x = (int) Math.round(line.x[i] + nx * l), z = (int) Math.round(line.z[i] + nz * l);
                    if (!seen.add(RoadScene.key(x, z)) || x < 0 || z < 0 || x >= s.size || z >= s.size) continue;
                    int f = s.floor(x, z);
                    Integer t = s.trees.get(RoadScene.key(x, z));
                    if (t != null && !s.keep.contains(RoadScene.key(x, z))) {
                        b.treeColumns++;
                        for (int y = f; y < f + t && y <= Math.max(f, line.y[i]) + p.treeHeight; y++) if (s.tree(x, y, z) && !cleared.contains(key3(x, y, z))) { b.treesLeft++; break; }
                    }
                    for (int y = Math.max(0, f - 8); y < f; y++) if (removed.contains(key3(x, y, z)) && !cleared.contains(key3(x, y + 1, z)) && s.falls(x, y + 1, z)) b.unstable++;
                    if (removed.contains(key3(x, f - 1, z)) && s.classify(x, f, z) == RoadGroundProbe.PLANT && !cleared.contains(key3(x, f, z))) { if (b.floating++ == 0) b.floatingAt = x + "," + f + "," + z + " road y " + line.y[i] + " kind " + RoadKind.name(line.kind[i]) + " lateral " + l; }
                }
            }
        }
        // the cut's end face toward an unbuilt node apron and a tunnel's headwall are walls by design: excluded from the wall count
        java.util.Set<Long> exempt = new java.util.HashSet<>();
        int ar = p.halfWidth + p.shoulders() + p.cutWiden + p.batterCols() + 2;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int i = 0; i < line.n; i += 2) if (line.kind[i] == RoadKind.APRON)
                for (int dx = -ar; dx <= ar; dx++) for (int dz = -ar; dz <= ar; dz++) exempt.add(RoadScene.key(line.x[i] + dx, line.z[i] + dz));
        }
        for (long c : lined) { int lx = (int) (c >> 32), lz = (int) c; for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) exempt.add(RoadScene.key(lx + dx, lz + dz)); }
        // RD-3 round 6 cut-shape audit over every column the road dug into (tunnel bores excluded): a column is open when the dig
        // reached its top; its ground level is then the lowest removed block, otherwise the natural floor
        for (Map.Entry<Long, int[]> en : cut.entrySet()) {
            long col = en.getKey();
            if (lined.contains(col)) continue;
            int x = (int) (col >> 32), z = (int) col, f = s.floor(x, z), lo = en.getValue()[0], hi = en.getValue()[1];
            if (hi < f - 1 && !cleared.contains(key3(x, hi + 1, z))) { b.sideOverhang++; continue; }
            if (hi < f - 1) continue; // capped by road masonry
            b.cutCols++;
            int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            boolean edge = false;
            for (int[] d : nb) {
                long nc = RoadScene.key(x + d[0], z + d[1]);
                if (x + d[0] < 0 || z + d[1] < 0 || x + d[0] >= s.size || z + d[1] >= s.size || lined.contains(nc) || built.contains(nc)) continue;
                int[] r = cut.get(nc);
                if (r != null && r[1] >= s.floor(x + d[0], z + d[1]) - 1) continue;
                // a neighbour still standing at its natural height: wall height over this column's new ground, and is it a lone pillar?
                edge = true;
                int nf = s.floor(x + d[0], z + d[1]), wall = nf - lo;
                if (wall > 3 && !exempt.contains(nc)) { b.sheer++; if (wall > b.worstWall) { b.worstWall = wall; b.wallAt = (x + d[0]) + "," + (z + d[1]) + " wall " + wall; } }
                int open = 0, top = Integer.MIN_VALUE;
                for (int[] e2 : nb) {
                    int[] r2 = cut.get(RoadScene.key(x + d[0] + e2[0], z + d[1] + e2[1]));
                    long c2 = RoadScene.key(x + d[0] + e2[0], z + d[1] + e2[1]);
                    if ((r2 != null && r2[1] >= s.floor(x + d[0] + e2[0], z + d[1] + e2[1]) - 1) || built.contains(c2)) { open++; top = Math.max(top, r2 != null ? r2[0] : s.floor(x + d[0] + e2[0], z + d[1] + e2[1])); }
                }
                if (open >= 3 && nf - top >= 3 && r == null && !exempt.contains(nc)) { if (b.pillars++ == 0) b.pillarAt = (x + d[0]) + "," + (z + d[1]) + " height " + (nf - top); }
            }
            if (edge) b.edgeCols++;
        }
        // RD-10 (user 11-05 "首都的技术和思想得运用在路和铁路上 比如说主动修改地形"): no sheer fill face beside a road: a column the road
        // raised over its natural ground (top at or above the old surface) has no unbuilt neighbour 2 and more lower, unless railed on
        // top; aprons, tunnel mouths and the ends of sections the builder could not lay are left out, as for the cut walls
        java.util.Set<Long> nearBlocked = new java.util.HashSet<>();
        // a bridge's or viaduct's ends are its abutments (RD-3): the bank's end there faces the opening under the first span
        int abut = p.halfWidth + 3 + RoadSection.BANK_REACH;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int i = 1; i < line.n; i++)
                if (RoadKind.elevated(line.kind[i]) != RoadKind.elevated(line.kind[i - 1]))
                    for (int dx = -abut; dx <= abut; dx++) for (int dz = -abut; dz <= abut; dz++) nearBlocked.add(RoadScene.key(line.x[i] + dx, line.z[i] + dz));
        }
        for (int[] q : b.blockedAt) for (int dx = -RoadSection.SECTION - ar; dx <= RoadSection.SECTION + ar; dx++) for (int dz = -RoadSection.SECTION - ar; dz <= RoadSection.SECTION + ar; dz++) nearBlocked.add(RoadScene.key(q[0] + dx, q[1] + dz));
        for (Map.Entry<Long, Integer> en : bodyTop.entrySet()) {
            long col = en.getKey();
            int x = (int) (col >> 32), z = (int) col, top = en.getValue();
            if (top < s.floor(x, z) || lined.contains(col)) continue;            // not raised over the ground
            if (rails.contains(key3(x, top + 1, z))) continue;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = x + d[0], nz = z + d[1];
                long nc = RoadScene.key(nx, nz);
                if (nx < 0 || nz < 0 || nx >= s.size || nz >= s.size || built.contains(nc) || lined.contains(nc) || exempt.contains(nc) || nearBlocked.contains(nc)) continue;
                int[] r = cut.get(nc);
                int ground = Math.max(s.floor(nx, nz), s.surface(nx, nz)) - 1;   // beside water the face is seen from its surface up (11-12 real shores)
                if (r != null && r[1] >= ground) {
                    java.util.Set<Integer> by = cutBy.get(nc);              // dug by another road: a junction's seam (RD-8), not this road's fill
                    if (by != null && !by.contains(raisedBy.get(col))) continue;
                    ground = r[0] - 1;
                }
                Integer laid = bodyTop.get(nc);                            // a bank's foot: topsoil laid on the ground
                if (laid != null) ground = Math.max(ground, laid);
                // by water a drop of 2 is a quay's edge (the builder walls and rails one of 3, RoadSection); on land the bank covers 2
                if (top - ground >= (s.surface(nx, nz) > s.floor(nx, nz) ? 3 : 2)) { if (b.openFill++ == 0) b.openFillAt = x + "," + top + "," + z + " over " + nx + "," + ground + "," + nz; break; }
            }
        }
        for (Map.Entry<Long, Integer> en : retainTop.entrySet()) {
            int x = (int) (en.getKey() >> 32), z = (int) (long) en.getKey(), top = en.getValue();
            if (!rails.contains(key3(x, top + 1, z))) { if (b.bareRetain++ == 0) b.bareRetainAt = x + "," + top + "," + z; }
        }
        return b;
    }

    /** RD-3: largest height difference between two edges' samples on the same 8-block cell (a bridge over a tunnel shows as tens). */
    static int sharedHeightGap(RoadGraph g, RoadParams p) {
        Map<Long, int[]> seen = new HashMap<>();
        int worst = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable() || e.py == null) continue;
            for (int i = 0; i < e.px.length; i++) {
                if (!RoadKind.built(e.kind[i])) continue;
                long k = RoadScene.key(Math.floorDiv(e.px[i], p.cell), Math.floorDiv(e.pz[i], p.cell));
                int[] o = seen.get(k);
                if (o == null) seen.put(k, new int[]{e.id, e.py[i]});
                else if (o[0] != e.id) worst = Math.max(worst, Math.abs(o[1] - e.py[i]));
            }
        }
        return worst;
    }

    static double headingKinks(RoadGraph g, RoadParams p) {
        int kinks = 0, n = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int i = 4; i + 4 < line.n; i++) {
                double a0 = Math.atan2(line.z[i] - line.z[i - 4], line.x[i] - line.x[i - 4]), a1 = Math.atan2(line.z[i + 4] - line.z[i], line.x[i + 4] - line.x[i]);
                double d = Math.abs(Math.atan2(Math.sin(a1 - a0), Math.cos(a1 - a0)));
                n++;
                if (d > Math.toRadians(30)) kinks++;
            }
        }
        return n == 0 ? 0 : kinks / (double) n;
    }

    static boolean entersCircle(RoadScene s, RoadGraph g, RoadParams p) {
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int i = 0; i < line.n; i++) for (double[] c : s.area.circles) if (Math.hypot(line.x[i] - c[0], line.z[i] - c[1]) < c[2] - 1) return true;
        }
        return false;
    }

    static double waypointGrade(RoadGraph g) {
        double worst = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            for (int i = 1; i < e.px.length; i++) worst = Math.max(worst, Math.abs(e.py[i] - e.py[i - 1]) / Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]));
        }
        return worst;
    }

    static String apronWhere = "";

    static int minOpDistanceToVertex(RoadScene s, RoadGraph g, RoadParams p) {
        int[] best = {Integer.MAX_VALUE};
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int sec = 0; sec < line.sections(RoadSection.SECTION); sec++)
                RoadSection.ops(line, sec, p, s, 1, (x, y, z, kind, lateral) -> {
                    for (RoadVertex v : s.vertices) { int d = (int) Math.hypot(x - v.x, z - v.z); if (d < best[0]) { best[0] = d; apronWhere = e + " op(" + x + "," + y + "," + z + " " + RoadKind.OP_NAMES[kind] + " lat" + lateral + ") near " + v; } }
                });
        }
        return best[0];
    }

    // ------------------------------------------------------------------ the run
    /**
     * RD-3 round 11 (screenshot: tunnel portals standing in a flat forest): lamps ask for tunnel cover up to portalLamps samples
     * ahead, in chunks the game has not loaded, where its floor() answers the build height. The builder keeps the line (and its
     * cover cache); when it later builds a section in that ground, now loaded and flat, nothing may be bored.
     */
    static void unloadedTunnels(RoadParams p) {
        int n = 640, edge = 320;
        RoadLine line = new RoadLine();
        line.n = n; line.x = new int[n]; line.z = new int[n]; line.y = new int[n]; line.kind = new byte[n]; line.dx = new float[n]; line.dz = new float[n];
        for (int i = 0; i < n; i++) { line.x[i] = i; line.y[i] = 65; line.kind[i] = RoadKind.GROUND; line.dx[i] = 1; }
        line.first = 0; line.last = n - 1;
        boolean[] all = {false};
        RoadGroundProbe g = new RoadGroundProbe() {
            public boolean loaded(int x, int z) { return all[0] || x < edge; }
            public int floor(int x, int z) { return loaded(x, z) ? 65 : 320; }       // as CampaignRoadGround: build height when unloaded
            public int classify(int x, int y, int z) { return !loaded(x, z) ? KEEP : y < 65 ? NATURAL : AIR; }
            public int minY() { return 0; }
            public int maxY() { return 319; }
        };
        int[] bored = {0};
        for (int sec = edge / RoadSection.SECTION - 3; sec < edge / RoadSection.SECTION; sec++)   // loaded ground, lamps look ahead
            RoadSection.ops(line, sec, p, g, 1, (x, y, z, kind, lateral) -> { });
        all[0] = true;                                                                              // the chunks load, flat ground
        for (int sec = edge / RoadSection.SECTION; sec < (edge + 64) / RoadSection.SECTION; sec++)
            RoadSection.ops(line, sec, p, g, 1, (x, y, z, kind, lateral) -> {
                if (kind == RoadKind.OP_PORTAL || kind == RoadKind.OP_PORTAL_TRIM || kind == RoadKind.OP_LINING) bored[0]++;
            });
        check(bored[0] == 0, "RD-3 no tunnel bored in flat ground from cover read while its chunks were unloaded (" + bored[0] + " lining/portal ops)");
    }

    /**
     * RD-3 round 11 (log 10-31: each detour re-planned the zone from scratch and built roads went back to terrain): a detour retires
     * only the edges that pass an obstacle and plans with the rest as the previous graph (CampaignRoads.detour). The other edges between
     * vertices must come back as they were built (same id, same centerline) and the network stays connected.
     */
    static void detourReplan(RoadParams p) {
        RoadScene s = scenes().get(0);
        RoadGraph g = plan(s, p, null);
        RoadGraph previous = g.copy();
        RoadEdge victim = null;
        for (RoadEdge e : previous.edges) if (e.usable() && e.a != e.b) { victim = e; break; }
        if (victim == null) { check(false, "detour: no edge to retire in " + s.name); return; }
        victim.state = RoadEdge.RETIRED;
        RoadGraph again = plan(s, p, previous);
        int kept = 0, others = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable() || e.id == victim.id || e.a == e.b) continue;   // node branches are derived again by every plan (short, same ground)
            others++;
            RoadEdge f = again.edge(e.id);
            if (f != null && f.usable() && java.util.Arrays.equals(f.px, e.px) && java.util.Arrays.equals(f.pz, e.pz) && java.util.Arrays.equals(f.py, e.py)) kept++;
        }
        check(kept == others, "RD-3 detour: edges that pass no obstacle are kept as built (" + kept + "/" + others + ")");
        check(RoadMetrics.of(again, p).components == RoadMetrics.of(g, p).components, "RD-3 detour: the network stays connected after re-planning the retired edge");
    }

    /** Highest deck over water (blocks above the surface) on any usable edge. */
    static int wetLift(RoadScene s, RoadGraph g, RoadParams p) {
        int best = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            for (int i = 0; i < e.px.length; i++)
                if (s.surface(e.px[i], e.pz[i]) > s.floor(e.px[i], e.pz[i]) + p.shallowFill) best = Math.max(best, e.py[i] - s.surface(e.px[i], e.pz[i]));
        }
        return best;
    }

    /**
     * RD-3 round 13 (user: "the railway bridge was to stand at least 60 above the sea, this one lies on it"): a strait whose nodes
     * leave room for both ramps but only a channel shorter than grandSpan between them keeps the deck navClearance up over it (round
     * 12 crossed it low), and the road still reaches both nodes on the ground.
     */
    static void narrows(RoadParams p) {
        RoadScene s = new RoadScene("narrows", 1024, 24).terrain(70, 3, 200, 3);
        for (int x = 300; x < 720; x++) for (int z = 0; z < 1024; z++) { int i = x * 1024 + z; s.floor[i] = 45; s.water[i] = 63; }
        s.vertex(0, 200, 500, RoadVertex.NODE).vertex(1, 830, 520, RoadVertex.NODE);
        RoadGraph g = plan(s, p, null);
        int worstEnd = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable() || e.a == e.b) continue;
            for (int k : new int[]{0, e.px.length - 1}) worstEnd = Math.max(worstEnd, e.py[k] - s.surface(e.px[k], e.pz[k]));
        }
        int channel = channel(s, g, p);
        check(channel > 0 && worstEnd <= 6 && waypointGrade(g) <= p.maxGrade + 1e-9, "RD-3 round 13 narrows: a short channel (" + channel + " blocks, under " + p.grandSpan + ") stays " + p.navClearance + " up, nodes on the ground (worst " + worstEnd + " above)");
    }

    /**
     * RD-4 (user 11-02: "run it virtually on the real data, change the route if it does not get through, build only when it does,
     * then never change it"): a house the planner cannot see (only the ground probe knows it) stands on the planned route. The
     * virtual run stops at it before a block is built; the edge is planned again round it and the new route passes everywhere. A
     * started edge then survives a planner upgrade (every unstarted edge retired and planned again) with its geometry unchanged.
     */
    static void verifyFreeze(RoadParams p) {
        RoadScene s = new RoadScene("verify", 1024, 27).terrain(70, 4, 220, 4);
        s.vertex(0, 150, 500, RoadVertex.NODE).vertex(1, 880, 520, RoadVertex.NODE).vertex(2, 520, 880, RoadVertex.NODE);
        RoadGraph g = plan(s, p, null);
        RoadEdge first = null;
        for (RoadEdge e : g.edges) if (e.usable() && e.px.length > 40 && (first == null || e.id < first.id)) first = e;
        if (first == null) { check(false, "RD-4 verify: a planned edge"); return; }
        int hx = first.px[first.px.length / 2], hz = first.pz[first.px.length / 2];
        RoadGroundProbe house = new RoadGroundProbe() {                           // a player's house the planner never saw
            public int floor(int x, int z) { return s.floor(x, z); }
            public int classify(int x, int y, int z) { return Math.hypot(x - hx, z - hz) <= 6 && y >= s.floor(x, z) && y < s.floor(x, z) + 6 ? KEEP : s.classify(x, y, z); }
            public boolean tree(int x, int y, int z) { return s.tree(x, y, z); }
            public boolean falls(int x, int y, int z) { return s.falls(x, y, z); }
            public int minY() { return s.minY(); }
            public int maxY() { return s.maxY(); }
        };
        RoadVerifier v = new RoadVerifier(p, 1);
        int[] r = runVerifier(v, g, house);
        Set<Integer> failed = v.failedIds();
        check(r[1] > 0 && failed.contains(first.id), "RD-4 the virtual run stops at a house the planner could not see (blocked " + r[1] + ", verified " + r[0] + ", failed " + failed + ")");
        s.area.circle(v.keepX, v.keepZ, 40);                                      // CampaignRoads.obstacle: a no-go circle round it
        RoadGraph previous = g.copy();
        RoadVerifier.retireUnstarted(previous, failed, p);
        RoadGraph g2 = plan(s, p, previous);
        v.reset(g2);
        int[] r2 = runVerifier(v, g2, house);
        int usable = 0, passed = 0;
        for (RoadEdge e : g2.edges) if (e.usable()) { usable++; if (v.verified(e)) passed++; }
        check(r2[1] == 0 && passed == usable && RoadMetrics.of(g2, p).components == 1, "RD-4 planned again round the house, every edge passes the virtual run (verified " + passed + "/" + usable + ", blocked " + r2[1] + ")");
        // freeze: start one edge, then a planner upgrade re-plans every unstarted edge
        RoadEdge built = null;
        for (RoadEdge e : g2.edges) if (e.usable() && (built == null || e.id < built.id)) built = e;
        built.done = new long[]{1L};
        int[] bx = built.px.clone(), bz = built.pz.clone(), by = built.py.clone();
        RoadGraph upgrade = g2.copy();
        RoadVerifier.retireUnstarted(upgrade, null, p);
        RoadGraph g3 = plan(s, p, upgrade);
        RoadEdge after = g3.edge(built.id);
        boolean same = after != null && after.usable() && java.util.Arrays.equals(after.px, bx) && java.util.Arrays.equals(after.pz, bz) && java.util.Arrays.equals(after.py, by);
        v.reset(g3);
        check(same && v.allowed(after), "RD-4 a started edge keeps its route and heights through a re-plan and stays buildable (same " + same + ")");
    }

    /**
     * CITY-2: a city is a road vertex whose fixed footprint is its disc: the road to it stops at the city edge (the vertex apron
     * grows to the disc, where the city's main street takes over) and every other road goes round the disc.
     */
    static void cityVertex(RoadParams p) {
        int cx = 520, cz = 300, r = 94;
        RoadScene s = new RoadScene("city", 1024, 28).terrain(70, 4, 220, 4);
        s.vertex(0, 150, 500, RoadVertex.NODE).vertex(1, 880, 520, RoadVertex.NODE).vertex(2, 520, 880, RoadVertex.NODE).vertex(9000, cx, cz, RoadVertex.CITY);
        s.area.nodeObstacles.add(new double[]{cx, cz, r});
        RoadGraph g = plan(s, p, null);
        int toCity = 0;
        double inside = Double.MAX_VALUE, through = Double.MAX_VALUE;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            boolean city = e.a == 9000 || e.b == 9000;
            if (city) toCity++;
            for (int i = 0; i < e.px.length; i++) {
                double d = Math.hypot(e.px[i] - cx, e.pz[i] - cz);
                if (city && RoadKind.built(e.kind[i]) && e.kind[i] != RoadKind.APRON) inside = Math.min(inside, d);
                if (!city) through = Math.min(through, d);
            }
        }
        check(toCity > 0 && inside >= r - 4, "CITY-2 the road to a city is built only up to its edge (" + toCity + " edges, nearest built " + (int) inside + " of " + r + ")");
        check(through >= r - 2, "CITY-2 other roads go round the city (nearest " + (int) through + " of " + r + ")");
    }

    /**
     * CITY-31 (user 11-05 "开始做自动刷出了"): a town begun with its own way in (no road fixed to it yet) is a vertex at that way in, 12
     * past its rim, with a gate mark there: the road to it is built right up to the way in (where the town's main street starts, no
     * gap), and no road comes into the town's disc.
     */
    static void cityGate(RoadParams p) {
        int cx = 520, cz = 300, town = 90, r = town + 4, gx = cx - town - 12, gz = cz;
        RoadScene s = new RoadScene("city-gate", 1024, 29).terrain(70, 4, 220, 4);
        s.vertex(0, 150, 500, RoadVertex.NODE).vertex(1, 880, 520, RoadVertex.NODE).vertex(2, 520, 880, RoadVertex.NODE).vertex(9004, gx, gz, RoadVertex.CITY);
        s.area.nodeObstacles.add(new double[]{cx, cz, r});
        s.area.nodeObstacles.add(new double[]{gx, gz, 0, com.yourname.radaraddon.campaign.road.RoadNodeAccess.GATE});
        RoadGraph g = plan(s, p, null);
        int toCity = 0;
        double reach = Double.MAX_VALUE, inside = Double.MAX_VALUE;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            boolean city = e.a == 9004 || e.b == 9004;
            if (city) toCity++;
            for (int i = 0; i < e.px.length; i++) {
                if (!RoadKind.built(e.kind[i])) continue;
                if (city) reach = Math.min(reach, Math.hypot(e.px[i] - gx, e.pz[i] - gz));
                inside = Math.min(inside, Math.hypot(e.px[i] - cx, e.pz[i] - cz));
            }
        }
        check(toCity > 0 && reach <= 2, "CITY-31 the road to a town's own way in is built up to it (" + toCity + " edges, nearest built " + (reach == Double.MAX_VALUE ? "none" : String.format("%.1f", reach)) + ", 2 at most)");
        check(inside >= r - 2, "CITY-31 no road comes into the town (nearest " + (int) inside + " of " + r + ")");
    }

    /**
     * RD-12 (user 11-09 "有些和城市衔接的路会上下断开"): a town graded its way in 6 above the ground there (its main street begins at
     * that level): the road reaches the gate at exactly that level, within the grade.
     */
    static void cityGatePin(RoadParams p) {
        int cx = 520, cz = 300, town = 90, r = town + 4, gx = cx - town - 12, gz = cz;
        RoadScene s = new RoadScene("city-gate-pin", 1024, 29).terrain(70, 4, 220, 4);
        s.vertex(0, 150, 500, RoadVertex.NODE).vertex(1, 880, 520, RoadVertex.NODE).vertex(2, 520, 880, RoadVertex.NODE).vertex(9004, gx, gz, RoadVertex.CITY);
        int pin = s.surface(gx, gz) + 6;
        s.area.nodeObstacles.add(new double[]{cx, cz, r});
        s.area.nodeObstacles.add(new double[]{gx, gz, 0, com.yourname.radaraddon.campaign.road.RoadNodeAccess.GATE, pin});
        RoadGraph g = plan(s, p, null);
        int at = Integer.MIN_VALUE, n = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable() || (e.a != 9004 && e.b != 9004)) continue;
            n++;
            int k = e.px[0] == gx && e.pz[0] == gz ? 0 : e.px.length - 1;
            at = e.py[k];
        }
        check(n > 0 && at == pin && waypointGrade(g) <= p.maxGrade + 1e-9, "RD-12 the road ends at a town's way in at its street's level (" + at + ", the street " + pin + ", the ground " + s.surface(gx, gz) + ")");
    }

    /**
     * RD-12 (user 11-09 "少部分桥没能生成", a road ending at both shores of a narrow strait): two nodes beyond a 120-wide strait and a
     * 900-wide sea (no way round either): the sea stays the ferry, the strait 580 blocks off it is bridged.
     */
    static void ferryStrait(RoadParams p) {
        RoadScene s = new RoadScene("ferry-strait", 2048, 31).terrain(70, 3, 200, 3);
        p = p.copy();
        p.seaBridgeMaxSpan = 800;                                   // RD-13: the ferry edge's rules, with a sea too long to bridge
        for (int x = 0; x < 2048; x++) for (int z = 0; z < 2048; z++) {
            if (x >= 300 && x < 420 || x >= 1000 && x < 1900) { int i = x * 2048 + z; s.floor[i] = 45; s.water[i] = 63; }
        }
        s.vertex(0, 120, 1000, RoadVertex.NODE).vertex(1, 1960, 1010, RoadVertex.NODE);
        RoadGraph g = plan(s, p, null);
        int gapStrait = 0, deckStrait = 0, gapSea = 0, ferries = 0;
        for (RoadEdge e : g.edges) {
            if (e.state == RoadEdge.FERRY) ferries++;
            if (!e.usable()) continue;
            for (int i = 0; i < e.px.length; i++) {
                boolean strait = e.px[i] >= 305 && e.px[i] < 415, sea = e.px[i] >= 1005 && e.px[i] < 1895;
                if (strait && e.kind[i] == RoadKind.GAP) gapStrait++;
                if (strait && RoadKind.elevated(e.kind[i])) deckStrait++;
                if (sea && e.kind[i] == RoadKind.GAP) gapSea++;
            }
        }
        check(ferries > 0 && gapSea > 0 && gapStrait == 0 && deckStrait > 0, "RD-12 a ferry road still bridges a strait away from its crossing (ferries " + ferries + ", sea gap " + gapSea + ", strait: deck " + deckStrait + ", gap " + gapStrait + ")");
    }

    /**
     * RD-12 (user 11-09 "跨海桥还是经常生成在海平面上 把路堵住了"): two nodes 60 blocks back from either shore of a 200-wide strait, too
     * close for ramps of navClearance: the channel stands as high as its ramps allow (at least navMin), not on the water, and the road
     * still reaches both nodes on the ground.
     */
    static void nearShore(RoadParams p) {
        RoadScene s = new RoadScene("near-shore", 1024, 32).terrain(70, 2, 200, 3);
        for (int x = 300; x < 500; x++) for (int z = 0; z < 1024; z++) { int i = x * 1024 + z; s.floor[i] = 45; s.water[i] = 63; }
        s.vertex(0, 240, 500, RoadVertex.NODE).vertex(1, 560, 505, RoadVertex.NODE);
        RoadGraph g = plan(s, p, null);
        int worstEnd = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable() || e.a == e.b) continue;
            for (int k : new int[]{0, e.px.length - 1}) worstEnd = Math.max(worstEnd, e.py[k] - s.surface(e.px[k], e.pz[k]));
        }
        int channel = channelAt(s, g, p, p.navMin), wet = wetLift(s, g, p);
        check(channel > 0 && wet >= p.navMin && wet < p.navClearance && worstEnd <= 6 && waypointGrade(g) <= p.maxGrade + 1e-9,
                "RD-12 near the shore: a channel " + wet + " up (" + channel + " blocks at least " + p.navMin + " up), nodes on the ground (worst " + worstEnd + " above)");
    }

    /**
     * RD-13 (user 11-09 "彻底开放跨海桥"): two nodes across a 900-wide sea with no way round: bridged (it was a ferry over 800), one
     * component, no ferry.
     */
    static void openSea(RoadParams p) {
        RoadScene s = new RoadScene("open-sea", 2048, 33).terrain(70, 3, 200, 3);
        for (int x = 500; x < 1400; x++) for (int z = 0; z < 2048; z++) { int i = x * 2048 + z; s.floor[i] = 45; s.water[i] = 63; }
        s.vertex(0, 300, 1000, RoadVertex.NODE).vertex(1, 1600, 1010, RoadVertex.NODE);
        RoadGraph g = plan(s, p, null);
        RoadMetrics m = RoadMetrics.of(g, p);
        check(m.ferries == 0 && m.components == 1 && m.maxBridgeSpan > 800, "RD-13 a 900-block sea is bridged, no ferry (ferries " + m.ferries + ", components " + m.components + ", longest bridge " + m.maxBridgeSpan + ")");
    }

    /**
     * RD-13: the most stretches any bridge over water is laid in, on its waypoints: a stretch keeps one of the eight headings (along
     * an axis or at 45°); a step at any other angle is a stretch of its own.
     */
    static int maxBridgeSegments(RoadScene s, RoadGraph g, RoadParams p) {
        int worst = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable() || e.kind.length != e.px.length) continue;
            for (int i = 0; i < e.px.length; ) {
                if (!RoadKind.elevated(e.kind[i])) { i++; continue; }
                int j = i;
                while (j + 1 < e.px.length && RoadKind.elevated(e.kind[j + 1])) j++;
                boolean wet = false;
                for (int k = i; k <= j; k++) if (s.surface(e.px[k], e.pz[k]) > s.floor(e.px[k], e.pz[k]) + p.shallowFill) wet = true;
                if (wet && j - i >= 6) worst = Math.max(worst, stretches(e.px, e.pz, i, j));
                i = j + 1;
            }
        }
        return worst;
    }

    /**
     * RD-13: on edges whose centerline takes its profile by arc length, the most the centerline stands above or below the design
     * height of the waypoint nearest it (the spline parameter put a straight bridge's ramp 46 blocks early: 12 blocks high).
     */
    static int profileLag(RoadGraph g, RoadParams p) {
        int worst = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable() || !e.arcProfile) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int i = 0; i < line.n; i++) {
                int best = 0;
                double bd = Double.MAX_VALUE;
                for (int k = 0; k < e.px.length; k++) { double d = Math.hypot(e.px[k] - line.x[i], e.pz[k] - line.z[i]); if (d < bd) { bd = d; best = k; } }
                worst = Math.max(worst, Math.abs(line.y[i] - e.py[best]));
            }
        }
        return worst;
    }

    static int stretches(int[] x, int[] z, int s, int t) {
        int n = 0, last = -1;
        for (int k = s; k < t; k++) {
            int dx = x[k + 1] - x[k], dz = z[k + 1] - z[k];
            if (dx == 0 && dz == 0) continue;
            boolean oct = dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz);
            int h = oct ? (Integer.signum(dx) + 1) * 3 + Integer.signum(dz) + 1 : -2;
            if (h != last || h == -2) n++;
            last = h;
        }
        return n;
    }

    /** Longest stretch over water with the deck at least {@code min} above the surface. */
    static int channelAt(RoadScene s, RoadGraph g, RoadParams p, int min) {
        double best = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            double run = -1;
            for (int i = 0; i < e.px.length; i++) {
                boolean wet = s.surface(e.px[i], e.pz[i]) > s.floor(e.px[i], e.pz[i]) + p.shallowFill;
                if (wet && e.py[i] - s.surface(e.px[i], e.pz[i]) >= min) run = run < 0 ? 1 : run + Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]);
                else run = -1;
                best = Math.max(best, run);
            }
        }
        return (int) best;
    }

    /** Runs the verifier to the end on fully readable ground: {verified edges, blocked edges}. */
    static int[] runVerifier(RoadVerifier v, RoadGraph g, RoadGroundProbe ground) {
        v.reset(g);
        int ver = 0, blk = 0;
        for (int k = 0; k < 100_000; k++) {
            int st = v.step(id -> true, null, ground);
            if (st == RoadVerifier.IDLE) break;
            if (st == RoadVerifier.VERIFIED) ver++;
            if (st == RoadVerifier.BLOCKED) blk++;
            if (st == RoadVerifier.WAIT) { check(false, "RD-4 verifier waits on loaded ground"); break; }
        }
        return new int[]{ver, blk};
    }

    /**
     * RD-3 round 13b (user: "the far shore is only 200 blocks away and it still will not build a bridge"): two nodes across a sea
     * 1000 wide (no sea bridge straight over) with a 200-wide sound to the north: the road goes round by land and bridges the sound
     * instead of leaving a ferry across the open sea.
     */
    static void soundNarrows(RoadParams p) {
        soundNarrows(p, 200);
        // a 450-block sound: a deck 60 up would need approach viaducts making an 850-block structure (> builtSpan): crossed low
        soundNarrows(p, 450);
    }

    static void soundNarrows(RoadParams p, int width) {
        RoadScene s = new RoadScene("sound", 2048, 26).terrain(70, 3, 200, 3);
        for (int x = 0; x < 2048; x++) for (int z = 0; z < 2048; z++) {
            boolean wet = z >= 700 ? x >= 500 && x < 1500 : x >= 1000 - width / 2 && x < 1000 + width / 2;
            if (wet) { int i = x * 2048 + z; s.floor[i] = 45; s.water[i] = 63; }
        }
        s.vertex(0, 300, 1500, RoadVertex.NODE).vertex(1, 1700, 1500, RoadVertex.NODE);
        RoadGraph g = plan(s, p, null);
        RoadMetrics m = RoadMetrics.of(g, p);
        double wet = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            double run = 0;
            for (int i = 1; i < e.px.length; i++) { run = s.surface(e.px[i], e.pz[i]) > s.floor(e.px[i], e.pz[i]) + p.shallowFill ? run + Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]) : 0; wet = Math.max(wet, run); }
        }
        check(m.components == 1 && m.ferries == 0 && wet <= p.builtSpan() && m.maxBridgeSpan <= p.builtSpan(), "RD-3 round 13b sound: round by land to the " + width + "-block narrows and bridged (components " + m.components + ", ferries " + m.ferries + ", longest water " + (int) wet + ", bridge with approaches " + m.maxBridgeSpan + " <= " + p.builtSpan() + ")");
    }

    /**
     * RD-3 round 13 (user: "the tunnel is not wide enough, AI tanks cannot drive in; at least 8 wide"): inside a bore and through its
     * portal at least 8 side-by-side columns are clear clearance blocks high.
     */
    static void tunnelWidth(RoadParams p) {
        int n = 400;
        RoadLine line = new RoadLine();
        line.n = n; line.x = new int[n]; line.z = new int[n]; line.y = new int[n]; line.kind = new byte[n]; line.dx = new float[n]; line.dz = new float[n];
        for (int i = 0; i < n; i++) { line.x[i] = i; line.y[i] = 65; line.kind[i] = RoadKind.GROUND; line.dx[i] = 1; }
        line.first = 0; line.last = n - 1;
        RoadGroundProbe g = new RoadGroundProbe() {
            public int floor(int x, int z) { return x < 100 || x > 300 ? 66 : 96; }
            public int classify(int x, int y, int z) { return y < floor(x, z) ? NATURAL : AIR; }
            public int minY() { return 0; }
            public int maxY() { return 319; }
        };
        Map<Integer, Set<Long>> clear = new HashMap<>();
        java.util.TreeSet<Integer> portals = new java.util.TreeSet<>();
        for (int sec = 0; sec < line.sections(RoadSection.SECTION); sec++)
            RoadSection.ops(line, sec, p, g, 1, (x, y, z, kind, lateral) -> {
                if (kind == RoadKind.OP_CLEAR) clear.computeIfAbsent(x, k -> new HashSet<>()).add(((long) z << 32) | (y & 0xffffffffL));
                if (kind == RoadKind.OP_PORTAL) portals.add(x);
            });
        int mouth = portals.isEmpty() ? 200 : portals.first();
        int body = clearWidth(clear.get(200), 65, p.clearance), portal = clearWidth(clear.get(mouth), 65, p.clearance);
        check(!portals.isEmpty() && body >= 8 && portal >= 8, "RD-3 round 13 tunnels at least 8 wide " + p.clearance + " high for AI tanks (bore " + body + ", portal at x=" + mouth + " " + portal + ")");
    }

    /** Widest run of side-by-side columns (z) cleared from y up through y + height - 1. */
    static int clearWidth(Set<Long> ops, int y, int height) {
        if (ops == null) return 0;
        int best = 0, run = 0;
        for (int z = -16; z <= 16; z++) {
            boolean ok = true;
            for (int yy = y; yy < y + height && ok; yy++) ok = ops.contains(((long) z << 32) | (yy & 0xffffffffL));
            run = ok ? run + 1 : 0;
            best = Math.max(best, run);
        }
        return best;
    }

    /** Longest stretch (blocks along the edge) over water with the deck navClearance above the surface: the channel boats pass. */
    static int channel(RoadScene s, RoadGraph g, RoadParams p) {
        double best = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            double run = -1;
            for (int i = 0; i < e.px.length; i++) {
                boolean wet = s.surface(e.px[i], e.pz[i]) > s.floor(e.px[i], e.pz[i]) + p.shallowFill;
                if (wet && e.py[i] - s.surface(e.px[i], e.pz[i]) >= p.navClearance) run = run < 0 ? 1 : run + Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]);
                else run = -1;
                best = Math.max(best, run);
            }
        }
        return (int) best;
    }

    /**
     * RD-3 round 13 (user: "inside a tunnel it keeps building gates that block it"): a hill with a dip over one flank of the bore
     * (a gully) must stay one tunnel with one portal at each mouth, not pieces with portals facing each other inside the mountain.
     */
    static void tunnelGaps(RoadParams p) {
        int n = 640;
        RoadLine line = new RoadLine();
        line.n = n; line.x = new int[n]; line.z = new int[n]; line.y = new int[n]; line.kind = new byte[n]; line.dx = new float[n]; line.dz = new float[n];
        for (int i = 0; i < n; i++) { line.x[i] = i; line.y[i] = 65; line.kind[i] = RoadKind.GROUND; line.dx[i] = 1; }
        line.first = 0; line.last = n - 1;
        RoadGroundProbe g = new RoadGroundProbe() {
            public int floor(int x, int z) {
                if (x < 120 || x > 520) return 66;                     // open ground at both mouths
                if (x >= 300 && x <= 306 && z > 2) return 72;          // a gully over one flank: thin side cover
                return 92;
            }
            public int classify(int x, int y, int z) { return y < floor(x, z) ? NATURAL : AIR; }
            public int minY() { return 0; }
            public int maxY() { return 319; }
        };
        java.util.TreeSet<Integer> xs = new java.util.TreeSet<>();
        for (int sec = 0; sec < line.sections(RoadSection.SECTION); sec++)
            RoadSection.ops(line, sec, p, g, 1, (x, y, z, kind, lateral) -> { if (kind == RoadKind.OP_PORTAL) xs.add(x); });
        int mouths = 0;
        Integer last = null;
        for (int x : xs) { if (last == null || x - last > 3) mouths++; last = x; }
        check(mouths == 2, "RD-3 a gully over the bore leaves one tunnel with a portal at each mouth (" + mouths + " portal groups)");
    }

    static void runAll(RoadParams p, boolean preview, File previewDir) throws Exception {
        RoadNodeBranchChecks.run(p);
        unloadedTunnels(p);
        tunnelGaps(p);
        tunnelWidth(p);
        narrows(p);
        soundNarrows(p);
        verifyFreeze(p);
        cityVertex(p);
        cityGate(p);
        cityGatePin(p);
        ferryStrait(p);
        openSea(p);
        nearShore(p);
        detourReplan(p);
        System.out.printf("%-12s %5s %5s %4s %6s %6s %6s %5s %7s %7s %8s %8s %6s %6s %7s %7s %7s%n", "scene", "v", "edges", "comp", "len", "detour", "grade", "steps", "bridges", "maxSpan", "cut", "fill", "plan", "probes", "ops", "sec", "blkSec");
        Map<String, RoadGraph> graphs = new HashMap<>();
        Map<String, Build> builds = new HashMap<>();
        int budget = 160;
        for (RoadScene s : scenes()) {
            RoadGraph g = plan(s, p, null);
            RoadMetrics m = RoadMetrics.of(g, p);
            Build b = build(s, g, p);
            graphs.put(s.name, g);
            builds.put(s.name, b);
            System.out.printf("%-12s %5d %5d %4d %6d %6.2f %6.3f %5d %7s %7d %8d %8d %6d %6d %7d %7d %7d%n", s.name, m.vertices, m.usable, m.components, (int) m.roadLength, m.detour, m.maxGrade, m.steps,
                    m.bridges + "/" + m.bridgeBlocks, m.maxBridgeSpan, m.cutBlocks, m.fillBlocks, m.planMillis, m.planProbes, b.ops, b.sections, b.blockedSections);
            // ---- gates common to all scenes
            check(m.unroutable == 0, s.name + ": unroutable edges " + m.unroutable);
            check(m.ferries == 0, s.name + ": ferries " + m.ferries + " (RD-3: the island crossing is a sea bridge)");
            check(b.treesLeft == 0, s.name + ": trees left standing in the felling corridor " + b.treesLeft + "/" + b.treeColumns);
            check(b.unstable == 0, s.name + ": sand left hanging over a cut " + b.unstable);
            check(b.overhang == 0, s.name + ": RD-3 earth left hanging over an open cut " + b.overhang);
            // RD-3 round 6 (screenshot: a bank left over the drain, walls and pillars beside a cut)
            check(b.sideOverhang == 0, s.name + ": RD-3 earth left hanging over a cut column (shoulder/batter) " + b.sideOverhang);
            System.out.printf("  dressing %-11s town %d wild %d topsoil %d plants %d lamp-post %d signs %d nav %d beacon %d benches %d retain %d sandbags %d booth %d flag %d%n", s.name, b.town, b.wild, b.topsoil, b.vergePlant, b.lamp, b.sign, b.nav, b.beacon, b.bench, b.retain, b.sandbag, b.booth, b.flag);
            // RD-3 round 9: dressing never stands on the 9-wide road
            check(b.onRoad == 0, s.name + ": RD-3 dressing on the road " + b.onRoad + (b.onRoad > 0 ? " first " + b.onRoadAt : ""));
            // RD-3 round 12 (screenshot: a tall bridge ending in the air beside a node): every edge reaches its nodes on the ground
            int worstEnd = 0; String worstAt = "";
            for (RoadEdge e : g.edges) {
                if (!e.usable() || e.a == e.b) continue;
                for (int k : new int[]{0, e.px.length - 1}) {
                    int lift = e.py[k] - s.surface(e.px[k], e.pz[k]);
                    if (lift > worstEnd) { worstEnd = lift; worstAt = "edge " + e.id + " at " + e.px[k] + "," + e.pz[k]; }
                }
            }
            check(worstEnd <= 6, s.name + ": RD-3 roads reach their nodes on the ground (worst " + worstEnd + " above" + (worstAt.isEmpty() ? "" : ", " + worstAt) + ")");
            check(b.onAnyRoad == 0, s.name + ": RD-3 dressing on the lane or shoulder of any road (junctions, bends) " + b.onAnyRoad + (b.onAnyRoad > 0 ? " first " + b.onAnyRoadAt : ""));
            // RD-7 (user 11-03 screenshot: a step slab under a verge flower, stray slabs on the grass, none where a deck meets the road):
            // every section laid in turn as the builder does, a later op at the same block winning
            RoadReplay r = b.replay;
            System.out.println("  steps " + s.name + " " + r.line());
            check(r.lost + r.lostOther == 0, s.name + ": RD-7 step slabs laid over by a later section or road " + r.lost + " + " + r.lostOther + " of " + r.laid + (r.lostAt.isEmpty() ? "" : " first " + r.lostAt));
            check(r.stray == 0, s.name + ": RD-7 step slabs at no one-block step of the finished road " + r.stray + (r.strayAt.isEmpty() ? "" : " first " + r.strayAt));
            check(r.rises == 0, s.name + ": RD-7 one-block rises of a road with no slab on the low side " + r.rises + (r.riseAt.isEmpty() ? "" : " first " + r.riseAt));
            check(r.softOverBody == 0, s.name + ": RD-7 road body replaced by another section's batter, topsoil or verge plant " + r.softOverBody + (r.softAt.isEmpty() ? "" : " first " + r.softAt));
            // RD-8 (user 11-03 "把路口两条路高度不同的台阶也做了"): junctions too: every one-block rise where two roads meet has its
            // slab, and each junction column ends as the column of the road that holds it, whichever road was laid first
            check(r.risesJunction + r.risesOther == 0, s.name + ": RD-8 one-block rises at a junction with no slab on the low side " + r.risesJunction + " + " + r.risesOther + " between roads" + (r.junctionAt.isEmpty() ? "" : " first " + r.junctionAt));
            check(r.misplaced == 0, s.name + ": RD-8 junction columns topped by the road that does not hold them " + r.misplaced + "/" + r.junctionColumns + (r.misplacedAt.isEmpty() ? "" : " first " + r.misplacedAt));
            // RD-9 (user 11-03 "把已建好的路接缝补半砖也做了"): roads built before their junction partner get their seam laid again
            RoadSeamChecks.gates(s, g, p);
            check(b.worstWall <= 6, s.name + ": RD-3 wall at the edge of a cut " + b.worstWall + " high (" + b.wallAt + ", " + b.sheer + " over 3)");
            check(b.openFill == 0, s.name + ": RD-10 no sheer fill face beside the road (a raised column 2 and more over unbuilt ground, not railed) " + b.openFill + (b.openFill > 0 ? " first " + b.openFillAt : ""));
            check(b.bareRetain == 0, s.name + ": RD-10 every retaining wall railed on top (" + b.bareRetain + " not of " + b.retain + " wall blocks" + (b.bareRetain > 0 ? ", first " + b.bareRetainAt : "") + ")");
            check(b.pillars * 100 <= Math.max(1, b.edgeCols), s.name + ": RD-3 pillars left in a cut " + b.pillars + "/" + b.edgeCols + " edge columns (" + b.pillarAt + ")");
            int stack = sharedHeightGap(g, p);
            check(stack <= 2, s.name + ": RD-3 roads sharing a cell share its height (worst gap " + stack + ")");
            check(b.floating == 0, s.name + ": plants floating over removed ground " + b.floating + (b.floating > 0 ? " first at " + b.floatingAt : ""));
            check(m.maxGrade <= p.maxGrade + 1e-9, s.name + ": centerline grade " + m.maxGrade + " > " + p.maxGrade);
            check(waypointGrade(g) <= p.maxGrade + 1e-9, s.name + ": waypoint grade " + waypointGrade(g));
            check(m.maxBridgeSpan <= p.builtSpan(), s.name + ": bridge span " + m.maxBridgeSpan + " > " + p.builtSpan());
            check(b.keepHits == 0, s.name + ": ops on player blocks " + b.keepHits);
            check(b.aboveMax == 0, s.name + ": ops outside world height");
            check(b.orderViolations == 0, s.name + ": fill after pavement in a column");
            check(b.uncovered == 0, s.name + ": centerline samples without pavement " + b.uncovered);
            check(b.deckHoles == 0, s.name + ": RD-10 no hole in a bridge deck (" + b.deckHoles + (b.deckHoles > 0 ? ", first at " + b.deckHoleAt : "") + ")");
            if (b.deckCols.size() > 0) System.out.println("  deck " + s.name + " columns " + b.deckCols.size() + " holes " + b.deckHoles + " outer-row notches " + b.deckNotches);
            // RD-3 round 6: shoulders opened to the sky and the batter run to 16 columns dig deep hill sections (hills ~3.7k ops)
            check(b.maxSectionOps <= 4200, s.name + ": section ops " + b.maxSectionOps);
            check(headingKinks(g, p) <= 0.02, s.name + ": heading kinks " + headingKinks(g, p));
            check(!entersCircle(s, g, p), s.name + ": road enters a no-go circle");
            int apronDist = minOpDistanceToVertex(s, g, p);
            check(apronDist >= p.apron - p.halfWidth - 3, s.name + ": construction " + apronDist + " blocks from a vertex (apron " + p.apron + ") " + apronWhere);
            // serial round trip
            RoadGraph back = RoadSerial.fromBytes(RoadSerial.toBytes(g));
            RoadSerial.arcEdges(back, RoadSerial.arcEdges(g));   // RD-13: as CampaignRoadData saves and loads it, under its own key
            check(back.edges.size() == g.edges.size() && back.signature == g.signature && java.util.Arrays.equals(back.edges.get(0).py, g.edges.get(0).py)
                    && java.util.Arrays.equals(RoadSerial.arcEdges(back), RoadSerial.arcEdges(g)), s.name + ": serial round trip");
            // block mask agrees with construction
            RoadMask mask = g.blockMask(p);
            int missing = 0;
            for (RoadEdge e : g.edges) { if (!e.usable()) continue; RoadLine line = RoadCenterline.build(e, p); for (int i = 0; i < line.n; i++) if (RoadKind.built(line.kind[i]) && !mask.test(line.x[i], line.z[i])) missing++; }
            check(missing == 0, s.name + ": block mask misses centerline");
            // ---- scene-specific gates
            switch (s.name) {
                case "plains" -> { check(m.components == 1, "plains: connected"); check(m.detour <= 1.35, "plains: detour " + m.detour); check((m.cutBlocks + m.fillBlocks) / Math.max(1, m.roadLength) <= 3, "plains: earthwork per block " + (m.cutBlocks + m.fillBlocks) / m.roadLength);
                    check(b.town > 0 && b.lamp > 0 && b.sign > 0, "plains: RD-3 town paving, lamp posts and signs near nodes (" + b.town + "/" + b.lamp + "/" + b.sign + ")");
                    check(b.sandbag > 0 && b.booth > 0 && b.flag > 0, "plains: RD-3 node checkpoints (sandbags " + b.sandbag + ", booth " + b.booth + ", flag " + b.flag + ")"); }
                case "hills" -> { check(m.components == 1, "hills: connected"); check(m.detour <= 2.2, "hills: detour " + m.detour);
                    check(b.topsoil > 0 && b.vergePlant > 0 && b.retain > 0, "hills: RD-3 topsoil, verge plants and retaining walls on cuts (" + b.topsoil + "/" + b.vergePlant + "/" + b.retain + ")");
                    check(b.bankFaces > 0, "hills: RD-10 the road's fill banked (" + b.bankFaces + " bank faces of topsoil)");
                    check(b.verge > 0, "hills: RD-3 verge column built (" + b.verge + ")"); check(b.steps > 0, "hills: RD-3 half slabs at one-block steps (" + b.steps + ")"); check(b.batter > 0, "hills: RD-3 batter cut back from high banks (" + b.batter + ")"); }
                case "river" -> { check(m.components == 1, "river: connected"); check(m.bridges >= 1, "river: needs a bridge"); check(b.pier > 0 && b.rail > 0 && b.deck > 0, "river: bridge has deck, rails and piers");
                    check(b.post > 0 && b.lantern >= b.post && b.stair > 0, "river: RD-3 dressing (posts " + b.post + ", lanterns " + b.lantern + ", cornice/arch stairs " + b.stair + ")"); }
                case "canyon" -> { check(m.components == 1, "canyon: connected"); check(m.bridges >= 1 || m.fillBlocks > 0, "canyon: crossing built"); }
                case "coast" -> { check(m.components == 1, "coast: connected over land"); check(m.ferries == 0, "coast: no ferry needed"); check(s.sandy, "coast: sandy ground (RD-3 falling-sand gate)"); }
                case "forest" -> { check(m.components == 1, "forest: connected"); check(b.clear > 200, "forest: trees cleared " + b.clear); check(b.treeColumns > 50, "forest: corridor met trees (" + b.treeColumns + ")"); }
                case "village" -> { check(m.components == 1, "village: connected"); check(b.blockedSections > 0, "village: sections stopped at houses"); check(b.blockedSections < b.sections / 4, "village: most of the road still built " + b.blockedSections + "/" + b.sections);
                    // RD-3: the game marks where sections stopped (CampaignRoads.obstacle, 40-block circles, none near a vertex) and re-plans round them
                    int added = 0;
                    for (int[] at : b.blockedAt) {
                        boolean near = false;
                        for (RoadVertex v : s.vertices) if (Math.hypot(v.x - at[0], v.z - at[1]) < 60) near = true;
                        for (double[] c : s.area.circles) if (Math.hypot(c[0] - at[0], c[1] - at[1]) < 40) near = true;
                        if (!near) { s.area.circle(at[0], at[1], 40); added++; }
                    }
                    RoadGraph vg = plan(s, p, null);
                    RoadMetrics vm = RoadMetrics.of(vg, p);
                    Build vb = build(s, vg, p);
                    check(added > 0 && vm.components == 1 && vb.blockedSections < b.blockedSections, "village: RD-3 re-planned round " + added + " buildings, still connected, blocked sections " + b.blockedSections + " -> " + vb.blockedSections); }
                case "player-base" -> { check(m.components == 1, "player-base: connected"); check(b.blockedSections == 0, "player-base: router went round, nothing blocked"); check(m.detour > 1.03, "player-base: the detour round the base shows in the length " + m.detour); }
                case "lake" -> { check(m.components == 1, "lake: connected"); check(m.bridgeBlocks < 100, "lake: went round instead of bridging " + m.bridgeBlocks); }
                case "island" -> {
                    check(m.components == 1, "island: reached by a sea bridge");
                    check(m.maxBridgeSpan > p.bridgeMaxSpan && m.maxBridgeSpan <= p.builtSpan(), "island: sea bridge span " + m.maxBridgeSpan + " in (" + p.bridgeMaxSpan + ", " + p.builtSpan() + "]");
                    check(b.deck > 0 && b.pier > 0, "island: deck and piers built");
                    int isl = maxBridgeSegments(s, g, p);
                    check(isl >= 1 && isl <= 3, "island: RD-13 the sea bridge in straight stretches (" + isl + " at most 3; the route's cells gave 50)");
                    // round 12 (screenshot: a tall bridge ending in the air beside a node on an island) / 13: a ramp drops at most
                    // floor(maxGrade * spacing) whole blocks per waypoint pair; the island's node is too close to the shore for two such
                    // ramps of navClearance, so the sea is crossed low with no half-height stub (a channel that fits is kept tall: narrows)
                    // RD-12: where the 60 does not fit the channel is as high as its ramps allow, at least navMin; never a stub
                    int channel = channelAt(s, g, p, p.navMin), wet = wetLift(s, g, p);
                    check(channel > 0 && wet >= p.navMin, "island: no tall stub: a channel at least " + p.navMin + " up (" + channel + " blocks, highest deck " + wet + " over the water)");
                    // a crossing longer than seaBridgeMaxSpan still ends at both shores (ferry), as in RD-2
                    RoadParams shortSea = p.copy();
                    shortSea.seaBridgeMaxSpan = 120;
                    RoadGraph fg = plan(s, shortSea, null);
                    RoadMetrics fm = RoadMetrics.of(fg, shortSea);
                    Build fb = build(s, fg, shortSea);
                    check(fm.ferries == 1 && fm.components == 2 && fb.sections > 0 && fb.deck == 0, "island: with seaBridgeMaxSpan 120 the crossing stays a ferry (ferries " + fm.ferries + ", deck " + fb.deck + ")");
                }
                case "ridge" -> { check(m.components == 1, "ridge: connected under the ridge");
                    check(b.lining > 0 && b.portal > 0 && b.light > 0, "ridge: RD-3 tunnel bored (lining " + b.lining + ", portal " + b.portal + ", lights " + b.light + ")"); }
                case "strait" -> {
                    check(m.components == 1 && m.maxBridgeSpan > p.trussMin && m.maxBridgeSpan <= p.builtSpan(), "strait: crossed by a sea bridge of " + m.maxBridgeSpan + " (" + p.trussMin + ".." + p.builtSpan() + ")");
                    check(b.chord > 0 && b.web > 0 && b.girder > 0 && b.pier > 0, "strait: RD-3 steel truss (chords " + b.chord + ", web " + b.web + ", girder " + b.girder + ", piers " + b.pier + ")");
                    check(b.stair == 0 && b.post == 0, "strait: truss, not stone arches / lantern posts (stairs " + b.stair + ", posts " + b.post + ")");
                    int st = maxBridgeSegments(s, g, p);
                    check(st >= 1 && st <= 3, "strait: RD-13 the sea bridge in straight stretches (" + st + " at most 3; the route's cells gave 19)");
                    int lag = profileLag(g, p);
                    check(g.edges.stream().anyMatch(e -> e.arcProfile) && lag <= 2, "strait: RD-13 the ramps where they were designed (centerline at most " + lag + " off the nearest waypoint, 2 allowed; by the spline parameter 12)");
                    check(b.replay.onDeck > 0, "strait: RD-7 step slabs on the ramps of the sea bridge (" + b.replay.onDeck + " on the deck)");
                    int channel = channel(s, g, p);
                    check(channel >= p.grandSpan, "strait: navigable channel " + channel + " >= " + p.grandSpan + " blocks at " + p.navClearance + " above the water (ramps over the water near the shores)");
                    RoadParams none = p.copy();
                    none.trussPerZone = 0;
                    RoadGraph ng = plan(s, none, null);
                    RoadMetrics nm = RoadMetrics.of(ng, none);
                    Build nb = build(s, ng, none);
                    check(nm.ferries == 1 && nm.components == 2, "strait: with trussPerZone 0 the crossing stays a ferry (ferries " + nm.ferries + ")");
                    check(nb.deck == 0 && nb.sections > 0, "strait: the ferry's shore roads end on land, no bridge stub into the water (deck " + nb.deck + ")");
                }
                case "bay" -> check(m.components == 1 && m.ferries == 0 && m.maxBridgeSpan <= p.bridgeMaxSpan, "bay: RD-3 round the bay along the coast (ferries " + m.ferries + ", span " + m.maxBridgeSpan + ", detour " + m.detour + ")");
                case "ring" -> {
                    int rings = 0; for (RoadEdge e : g.edges) if (e.usable() && e.a == e.b) rings++;
                    check(rings >= 1, "ring: RD-3 ring roads join the roads at a node (" + rings + ")"); check(m.components == 1, "ring: connected"); int links = 0; for (RoadEdge e : g.edges) if (e.usable() && e.a != e.b) links++;
                    check(links >= s.vertices.size(), "ring: redundancy closes the loop (edges between vertices " + links + ")"); }
                default -> {}
            }
            if (preview) RoadPreview.render(s, g, p, new File(previewDir, s.name + ".png"), 1);
        }
        // ---- incremental update: move one vertex, add one; kept edges keep id and points
        RoadScene s = scenes().get(0);
        RoadGraph first = graphs.get("plains");
        for (RoadEdge e : first.edges) if (e.usable() && (e.a == 1 || e.b == 1)) { e.done = new long[]{1L}; break; }   // a road to the moved node was partly built
        List<RoadVertex> moved = new ArrayList<>(s.vertices);
        moved.set(1, new RoadVertex(1, 700, 300, RoadVertex.NODE));
        moved.add(new RoadVertex(4, 820, 760, RoadVertex.NODE));
        RoadPlanner planner = new RoadPlanner(moved, first, s, p);
        while (!planner.step(2_000_000L)) {}
        RoadGraph second = planner.result();
        int keptSame = 0, retired = 0, fresh = 0;
        for (RoadEdge e : second.edges) {
            RoadEdge old = first.edge(e.id);
            if (e.state == RoadEdge.RETIRED) retired++;
            else if (old != null && old.a == e.a && old.b == e.b && java.util.Arrays.equals(old.px, e.px)) keptSame++;
            else fresh++;
        }
        RoadMetrics m2 = RoadMetrics.of(second, p);
        System.out.println("incremental: kept=" + keptSame + " retired=" + retired + " new=" + fresh + " " + m2.line());
        check(m2.components == 1, "incremental: connected");
        check(keptSame >= 2, "incremental: unchanged edges kept (" + keptSame + ")");
        check(retired >= 1, "incremental: the built road to the moved node is retired, not torn up (" + retired + ")");
        check(fresh >= 1, "incremental: new edges routed");
        check(second.nextEdge > first.nextEdge, "incremental: ids advance");
        for (RoadEdge e : second.edges) if (e.state == RoadEdge.RETIRED) check(e.done.length > 0 || RoadPlanner.progress(e) > 0, "incremental: retired edge kept only when built");
        if (preview) RoadPreview.render(s, second, p, new File(previewDir, "plains-incremental.png"), 1);
        // ---- same vertices again: nothing new
        RoadPlanner again = new RoadPlanner(second.vertices, second, s, p);
        while (!again.step(2_000_000L)) {}
        check(again.pairsTotal() == 0, "incremental: unchanged set plans nothing (" + again.pairsTotal() + ")");
        // RD-3 round 9: wild tracks, rest stops and sea-bridge lights somewhere in the scene set
        int wild = 0, bench = 0, nav = 0, beacon = 0;
        for (Build bb : builds.values()) { wild += bb.wild; bench += bb.bench; nav += bb.nav; beacon += bb.beacon; }
        check(wild > 0 && bench > 0, "RD-3 overgrown wild tracks and rest stops (" + wild + " / " + bench + " benches)");
        check(nav > 0 && beacon > 0, "RD-3 navigation lights and lighthouses at wide-water bridges (" + nav + " / " + beacon + ")");
        // ---- construction budget: ticks for the plains network at 160 blocks/tick
        Build pb = builds.get("plains");
        System.out.println("budget: plains ops=" + pb.ops + " at " + budget + "/tick = " + (pb.ops + budget - 1) / budget + " ticks (" + ((pb.ops + budget - 1) / budget / 20) + " s of loaded chunks); max section " + pb.maxSectionOps + " ops");
        // ---- reuse: an edge planned next to an existing road shares it
        // a 70-block river already bridged: the redundant link added later drives over the existing bridge instead of building a second one
        RoadScene twin = new RoadScene("twin", 1024, 21).terrain(70, 4, 240, 4).river(520, 0, 35, 4);
        twin.vertex(0, 120, 512, RoadVertex.NODE).vertex(1, 900, 512, RoadVertex.NODE);
        RoadGraph one = plan(twin, p, null);
        twin.vertex(2, 120, 800, RoadVertex.NODE).vertex(3, 900, 800, RoadVertex.NODE);
        RoadGraph two = plan(twin, p, one);
        RoadMetrics tm = RoadMetrics.of(two, p);
        RoadMask elevated = new RoadMask();
        for (RoadEdge e : two.edges) { if (!e.usable()) continue; RoadLine line = RoadCenterline.build(e, p); for (int i = 0; i < line.n; i++) if (RoadKind.elevated(line.kind[i])) elevated.disc(line.x[i], line.z[i], p.halfWidth + 0.5); }
        System.out.println("reuse: " + tm.line() + " elevatedColumns=" + elevated.count());
        check(tm.components == 1 && tm.usable >= 3, "reuse: network connected (" + tm.usable + " edges)");
        check(elevated.count() <= 600, "reuse: one bridge shared, elevated columns " + elevated.count());
        if (preview) RoadPreview.render(twin, two, p, new File(previewDir, "twin-reuse.png"), 1);
        // ---- full-scale timing: 6 km scene, nodes 2–4 km apart
        RoadScene big = new RoadScene("fullscale", 6144, 31).terrain(80, 36, 700, 5).river(3000, 400, 10, 4).sea(58);
        big.vertex(0, 900, 1100, RoadVertex.NODE).vertex(1, 3900, 900, RoadVertex.NODE).vertex(2, 5200, 3300, RoadVertex.NODE).vertex(3, 2600, 4800, RoadVertex.NODE).vertex(4, 1200, 3400, RoadVertex.DEPOT).vertex(200, 3072, 5900, RoadVertex.GATE);
        long t0 = System.nanoTime();
        RoadGraph bg = plan(big, p, null);
        RoadMetrics bm = RoadMetrics.of(bg, p);
        Build bb = build(big, bg, p);
        System.out.println("fullscale: " + bm.line() + " wall=" + (System.nanoTime() - t0) / 1_000_000 + "ms ops=" + bb.ops + " sections=" + bb.sections + " blocked=" + bb.blockedSections);
        check(bm.components == 1, "fullscale: connected");
        check(bm.maxGrade <= p.maxGrade + 1e-9, "fullscale: grade");
        check(bm.planProbes <= 400_000, "fullscale: generator probes " + bm.planProbes);
        if (preview) RoadPreview.render(big, bg, p, new File(previewDir, "fullscale.png"), 4);
        // ---- RD-5: re-plans add no edge; shared decks carry no second rail
        RoadChurnChecks.run(p);
    }
}
