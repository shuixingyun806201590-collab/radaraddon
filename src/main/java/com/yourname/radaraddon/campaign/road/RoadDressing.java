package com.yourname.radaraddon.campaign.road;

import java.util.HashSet;
import java.util.Set;

/**
 * RD-3 round 9 (user 10-31 "增加细节或者沉浸感"): roadside dressing of one section, appended after the road body. Every item is
 * all-or-nothing on its own and is simply left out where it meets a block that must be kept or water: dressing never stops a
 * section. Nothing stands on the 9-wide road (pavement + shoulders): lamp posts, signs, sandbags and the rest begin one column out,
 * and an item is left out where any planned road's hard width covers one of its columns (round 10: a branch joining the road, the
 * inside of a tight bend).
 * Items that reach several columns from the road (rest stop, guard booth, lighthouse) sit at least 3 samples inside their section,
 * so the batter of a neighbouring section never cuts into them.
 * <ul>
 * <li>lamp posts every lampSpacing samples within lampReach of a node or portalLamps of a tunnel portal, sides alternating;</li>
 * <li>a standing sign 4 samples out of each end (the builder writes the far end's name on it), on the traveller's right;</li>
 * <li>navigation lights under the deck edge at each pier of a wide-water bridge; a lighthouse at both ends of a long one;</li>
 * <li>a rest stop about every restEvery samples on flat ground away from nodes: pad, benches, hay, a water cauldron, a lamp;</li>
 * <li>a checkpoint at each node entrance: sandbags along both verges, a guard booth on the right, a flag on the left.</li>
 * </ul>
 */
public final class RoadDressing {
    private RoadDressing() {}

    /** Appends the dressing ops of samples [from, to) to {@code buf} (cnt[0] ops in and out); returns the possibly grown buffer. */
    static int[] dress(RoadLine line, int from, int to, RoadParams p, RoadGroundProbe ground, long salt, int[] buf, int[] cnt) {
        if (p.mut(RoadParams.MUT_PLAIN) || line.first < 0) return buf;
        Set<Long> body = new HashSet<>();
        for (int k = 0; k < cnt[0]; k++) {
            int op = buf[k * 5 + 3];
            if (op != RoadKind.OP_CLEAR && op != RoadKind.OP_TOPSOIL && op != RoadKind.OP_VERGE_PLANT) body.add(key(buf[k * 5], buf[k * 5 + 1], buf[k * 5 + 2]));
        }
        Item it = new Item(ground, body, buf, cnt, !p.mut(RoadParams.MUT_DRESS_ON_ROADS));
        int hard = p.halfWidth + p.shoulders();
        lamps(line, from, to, p, ground, hard, it);
        signs(line, from, to, p, ground, hard, it);
        boolean off = it.offRoads;
        it.offRoads = false;   // navigation lights hang under this road's own deck, lighthouses stand on the landings: a column test would refuse both
        lights(line, from, to, p, ground, it);
        lighthouses(line, from, to, p, ground, it);
        it.offRoads = off;
        rest(line, from, to, p, ground, salt, hard, it);
        checkpoints(line, from, to, p, ground, hard, it);
        return it.buf;
    }

    // ---- items

    private static void lamps(RoadLine line, int from, int to, RoadParams p, RoadGroundProbe g, int hard, Item it) {
        for (int i = from; i < to; i++) {
            if (i % Math.max(1, p.lampSpacing) != 0 || !ground(line, i, p, g)) continue;
            if (node(line, i) > p.lampReach && !nearPortal(line, i, p, g)) continue;
            int side = (i / Math.max(1, p.lampSpacing)) % 2 == 0 ? 1 : -1;
            it.begin();
            post(line, i, side, hard + 1, 2, p, g, it);
            int[] c = col(line, i, side * (hard + 1));
            it.put(c[0], line.y[i] + 2, c[1], RoadKind.OP_LANTERN, hard + 1);
            it.commit();
        }
    }

    private static void signs(RoadLine line, int from, int to, RoadParams p, RoadGroundProbe g, int hard, Item it) {
        if (line.ring) return;
        for (int end = 0; end < 2; end++) {
            int i = end == 0 ? line.first + 4 : line.last - 4;
            if (i < from || i >= to || !ground(line, i, p, g)) continue;
            // the traveller leaving the node keeps it on the right and reads the sign facing him
            int side = end == 0 ? 1 : -1;
            double s = end == 0 ? -1 : 1;
            it.begin();
            post(line, i, side, hard + 1, 1, p, g, it);
            int[] c = col(line, i, side * (hard + 1));
            it.put(c[0], line.y[i] + 1, c[1], RoadKind.OP_SIGN + RoadKind.facing(s * line.dx[i], s * line.dz[i]), hard + 1);
            it.commit();
        }
    }

