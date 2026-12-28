package com.yourname.radaraddon.campaign.road;

import java.util.Arrays;
import java.util.List;

/** Fine A* safety checks, runnable with plain javac and no Forge or player world. */
public final class RoadRoutingCheck {
    private static int checks;

    static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    private static RoadParams params() {
        RoadParams p = new RoadParams();
        p.cachedRouting = true;
        return p;
    }

    private static class Field implements RoadTerrain {
        int calls, anchors, coarse;
        @Override public int floor(int x, int z) { return 84; }
        @Override public int surface(int x, int z) { return floor(x, z); }
        @Override public boolean blocked(int x, int z) { return false; }
        @Override public int[] column(int x, int z, int spacing) {
            if (blocked(x, z)) throw new AssertionError("generator probe in no-go area");
            calls++;
            if (spacing == 16) {
                if ((x & 15) != 4 || (z & 15) != 4) throw new AssertionError("off-grid anchor");
                anchors++;
            } else if (spacing == 32) coarse++;
            return new int[]{floor(x, z), surface(x, z)};
        }
    }

    private static RoadHeights grid(Field field) {
        return new RoadHeights(field, 8, new RoadHeights.Columns(), params());
    }

    private static void lattice() {
        check(!new RoadParams().cachedRouting && params().copy().cachedRouting, "opt-in and copy");
        Field f = new Field() {
            @Override public int floor(int x, int z) {
                if (x == -4 && z == -4) return 40; // invisible below the four dry anchors
                return -30 + Math.floorDiv(x - 4, 16) + 2 * Math.floorDiv(z - 4, 16);
            }
        };
        RoadHeights h = grid(f);
        var r = h.new Routing(params());
        check(Arrays.equals(r.at(-1, -1), new int[]{-31, -31, 0}), "four-corner negative interpolation");
        check(f.anchors == 4 && f.calls == 4 && h.size() == 4, "only exact anchors in memo");
        check(r.at(-1, 0)[0] == -30 && r.at(0, -1)[0] == -31, "edge interpolation rounds negative halves");
        check(f.calls == 4, "hot lattice");
        check(h.at(-1, -1)[0] == 40 && h.fine(-4, -4)[0] == 40 && h.probes() == 5, "exact reads isolated");
        check(h.new Routing(params()).at(-1, -1)[0] == 40, "new search uses exact evidence");
        check(f.calls == h.size(), "exact memo cardinality");

        Field sea = new Field() {
            @Override public int floor(int x, int z) { return -59; }
            @Override public int surface(int x, int z) { return 63; }
        };
        h = grid(sea);
        check(Arrays.equals(h.new Routing(params()).at(1, 1), new int[]{-59, 63, 0}) && sea.calls == 4,
                "deep sea floor and surface stay distinct");

        Field avoid = new Field() {
            @Override public boolean blocked(int x, int z) { return x == 20 && z == 20; }
            @Override public int floor(int x, int z) { return x == 12 && z == 12 ? 92 : 84; }
        };
        h = grid(avoid);
        r = h.new Routing(params());
        check(r.at(2, 2)[2] == 1 && avoid.calls == 0, "no excluded probes");
        check(r.at(1, 1)[0] == 92, "no interpolation across an exclusion");
    }

    static void sensitive(int lo, int waterLo, int hi, int waterHi, String name) {
        Field f = new Field() {
            @Override public int floor(int x, int z) { return x == 4 ? lo : x == 20 ? hi : 78; }
            @Override public int surface(int x, int z) { return x == 4 ? waterLo : x == 20 ? waterHi : 81; }
        };
        var h = grid(f);
        check(Arrays.equals(h.new Routing(params()).at(1, 0), new int[]{78, 81, 0}) && f.calls == 3, name);
    }

    private static String route(boolean cached, boolean sliced, boolean cliff) {
        Field f = new Field() {
            @Override public int floor(int x, int z) {
                return x == 12 && Math.abs(z - 4) < 36 ? cliff ? 124 : 80 : 84;
            }
            @Override public int surface(int x, int z) { return Math.max(84, floor(x, z)); }
            @Override public boolean blocked(int x, int z) { return Math.abs(z) > 72 || Math.abs(x) > 145; }
        };
        RoadHeights h = grid(f);
        RoadParams p = params();
        p.wobble = 0;
        p.cachedRouting = cached;
        RoadRouter r = new RoadRouter(h, p, null, null, -13, 0, 15, 0).spanLimit(8);
        int slices = 0;
        while (true) {
            int before = f.calls;
            if (sliced) h.deadline(System.nanoTime() - 1);
            try {
                if (r.step(8)) break;
            } catch (RoadHeights.OutOfTime stop) {
                if (!sliced || f.calls - before != 1) throw new AssertionError("slice");
            } finally {
                h.deadline(Long.MAX_VALUE);
            }
            if (++slices > 5000) throw new AssertionError("slice starvation");
        }
        check(r.found() && (f.anchors > 0) == cached, "routing mode");
        check(!sliced || slices >= f.calls - 1, "one new probe per forced slice");
        List<int[]> path = RoadRouter.touched(r.path());
        int probes = f.calls;
        for (var c : path) {
            int[] a = h.at(c[0], c[1]);
            check(a[2] == 0 && a[0] == 84 && a[1] == 84, "hidden hazard in accepted route");
        }
        check(f.calls == probes && h.size() == probes, "all touched cells including knight moves were confirmed");
        return Arrays.deepToString(path.toArray());
    }

    private static void precision() {
        Field f = new Field() {
            @Override public int floor(int x, int z) { return x == 12 ? 74 : 84; }
            @Override public int surface(int x, int z) { return 84; }
        };
        RoadPlanner p = new RoadPlanner(List.of(), null, f, params());
        RoadHeights h = p.heights();
        var grid = h.new Routing(params());
        check(grid.at(1, 0)[0] == 84, "narrow creek not known to coarse samples");
        RoadEdge e = new RoadEdge();
        e.a = 0; e.b = 1; e.px = new int[65]; e.pz = new int[65];
        for (int i = 0; i < 65; i++) { e.px[i] = 12 + 4 * (i - 32); e.pz[i] = 4; }
        check(Arrays.equals(p.longestWaterSpan(e), new int[]{8, 32, 32}), "water spans use exact columns");
        RoadProfile.design(e, h, params());
        check(RoadKind.elevated(e.kind[32]) && e.py[32] > f.surface(12, 4), "bridge uses actual creek");
        Field coarse = new Field();
        RoadRouter router = new RoadRouter(grid(coarse).withCell(32), params(), null, null, -6, -7, 8, 8);
        while (!router.step(32)) {}
        check(router.found() && coarse.calls == coarse.coarse, "unchanged coarse search");
        Field local = new Field();
        RoadMask mask = new RoadMask();
        mask.disc(0, 0, 10);
        router = new RoadRouter(grid(local), params(), null, null, -3, -2, 3, 2).corridor(mask, 1);
        while (!router.step(32)) {}
        check(router.found() && local.anchors == 0, "node approach uses exact heights");
    }

    private static void customSea() {
        Field f = new Field() {
            @Override public int floor(int x, int z) { return x == 12 ? 86 : 84; }
        };
        RoadParams p = params();
        p.routeSeaLevel = 82;
        check(p.copy().routeSeaLevel == 82, "world sea level copied");
        RoadHeights h = new RoadHeights(f, 8, new RoadHeights.Columns(), p.copy());
        check(h.new Routing(p).at(1, 0)[0] == 86 && f.calls == 3, "world sea margin includes sea+2");
        check(h.new Routing(null).at(1, 2)[0] == 86, "inherit world setting");
        h = new RoadHeights(f, 8);
        check(h.new Routing(null).at(1, 0)[0] == 84, "default when no parameters");
        p.routeSeaLevel = 86;
        check(h.new Routing(p).at(1, 0)[0] == 86, "world sea margin includes sea-2");
    }

    public static void main(String[] args) {
        lattice();
        sensitive(86, 86, 89, 92, "dry/wet interface");
        sensitive(88, 90, 88, 90, "shallow");
        sensitive(75, 89, 75, 93, "unequal levels");
        sensitive(80, 80, 94, 94, "cliff");
        sensitive(63, 63, 65, 65, "shore");
        sensitive(90, -64, 90, -64, "missing surface");
        for (boolean cliff : new boolean[]{false, true}) {
            String exact = route(false, false, cliff), cached = route(true, false, cliff);
            check(cached.equals(exact), "exact retry");
            check(cached.equals(route(true, true, cliff)), "deadline resume");
        }
        precision();
        customSea();
        System.out.println("PASS road routing checks=" + checks);
    }
}