    private static void lights(RoadLine line, int from, int to, RoadParams p, RoadGroundProbe g, Item it) {
        if (p.mut(RoadParams.MUT_LOW_DECK)) return;
        for (int i = from; i < to; i++) {
            if (!RoadKind.elevated(line.kind[i])) continue;
            int edge = p.halfWidth + 2;
            if (p.v9Bridges) {
                var layout = line.bridges();
                var span = layout.span[i];
                if (span.length() < p.grandSpan || span.nearestPier(layout.along[i]) != layout.along[i]
                        || !overWater(line, i, g)) continue;
                edge = span.deckHalfWidth() - 1;
            } else {
                int[] rn = RoadSection.run(line, i);
                if (rn[1] < p.grandSpan || !overWater(line, i, g)) continue;
                int m = LegacyRoadBridge.truss(rn, p) ? LegacyRoadBridge.spanPos(i, rn, p.trussSpan)
                        : Math.floorMod(i - rn[0] - ((rn[1] - 3) % Math.max(12, p.grandArch)) / 2, Math.max(12, p.grandArch));
                if (m != 1) continue;
            }
            for (int side = -1; side <= 1; side += 2) {
                // A navigation lamp immediately below the outer edge.
                int[] c = col(line, i, side * edge);
                for (int dy = 2; dy <= 3; dy++) {
                    if (g.classify(c[0], line.y[i] - dy, c[1]) != RoadGroundProbe.AIR) break;
                    it.begin();
                    it.put(c[0], line.y[i] - dy, c[1], RoadKind.OP_NAV_LIGHT, p.halfWidth + 2);
                    if (it.commit()) break;
                }
            }
        }
    }

    private static void lighthouses(RoadLine line, int from, int to, RoadParams p, RoadGroundProbe g, Item it) {
        if (p.mut(RoadParams.MUT_LOW_DECK)) return;
        // landings 4 samples beyond each abutment of a long wide-water run, moved at least 3 samples inside a section; a run's start
        // and end are found within reach of this section whatever its length
        for (int i = Math.max(1, from - 24); i < Math.min(line.n - 1, to + 24); i++) {
            boolean head = RoadKind.elevated(line.kind[i]) && !RoadKind.elevated(line.kind[i - 1]);
            boolean tail = RoadKind.elevated(line.kind[i]) && !RoadKind.elevated(line.kind[i + 1]);
            if (!head && !tail) continue;
            int[] rn = RoadSection.run(line, i);
            if (rn[1] < 2 * p.grandSpan || !wideWater(line, rn, p, g)) continue;
            // the first landing that takes a tower (dry, level ground beside the road), trying further inland; only the section
            // holding that landing builds it, so every section must agree on which landing it is: a pure function of the line
            if (head) { int j = landing(line, rn[0], -1, p, g); if (j >= from && j < to) tower(line, j, -1, p, g, it); }
            if (tail) { int j = landing(line, rn[0] + rn[1] - 1, 1, p, g); if (j >= from && j < to) tower(line, j, 1, p, g, it); }
        }
    }

    private static int landing(RoadLine line, int end, int dir, RoadParams p, RoadGroundProbe g) {
        for (int d = 4; d <= 40; d += 6) {   // on land beyond the abutment
            int j = inside(end + dir * d, dir);
            if (towerSite(line, j, dir, p, g) != null) return j;
        }
        for (int d = 6; d <= 96; d += 6) {   // beside the approach where it still crosses dry land (a bridge that lands on a node apron)
            int j = inside(end - dir * d, -dir);
            if (towerSite(line, j, dir, p, g) != null) return j;
        }
        return -1;
    }

    /** Tower columns {x, z, lateral} and base y, or null when the site is not dry, level ground beside a ground sample. */
    private static int[][] towerSite(RoadLine line, int j, int side, RoadParams p, RoadGroundProbe g) {
        boolean deck = false;
        for (int s = j - 1; s <= j + 1; s++) {
            if (s < 0 || s >= line.n || !RoadKind.built(line.kind[s])) return null;
            if (RoadKind.elevated(line.kind[s])) { if (overWater(line, s, g)) return null; deck = true; }
            else if (!ground(line, s, p, g)) return null;
        }
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        int[][] cs = new int[10][];
        int n = 0;
        for (int s = j - 1; s <= j + 1; s++)
            for (int l = p.halfWidth + 5; l <= p.halfWidth + 7; l++) {
                int[] c = col(line, s, side * l);
                int f = g.floor(c[0], c[1]);
                if (g.classify(c[0], f, c[1]) == RoadGroundProbe.FLUID || g.classify(c[0], f - 1, c[1]) == RoadGroundProbe.KEEP) return null;
                lo = Math.min(lo, f); hi = Math.max(hi, f);
                cs[n++] = new int[]{c[0], c[1], l};
            }
        if (hi - lo > 3 || (!deck && Math.abs(lo - line.y[j]) > 3)) return null;
        // beside a high approach the tower rises to 6 above the deck (a bridge-head light), on open land it is 10 high
        cs[9] = new int[]{lo, deck ? Math.min(lo + 90, Math.max(lo + 10, line.y[j] + 6)) : lo + 10};
        return cs;
    }

    private static void tower(RoadLine line, int j, int side, RoadParams p, RoadGroundProbe g, Item it) {
        int[][] cs = towerSite(line, j, side, p, g);
        if (cs == null) return;
        int lo = cs[9][0], top = cs[9][1];
        it.begin();
        for (int k = 0; k < 9; k++) {
            int[] c = cs[k];
            for (int yy = lo; yy < top; yy++) it.put(c[0], yy, c[1], RoadKind.OP_TOWER, c[2]);
            it.put(c[0], top, c[1], k == 4 ? RoadKind.OP_BEACON : RoadKind.OP_RAIL, c[2]);
        }
        it.commit();
    }

    private static void rest(RoadLine line, int from, int to, RoadParams p, RoadGroundProbe g, long salt, int hard, Item it) {
        if (line.ring || to - from < RoadSection.SECTION || p.restEvery < RoadSection.SECTION) return;
        int every = p.restEvery / RoadSection.SECTION, sec = from / RoadSection.SECTION;
        if (Math.floorMod(sec + (int) (salt % 7919), every) != every / 2) return;
        int a = from + 3, b = to - 4, c = (a + b) / 2;
        if (node(line, a) < 200 || node(line, b) < 200) return;
        for (int i = a; i <= b; i++) if (!ground(line, i, p, g) || Math.abs(line.y[i] - line.y[c]) > 1) return;
        int side = (sec & 1) == 0 ? 1 : -1;
        it.begin();
        for (int i = a; i <= b; i++)
            for (int l = hard + 1; l <= hard + 5; l++) pad(line, i, side, l, 3, 4, it);
        int y = line.y[c];
        double nx = -line.dz[c] * side, nz = line.dx[c] * side;
        int out = RoadKind.facing(nx, nz);   // a bench's back toward the hillside, its seat toward the road
        for (int i : new int[]{a + 2, a + 3, b - 3, b - 2}) { int[] q = col(line, i, side * (hard + 5)); it.put(q[0], line.y[i], q[1], RoadKind.OP_BENCH + out, hard + 5); }
        int[] h1 = col(line, b, side * (hard + 5)), h2 = col(line, b, side * (hard + 4));
        it.put(h1[0], line.y[b], h1[1], RoadKind.OP_HAY, hard + 5);
        it.put(h1[0], line.y[b] + 1, h1[1], RoadKind.OP_HAY, hard + 5);
        it.put(h2[0], line.y[b], h2[1], RoadKind.OP_HAY, hard + 4);
        int[] w = col(line, a, side * (hard + 5));
        it.put(w[0], line.y[a], w[1], RoadKind.OP_CAULDRON, hard + 5);
        int lp = a + 5;
        int[] q = col(line, lp, side * (hard + 1));
        it.put(q[0], line.y[lp], q[1], RoadKind.OP_LAMP_POST, hard + 1);
        it.put(q[0], line.y[lp] + 1, q[1], RoadKind.OP_LAMP_POST, hard + 1);
        it.put(q[0], line.y[lp] + 2, q[1], RoadKind.OP_LANTERN, hard + 1);
        it.commit();
    }

    private static void checkpoints(RoadLine line, int from, int to, RoadParams p, RoadGroundProbe g, int hard, Item it) {
        if (line.ring || to - from < RoadSection.SECTION) return;
        for (int end = 0; end < 2; end++) {
            int at = end == 0 ? line.first + 12 : line.last - 12;
            if (at < from || at >= to) continue;
            int a = end == 0 ? from + 4 : to - 10;
            if (end == 0 ? a < line.first + 6 : a + 5 > line.last - 6) continue;
            boolean ok = true;
            for (int i = a; i <= a + 5 && ok; i++) ok = ground(line, i, p, g) && Math.abs(line.y[i] - line.y[a]) <= 1;
            if (!ok) continue;
            int right = end == 0 ? 1 : -1, door = a + 2;
            // sandbags along both verges (a gap at the booth door), two high at the ends
            for (int side = -1; side <= 1; side += 2)
                for (int i = a; i <= a + 5; i++) {
                    if (side == right && i == door) continue;
                    if (!level(line, i, side, hard + 1, p, g)) continue;
                    int[] c = col(line, i, side * (hard + 1));
                    it.begin();
                    it.put(c[0], line.y[i], c[1], RoadKind.OP_SANDBAG, hard + 1);
                    if (i == a || i == a + 5) it.put(c[0], line.y[i] + 1, c[1], RoadKind.OP_SANDBAG, hard + 1);
                    it.commit();
                }
            // guard booth: 3x3 on a pad, walls 3 high with a door toward the road, a slab roof and a lantern hanging inside
            it.begin();
            int y = line.y[a + 2];
            for (int i = a + 1; i <= a + 3; i++)
                for (int l = hard + 2; l <= hard + 4; l++) {
                    pad(line, i, right, l, 1, 3, it);
                    int[] c = col(line, i, right * l);
                    boolean wall = i != a + 2 || l != hard + 3, doorway = i == door && l == hard + 2;
                    for (int yy = y; yy <= y + 2; yy++) if (wall && !(doorway && yy <= y + 1)) it.put(c[0], yy, c[1], RoadKind.OP_BOOTH, l);
                    it.put(c[0], y + 3, c[1], RoadKind.OP_ROOF, l);
                    if (!wall) it.put(c[0], y + 2, c[1], RoadKind.OP_LIGHT, l);
                }
            it.commit();
            // flag on a pole across the road
            int fi = a + 3;
            if (level(line, fi, -right, hard + 2, p, g)) {
                it.begin();
                int[] c = col(line, fi, -right * (hard + 2));
                for (int yy = line.y[fi]; yy <= line.y[fi] + 3; yy++) it.put(c[0], yy, c[1], RoadKind.OP_LAMP_POST, hard + 2);
                for (int l = hard + 3; l <= hard + 4; l++) {
                    int[] f = col(line, fi, -right * l);
                    it.put(f[0], line.y[fi] + 3, f[1], RoadKind.OP_FLAG, l);
                    it.put(f[0], line.y[fi] + 4, f[1], RoadKind.OP_FLAG, l);
                }
                it.commit();
            }
        }
    }

    // ---- helpers

    /** A post {@code height} blocks high at road level, one item with what goes on top (caller commits). */
    private static void post(RoadLine line, int i, int side, int lateral, int height, RoadParams p, RoadGroundProbe g, Item it) {
        if (!level(line, i, side, lateral, p, g)) { it.fail(); return; }
        int[] c = col(line, i, side * lateral);
        for (int yy = line.y[i]; yy < line.y[i] + height; yy++) it.put(c[0], yy, c[1], RoadKind.OP_LAMP_POST, lateral);
    }

    /** Ground at this column stands at road level once the road is cut: level ground, or a bank the flat shelf cuts back. */
    private static boolean level(RoadLine line, int i, int side, int lateral, RoadParams p, RoadGroundProbe g) {
        int[] c = col(line, i, side * lateral);
        int f = g.floor(c[0], c[1]), y = line.y[i];
        return f == y || (f > y && !p.mut(RoadParams.MUT_NARROW) && lateral <= p.halfWidth + p.shoulders() + p.cutWiden);
    }

    /** Levels a column to a pad at road level: cut up to {@code up} blocks of bank, fill up to {@code down} below. */
    private static void pad(RoadLine line, int i, int side, int lateral, int down, int up, Item it) {
        int[] c = col(line, i, side * lateral);
        int y = line.y[i], f = it.g.floor(c[0], c[1]);
        if (f > y + up || f < y - down) { it.fail(); return; }
        for (int yy = f; yy <= y - 2; yy++) it.put(c[0], yy, c[1], RoadKind.OP_FILL, lateral);
        for (int yy = y; yy <= Math.max(f - 1, y + 3); yy++) it.clear(c[0], yy, c[1], lateral);
        it.put(c[0], y - 1, c[1], RoadKind.OP_PAD, lateral);
    }

    /** A built ground sample outside tunnels. */
    private static boolean ground(RoadLine line, int i, RoadParams p, RoadGroundProbe g) {
        return i >= 0 && i < line.n && RoadKind.built(line.kind[i]) && !RoadKind.elevated(line.kind[i]) && !RoadSection.tunnel(line, i, p, g);
    }

    private static boolean nearPortal(RoadLine line, int i, RoadParams p, RoadGroundProbe g) {
        for (int j = Math.max(0, i - p.portalLamps); j <= Math.min(line.n - 1, i + p.portalLamps); j++) if (RoadSection.tunnel(line, j, p, g)) return true;
        return false;
    }

    /** At least grandSpan samples of the run stand over water (the run itself includes its ramps over land). */
    private static boolean wideWater(RoadLine line, int[] rn, RoadParams p, RoadGroundProbe g) {
        int w = 0;
        for (int i = rn[0]; i < rn[0] + rn[1]; i += 4) if (overWater(line, i, g)) w += 4;
        return w >= p.grandSpan;
    }

    private static boolean overWater(RoadLine line, int i, RoadGroundProbe g) {
        return g.classify(line.x[i], g.floor(line.x[i], line.z[i]), line.z[i]) == RoadGroundProbe.FLUID;
    }

    /** Samples from the nearer node (0 on a ring road). */
    static int node(RoadLine line, int i) {
        return line.ring ? 0 : Math.min(i - line.first, line.last - i);
    }

    /** Moves sample j (in direction dir) until it lies at least 3 samples inside its section on both sides. */
    private static int inside(int j, int dir) {
        int m = Math.floorMod(j, RoadSection.SECTION);
        if (m >= 3 && m <= RoadSection.SECTION - 4) return j;
        if (dir > 0) return m < 3 ? j + (3 - m) : j + (RoadSection.SECTION - m) + 3;
        return m > RoadSection.SECTION - 4 ? j - (m - (RoadSection.SECTION - 4)) : j - m - 4;
    }

    /** Column {@code lateral} blocks to the right (negative: left) of sample i. */
    static int[] col(RoadLine line, int i, int lateral) {
        double nx = -line.dz[i], nz = line.dx[i];
        return new int[]{(int) Math.round(line.x[i] + nx * lateral), (int) Math.round(line.z[i] + nz * lateral)};
    }

    static long key(int x, int y, int z) {
        return ((long) x << 38) ^ ((long) z << 12) ^ (y & 0xfff);
    }

    /** One all-or-nothing item: ops collect in a scratch list and reach the section buffer only when none met a kept block or water. */
    private static final class Item {
        final RoadGroundProbe g;
        final Set<Long> body, mine = new HashSet<>();
        int[] buf;
        final int[] cnt;
        private int mark;
        private boolean bad;

        boolean offRoads;

        Item(RoadGroundProbe g, Set<Long> body, int[] buf, int[] cnt, boolean offRoads) {
            this.g = g; this.body = body; this.buf = buf; this.cnt = cnt; this.offRoads = offRoads;
        }

        void begin() { mark = cnt[0]; bad = false; }

        void fail() { bad = true; }

        void put(int x, int y, int z, int op, int lateral) {
            if (bad) return;
            int cls = g.classify(x, y, z);
            if (cls == RoadGroundProbe.KEEP || cls == RoadGroundProbe.FLUID || body.contains(key(x, y, z)) || offRoads && g.road(x, z)) { bad = true; return; }
            add(x, y, z, op, lateral);
        }

        void clear(int x, int y, int z, int lateral) {
            if (bad) return;
            int cls = g.classify(x, y, z);
            if (cls == RoadGroundProbe.KEEP || cls == RoadGroundProbe.FLUID || body.contains(key(x, y, z))) { bad = true; return; }
            if (cls != RoadGroundProbe.AIR) add(x, y, z, RoadKind.OP_CLEAR, lateral);
        }

        private void add(int x, int y, int z, int op, int lateral) {
            if ((cnt[0] + 1) * 5 > buf.length) buf = java.util.Arrays.copyOf(buf, buf.length * 2);
            int k = cnt[0]++ * 5;
            buf[k] = x; buf[k + 1] = y; buf[k + 2] = z; buf[k + 3] = op; buf[k + 4] = lateral;
        }

        boolean commit() {
            if (bad) { cnt[0] = mark; return false; }
            for (int k = mark; k < cnt[0]; k++) { int b = k * 5; if (buf[b + 3] != RoadKind.OP_CLEAR) body.add(key(buf[b], buf[b + 1], buf[b + 2])); }
            return true;
        }
    }
}
