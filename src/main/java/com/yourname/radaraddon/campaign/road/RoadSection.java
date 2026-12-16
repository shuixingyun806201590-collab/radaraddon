package com.yourname.radaraddon.campaign.road;

import java.util.HashMap;
import java.util.Map;

/**
 * Cross-section of {@link #SECTION} centerline samples turned into block ops against the real ground: pavement (edge columns
 * sometimes broken for a worn look), shoulders, fill under the road (a retaining wall where the fill is tall), cut and
 * clearance above, bridge deck with rails and piers (GV-INT: the deck is the road width plus one column a side, pavement 5 +
 * shoulders 2 + 2 = 9, and the rails stand on the next column out, so the 5 m T-72 hull keeps 2 m a side between them; GV-2 plans with a
 * 0.75 m margin and the GV-1 driver holds a straight run within about 0.7 m). Ops are collected first and emitted only when no column touches a
 * block that must be kept (player build, block entity, protected), so a section is all-or-nothing: {@link #ops} returns false
 * and the builder marks the section blocked instead of leaving half a road through somebody's yard.
 */
public final class RoadSection {
    public static final int SECTION = 16;

    private RoadSection() {}

    /** @return false when the section must not be built (a KEEP block in its footprint); then nothing was emitted. */
    public static boolean ops(RoadLine line, int section, RoadParams p, RoadGroundProbe ground, long salt, RoadOps out) {
        int from = section * SECTION, to = Math.min(line.n, from + SECTION);
        if (from >= to) return true;
        int hw = p.halfWidth, sh = p.shoulders();
        boolean trees = !p.mut(RoadParams.MUT_NO_TREE), lift = !p.mut(RoadParams.MUT_FLOATING_PLANTS), bat = !p.mut(RoadParams.MUT_NARROW);
        // RD-10 (user 11-05 "首都的技术和思想得运用在路和铁路上 比如说主动修改地形"): a road on fill gets the capital's banks, one block down
        // for each column out, instead of a sheer wall at its shoulder; a retaining wall at the foot of a deep cut is railed on top
        boolean banks = bat && !p.mut(RoadParams.MUT_FILL_WALLS), railed = !p.mut(RoadParams.MUT_BARE_RETAIN);
        // column -> {lateral, y, kind, sampleIndex, x, z}
        Map<Long, int[]> cols = cachedColumns(line, section, p);
        // RD-7 (user 11-03 screenshot: step slabs replaced by flowers, stray slabs on the grass, none where a bridge meets the road):
        // the footprints of neighbouring sections overlap (soft columns reach 20 out, a section is 16 samples long) and the builder
        // lays sections one after the other, so whichever came later overwrote the other's columns: a clear, a verge flower or
        // topsoil over the slab, one sample's pavement over another's. Each column is now laid by one section only, the one whose
        // sample is nearest (lowest lateral, ties to the lower section index), the same answer from every section of the road.
        Map<Long, int[]> best = owners(line, section, cols, p);
        boolean own = !p.mut(RoadParams.MUT_SECTION_OVERLAP), steps = !p.mut(RoadParams.MUT_OVERHANG);
        // RD-8 (user 11-03 "把路口两条路高度不同的台阶也做了"): where the hard widths of two roads meet, one of them lays the column
        // ({@link RoadLevels#rank}: a lane before a shoulder, then the nearer centerline, then the lower edge id), so each junction
        // column ends at one road's height whatever the build order and step slabs are placed across the seam too. The other road
        // leaves the column alone once the winner's section is done; until then it lays it itself (provisional, no slab) and the
        // winner replaces it later: a junction never waits on a road that may yet be re-planned elsewhere.
        boolean merge = !p.mut(RoadParams.MUT_NO_JUNCTION_MERGE);
        int self = ground.edge();
        long[] near = new long[8];
        // RD-3 tunnels: a ground sample with tunnelCover blocks of earth over its clearance (majority of 5 samples, so the bore does not
        // flicker); the first and last tunnel samples carry the portal
        boolean[] tun = new boolean[to - from + 4];
        for (int j = 0; j < tun.length; j++) tun[j] = tunnel(line, from - 2 + j, p, ground);
        int[] buf = new int[64 * 5];
        int n = 0;
        int[] cnt = new int[1];
        int ps = Math.max(4, p.pierSpacing);
        for (int[] c : cols.values()) {
            int lateral = c[0], y = c[1], x = c[4], z = c[5];
            if (own && best.get(key(x, z))[6] != section) continue;   // a neighbouring section lays this column
            byte k = (byte) c[2];
            int i = c[3];
            boolean elevated = RoadKind.elevated(k);
            int hard = elevated ? hw + 3 : hw + sh;
            // RD-8: another road's hard width covers this column within clearance of this road's height: the better-ranked road
            // lays it. "last": this road holds it once every road is built; "over": the top body block of a column another road
            // laid here first (cleared away even where the ground probe still reads air: offline the scene does not know it)
            boolean last = true;
            int over = Integer.MIN_VALUE;
            if (merge && lateral <= hard) {
                long me = RoadLevels.rank(drivable(c, hw), lateral, self);
                boolean yield = false;
                for (int j = 0, nn = ground.others(x, z, near); j < nn; j++) {
                    int oy = RoadLevels.y(near[j]);
                    if (Math.abs(oy - y) > p.clearance) continue;   // far above or below (a deck over the road): both stand
                    if (RoadLevels.rank(near[j], p) < me) { last = false; yield |= RoadLevels.built(near[j]); }
                    else over = Math.max(over, oy - 1);
                }
                if (yield) continue;   // the winner's section is done: its column stands here
            }
            int fr = ground.floor(x, z);
            // The sampled centreline can miss a shallow bend under a shoulder. Continue
            // the deck over that column instead of running the bank down through the water.
            boolean overStream = fr <= y - 2 && ground.classify(x, fr, z) == RoadGroundProbe.FLUID;
            if (overStream && lateral > hard) continue;
            int top = Math.max(y + p.clearance - 1, elevated ? y : Math.min(fr - 1, y + (p.mut(RoadParams.MUT_OVERHANG) ? 2 * p.cutLimit + p.clearance : p.openCutMax)));
            int m = i % ps;
            // RD-7: a half slab on the low side of a one-block step between two drivable columns of this road (a bridge deck and its
            // ramps included), decided column by column instead of from the samples on either side. RD-8: also across a junction
            // seam, against whichever road holds the neighbouring column in the end; a column held only provisionally gets none.
            // (The mutation: RD-7's junctions, no slab where another road's hard width covers either column.)
            boolean slab = steps && !p.mut(RoadParams.MUT_SAMPLE_STEPS) && drivable(c, hw)
                    && (merge ? last && rises(best, x, z, y, p, ground, self, near) : !ground.otherHard(x, z) && rises(best, x, z, y, hw, ground));
            if (!elevated && i - from + 2 >= 0 && i - from + 2 < tun.length && tun[i - from + 2]) {
                boolean portal = i - from + 1 < 0 || !tun[i - from + 1] || i - from + 3 >= tun.length || !tun[i - from + 3];
                cnt[0] = n;
                buf = tunnel(x, y, z, fr, lateral, i, portal, slab, p, ground, salt, buf, cnt, lift);
                if (buf == null) return false;
                n = cnt[0];
                continue;
            }
            if (lateral > hard) {
                // soft column: batter cut back from a high bank, then trees; a KEEP block only drops this column
                int mark = n;
                boolean keep = false;
                int k2 = lateral - hard;
                int cleared = Integer.MIN_VALUE; // highest y removed down to the real ground (plants on it go too)
                int bank = Integer.MIN_VALUE;
                boolean wall = false;
                // RD-7: on another road's pavement or shoulders (a junction) this road only fells trees: its batter, retaining wall,
                // topsoil and verge plants dug into or grew on the other road's surface
                boolean other = own && ground.otherHard(x, z);
                if (!elevated && bat && !other && k2 <= p.cutWiden + p.batterCols()) {
                    // RD-3 round 9: at the foot of a deep cut a retaining wall stands behind the flat shelf, the batter starts on its top
                    int kk = k2 - p.cutWiden;
                    boolean retain = !p.mut(RoadParams.MUT_PLAIN) && kk >= 1 && fr - y > p.retainDepth;
                    bank = kk <= 0 ? y : retain ? y + p.retainHeight + (kk == 1 ? 0 : p.bankRise(kk - 1)) : y + p.bankRise(kk);
                    // RD-10: the wall rises one more, level with the first step behind it, and carries a railing (cleared above that)
                    if (retain && kk == 1 && railed) bank = y + p.retainHeight + 2;
                    int cap = Math.min(fr - 1, y + (p.mut(RoadParams.MUT_OVERHANG) ? 2 * p.cutLimit + p.clearance : p.openCutMax));
                    if (retain && kk == 1) {
                        wall = true;
                        for (int yy = y; yy < y + p.retainHeight + (railed ? 1 : 0) && !keep; yy++) {
                            int cls = ground.classify(x, yy, z);
                            if (cls == RoadGroundProbe.KEEP || cls == RoadGroundProbe.FLUID) keep = true;
                            else buf = add(buf, n++, x, yy, z, RoadKind.OP_RETAIN, lateral);
                        }
                        if (railed && !keep) {
                            int cls = ground.classify(x, y + p.retainHeight + 1, z);
                            if (cls == RoadGroundProbe.KEEP) keep = true;
                            else buf = add(buf, n++, x, y + p.retainHeight + 1, z, RoadKind.OP_RAIL, lateral);
                        }
                    }
                    for (int yy = bank; yy <= cap && !keep; yy++) {
                        int cls = ground.classify(x, yy, z);
                        if (cls == RoadGroundProbe.KEEP) keep = true;
                        else if (cls != RoadGroundProbe.AIR && cls != RoadGroundProbe.FLUID) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
                    }
                    if (bank <= cap && cap == fr - 1) cleared = cap;
                }
                // RD-10: the embankment's bank: its face one block down for each column out from the shoulders' tops round it (the
                // capital's envelope, CityEarthworks: the highest of the nearby samples' shoulders less the distance), filled up from
                // the ground, topsoil on its face (fill where the face lies under water); never on another road's hard width
                int face = banks && !elevated && !other ? bankFace(line, i, x, z, hw + sh, ground) : Integer.MIN_VALUE;
                // where no bank reaches this column (a road along a cliff, a dip closed at its rim, water beside the road) the column
                // outside the shoulder is a wall up to the road with a railing on it: the road on fill stands like a bridge, 9 wide
                // between its railings (the shoulder inside is walled by the same test: CampaignRoads' column owners may differ)
                // (a face of 2 blocks too, the road's top one over the ground's first free cell: user 11-12 real-ground bench, a road
                // along a shore whose bank met the water first stood with a bare face 2 high over the strip of dry shore; it took 4)
                // (and where the bank's face here, the first column out, lies more than one under the road's top or under this column's
                // ground: a bank from a farther sample, the near ones' met the ground at once - user 11-12 river bench, a shoulder 3 over
                // the bank or the ground beside it, bare)
                if (!keep && !elevated && banks && !other && k2 == 1 && y - 1 - fr >= (p.mut(RoadParams.MUT_SHORE_FACE) ? 3 : 1)
                        && (face == Integer.MIN_VALUE || !p.mut(RoadParams.MUT_SHORT_BANK) && (face < fr || face < y - 2))) {
                    for (int yy = Math.max(ground.minY(), fr); yy <= y - 1 && !keep; yy++) {
                        int cls = ground.classify(x, yy, z);
                        if (cls == RoadGroundProbe.KEEP) keep = true;
                        else buf = add(buf, n++, x, yy, z, RoadKind.OP_WALL, lateral);
                    }
                    if (!keep) {
                        int cls = ground.classify(x, y, z);
                        if (cls == RoadGroundProbe.KEEP) keep = true;
                        else buf = add(buf, n++, x, y, z, RoadKind.OP_RAIL, lateral);
                    }
                    face = Integer.MIN_VALUE;
                }
                if (!keep && !elevated && banks && !other && fr <= face) {
                    boolean wet = ground.classify(x, face + 1, z) == RoadGroundProbe.FLUID;
                    for (int yy = Math.max(ground.minY(), fr); yy <= face && !keep; yy++) {
                        int cls = ground.classify(x, yy, z);
                        if (cls == RoadGroundProbe.KEEP) keep = true;
                        else buf = add(buf, n++, x, yy, z, yy == face && !wet ? RoadKind.OP_TOPSOIL : RoadKind.OP_FILL, lateral);
                    }
                    // user 11-12 real-ground bench: the bank's edge over ground falling away faster than it (an island's 1:3 slope
                    // across a bend: no bank there) is railed, as a wall the bank cannot meet the ground from is
                    if (!keep && !p.mut(RoadParams.MUT_SHORT_BANK) && bankEdge(line, i, x, z, hw + sh, ground, face)) {
                        int cls = ground.classify(x, face + 1, z);
                        if (cls == RoadGroundProbe.AIR || cls == RoadGroundProbe.PLANT) buf = add(buf, n++, x, face + 1, z, RoadKind.OP_RAIL, lateral);
                    }
                }
                if (!keep && lift && cleared != Integer.MIN_VALUE) { cnt[0] = n; int[] b = plants(ground, x, cleared + 1, z, buf, cnt, lateral); if (b == null) keep = true; else { buf = b; n = cnt[0]; } }
                // RD-3 round 9 (user: verge greening): cut ground gets its topsoil back and now and then a plant
                if (!keep && cleared != Integer.MIN_VALUE && !wall && !p.mut(RoadParams.MUT_PLAIN) && ground.classify(x, bank - 1, z) == RoadGroundProbe.NATURAL) {
                    buf = add(buf, n++, x, bank - 1, z, RoadKind.OP_TOPSOIL, lateral);
                    if (hash(x, z, salt ^ 0x5eedL) % Math.max(1, p.vergePlants) == 0) buf = add(buf, n++, x, bank, z, RoadKind.OP_VERGE_PLANT, lateral);
                }
                if (!keep && trees && k2 <= p.treeReach) {
                    for (int yy = Math.min(fr, y); yy <= Math.max(fr, y) + p.treeHeight; yy++)
                        if (ground.tree(x, yy, z)) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
                }
                if (keep) n = mark;
                continue;
            }
            if (elevated && lateral > hw) {
                // bridge shoulders and one more column are decked (9-wide deck); the outermost column carries the rail
                int cls = ground.classify(x, y - 1, z);
                if (cls == RoadGroundProbe.KEEP) return false;
                buf = add(buf, n++, x, y - 1, z, RoadKind.OP_DECK, lateral);
                if (lateral <= hw + 2) { // RD-3: a tall arch bridge's piers and arch ring span the shoulders too; abutments the whole deck
                    cnt[0] = n;
                    buf = under(line, i, x, z, y, fr, lateral, p, ground, buf, cnt);
                    if (buf == null) return false;
                    n = cnt[0];
                }
                int[] rn = run(line, i);
                boolean tr = truss(rn, p);
                // RD-5: where another road's deck or pavement runs (a branch sharing a bridge) the rail column is deck, kept clear
                boolean rail = lateral == hw + 3 && (p.mut(RoadParams.MUT_RAIL_ON_ROAD) || !ground.otherRoad(x, z));
                if (rail && tr) {
                    // RD-3 truss panel: bottom chord on the deck edge, a vertical every 4 samples, N-pattern diagonals, bowed top chord
                    int tm = spanPos(i, rn, p.trussSpan), th = trussHeight(tm, p.trussSpan), d = tm % 4;
                    for (int yy = y; yy <= y + th; yy++) {
                        int op;
                        if (yy == y || yy == y + th) op = RoadKind.OP_TRUSS_CHORD;
                        else if (d == 0) op = RoadKind.OP_TRUSS_WEB;
                        else if (yy == y + (int) Math.round(((tm / 4) % 2 == 0 ? d : 4 - d) * th / 4.0)) op = RoadKind.OP_TRUSS_WEB;
                        else continue;
                        cls = ground.classify(x, yy, z);
                        if (cls == RoadGroundProbe.KEEP) return false;
                        buf = add(buf, n++, x, yy, z, op, lateral);
                    }
                } else if (rail) {
                    cls = ground.classify(x, y, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    if (m == 0) { // RD-3: a post with a lantern over every pier
                        buf = add(buf, n++, x, y, z, RoadKind.OP_POST, lateral);
                        cls = ground.classify(x, y + 1, z);
                        if (cls == RoadGroundProbe.KEEP) return false;
                        buf = add(buf, n++, x, y + 1, z, RoadKind.OP_LANTERN, lateral);
                    } else buf = add(buf, n++, x, y, z, RoadKind.OP_RAIL, lateral);
                } else {
                    for (int yy = y; yy <= top; yy++) {
                        cls = ground.classify(x, yy, z);
                        if (cls == RoadGroundProbe.KEEP) return false;
                        if (cls != RoadGroundProbe.AIR || yy <= over) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
                    }
                    if (slab) buf = add(buf, n++, x, y, z, RoadKind.OP_STEP_SLAB, lateral);
                    if (tr && spanPos(i, rn, p.trussSpan) % 8 == 4) buf = add(buf, n++, x, y + trussHeight(spanPos(i, rn, p.trussSpan), p.trussSpan), z, RoadKind.OP_TRUSS_CHORD, lateral); // overhead bracing
                    if (!tr && lateral == hw + 2 && (y - 2 - fr > p.abutment || ground.classify(x, y - 2, z) == RoadGroundProbe.FLUID || ground.classify(x, fr, z) == RoadGroundProbe.FLUID)) { // RD-3: cornice under the deck edge, its full back toward the road
                        cls = ground.classify(x, y - 2, z);
                        if (cls == RoadGroundProbe.AIR) buf = add(buf, n++, x, y - 2, z, RoadKind.OP_STAIR_TOP + RoadKind.facing(line.x[i] - x, line.z[i] - z), lateral);
                    }
                }
            } else if (lateral <= hw) {
                // clearance and cut above the pavement
                for (int yy = y; yy <= top; yy++) {
                    int cls = ground.classify(x, yy, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    if (cls != RoadGroundProbe.AIR || yy <= over) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
                }
                if (elevated) {
                    buf = add(buf, n++, x, y - 1, z, RoadKind.OP_DECK, lateral);
                    if (slab) buf = add(buf, n++, x, y, z, RoadKind.OP_STEP_SLAB, lateral);
                    int[] rn = run(line, i);
                    if (truss(rn, p) && spanPos(i, rn, p.trussSpan) % 8 == 4) { // RD-3: truss cross beam over the road
                        int bh = y + trussHeight(spanPos(i, rn, p.trussSpan), p.trussSpan);
                        if (ground.classify(x, bh, z) == RoadGroundProbe.KEEP) return false;
                        buf = add(buf, n++, x, bh, z, RoadKind.OP_TRUSS_CHORD, lateral);
                    }
                    cnt[0] = n;
                    buf = under(line, i, x, z, y, fr, lateral, p, ground, buf, cnt);
                    if (buf == null) return false;
                    n = cnt[0];
                } else {
                    // A raised approach over a wet margin gets a free span under the road.
                    for (int yy = Math.max(ground.minY(), fr); !overStream && yy <= y - 2; yy++) {
                        int cls = ground.classify(x, yy, z);
                        if (cls == RoadGroundProbe.KEEP) return false;
                        buf = add(buf, n++, x, yy, z, RoadKind.OP_FILL, lateral);
                    }
                    int cls = ground.classify(x, y - 1, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    boolean edge = lateral == hw ? hash(x, z, salt) % 10 < 4 : lateral == hw - 1 && hash(x, z, salt) % 10 == 0;
                    buf = add(buf, n++, x, y - 1, z, pave(line, i, lateral, edge, p), lateral);
                    if (p.mut(RoadParams.MUT_SAMPLE_STEPS) ? steps && step(line, i, y) : slab) buf = add(buf, n++, x, y, z, RoadKind.OP_STEP_SLAB, lateral);
                }
                if (lift && !elevated && top == fr - 1) { cnt[0] = n; buf = plants(ground, x, top + 1, z, buf, cnt, lateral); if (buf == null) return false; n = cnt[0]; }
                if (trees) for (int yy = top + 1; yy <= y + p.treeHeight; yy++) if (ground.tree(x, yy, z)) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
            } else if (!elevated) {
                // shoulder column: vegetation cleared, a bank opened to the sky like the pavement (RD-3 round 6, screenshot: only the
                // road-level layer was cut and the bank hung over the drain), fill or wall below when the road stands proud
                boolean one = p.mut(RoadParams.MUT_SHORT_BATTER);
                int shoulderTop = one ? Math.min(top, y + 1) : top;
                for (int yy = y; yy <= shoulderTop; yy++) {
                    int cls = ground.classify(x, yy, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    if (cls == RoadGroundProbe.PLANT || (cls == RoadGroundProbe.NATURAL && (yy == y || !one)) || (cls == RoadGroundProbe.AIR && yy <= over)) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
                }
                if (fr <= y) {
                    if (overStream) {
                        if (ground.classify(x, y-1, z) == RoadGroundProbe.KEEP) return false;
                        buf = add(buf, n++, x, y-1, z, RoadKind.OP_SHOULDER, lateral);
                        continue;
                    }
                    int fillHeight = y - 1 - fr;
                    // RD-10: banked from outside unless the column out there is another road's (a junction: the wall as before)
                    boolean walled = fillHeight >= 3 && (!banks || outerRoad(line, i, x, z, ground) || outerBank(line, i, x, z, hw + sh, ground) == Integer.MIN_VALUE);
                    int op = walled ? RoadKind.OP_WALL : RoadKind.OP_FILL;
                    for (int yy = Math.max(ground.minY(), fr); yy <= y - 2; yy++) {
                        int cls = ground.classify(x, yy, z);
                        if (cls == RoadGroundProbe.KEEP) return false;
                        buf = add(buf, n++, x, yy, z, op, lateral);
                    }
                    int cls = ground.classify(x, y - 1, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    buf = add(buf, n++, x, y - 1, z, walled ? RoadKind.OP_WALL : RoadKind.OP_SHOULDER, lateral);
                } else if (fr > y + 1) {
                    // cut bank beside the road: a drain at road level keeps the face tidy
                    int cls = ground.classify(x, y - 1, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    buf = add(buf, n++, x, y - 1, z, RoadKind.OP_DRAIN, lateral);
                }
                if (lift && (one ? fr == y + 1 : fr > y && shoulderTop >= fr - 1)) { cnt[0] = n; buf = plants(ground, x, fr, z, buf, cnt, lateral); if (buf == null) return false; n = cnt[0]; }
                if (trees) for (int yy = shoulderTop + 1; yy <= y + p.treeHeight; yy++) if (ground.tree(x, yy, z)) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
            }
        }
        // RD-3 (desert screenshot: sand fell into the cut and buried the road): a falling block left directly over the highest block a
        // column clears is replaced by fill (sandstone / cobble by biome), so nothing drops onto the road later
        if (!p.mut(RoadParams.MUT_NARROW)) {
            Map<Long, int[]> top = new HashMap<>();
            java.util.Set<Long> placed = new java.util.HashSet<>();
            for (int k = 0; k < n; k++) {
                int x = buf[k * 5], y = buf[k * 5 + 1], z = buf[k * 5 + 2];
                placed.add(((long) x << 38) ^ ((long) z << 12) ^ (y & 0xfff));
                if (buf[k * 5 + 3] != RoadKind.OP_CLEAR) continue;
                long key = ((long) x << 32) ^ (z & 0xffffffffL);
                int[] t = top.get(key);
                if (t == null || y > t[1]) top.put(key, new int[]{x, y, z, buf[k * 5 + 4]});
            }
            for (int[] t : top.values()) {
                int x = t[0], y = t[1] + 1, z = t[2];
                if (!placed.contains(((long) x << 38) ^ ((long) z << 12) ^ (y & 0xfff)) && ground.falls(x, y, z)) buf = add(buf, n++, x, y, z, RoadKind.OP_FILL, t[3]);
            }
        }
        // RD-3 round 9: roadside dressing; an item that meets a kept block is left out, never the section
        cnt[0] = n;
        buf = RoadDressing.dress(line, from, to, p, ground, salt, buf, cnt);
        n = cnt[0];
        for (int k = 0; k < n; k++) out.op(buf[k * 5], buf[k * 5 + 1], buf[k * 5 + 2], buf[k * 5 + 3], buf[k * 5 + 4]);
        return true;
    }

    /**
     * RD-10: the face of a road's bank at (x, z): the highest, over the ground samples near sample i, of their shoulder's top (y - 1)
     * less how many columns (x, z) lies beyond their hard width - so where the road steps down a block between two samples the bank
     * steps with it, never two at once. The same answer whichever section lays the column (it depends on the line only).
     */
    static int bankFace(RoadLine line, int i, int x, int z, int hard, RoadGroundProbe ground) {
        int face = Integer.MIN_VALUE, w = hard + BANK_REACH;
        for (int j = Math.max(0, i - w); j < Math.min(line.n, i + w + 1); j++) {
            if (RoadKind.elevated(line.kind[j]) || !RoadKind.built(line.kind[j])) continue;
            int k = (int) Math.round(Math.hypot(x - line.x[j], z - line.z[j])) - hard;
            if (k < 1 || line.y[j] - 1 - k <= face) continue;
            int meet = bankMeets(line, j, side(line, j, x, z), ground, hard);
            if (meet >= 0 && k <= meet) face = line.y[j] - 1 - k;
        }
        return face;
    }

    /**
     * User 11-12: a bank column at (x, z), its face at {@code face}, stands at the bank's edge over a drop: a neighbour farther from
     * sample i's centreline lies 2 or more lower (3 by water: a quay's edge) - no bank there, one filling nothing (its ground, its
     * water's surface counting), or one whose face is 2 lower (a farther sample's: the near one's bank met the ground).
     */
    static boolean bankEdge(RoadLine line, int i, int x, int z, int hard, RoadGroundProbe ground, int face) {
        double d0 = Math.hypot(x - line.x[i], z - line.z[i]);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int nx = x + d[0], nz = z + d[1];
            if (Math.hypot(nx - line.x[i], nz - line.z[i]) <= d0 || !ground.loaded(nx, nz) || ground.road(nx, nz)) continue;   // inward, unknown, a road
            int f = ground.floor(nx, nz), top = f;
            while (top < f + 64 && ground.classify(nx, top, nz) == RoadGroundProbe.FLUID) top++;
            int fn = bankFace(line, i, nx, nz, hard, ground);
            int laid = fn != Integer.MIN_VALUE && fn >= f ? fn : top - 1;          // its bank's face, or its ground (the water's surface)
            if (face - laid >= (top > f ? 3 : 2)) return true;                     // no bank there, one that fills nothing, or one 2 lower
        }
        return false;
    }

    /** RD-10: which side of sample i's centreline (x, z) lies on: 0 along its left normal (-dz, dx), 1 the other. */
    static int side(RoadLine line, int i, int x, int z) {
        return (x - line.x[i]) * -line.dz[i] + (z - line.z[i]) * line.dx[i] >= 0 ? 0 : 1;
    }

    /** RD-10: a bank from sample j's shoulder on this side meets the ground within BANK_REACH columns. */
    static boolean bankFits(RoadLine line, int j, int side, RoadGroundProbe ground, int hard) {
        return bankMeets(line, j, side, ground, hard) >= 0;
    }

    /**
     * RD-10: how many columns beyond its hard width a bank from sample j's shoulder on this side runs before it meets the ground (the
     * ground's top at or over the bank's face, out along the normal), -1 when not within BANK_REACH: the bank is laid that far and no
     * farther. Kept per line and sample (it depends on the line and the ground only).
     */
    static int bankMeets(RoadLine line, int j, int side, RoadGroundProbe ground, int hard) {
        if (line.bankFit == null || line.bankFit.length != 2 * line.n) line.bankFit = new byte[2 * line.n];
        byte c = line.bankFit[2 * j + side];
        if (c != 0) return c - 2;
        double sg = side == 0 ? 1 : -1, nx = -line.dz[j] * sg, nz = line.dx[j] * sg;
        int meet = -1;
        for (int k = 0; k <= BANK_REACH && meet < 0; k++) {
            int px = (int) Math.round(line.x[j] + nx * (hard + k)), pz = (int) Math.round(line.z[j] + nz * (hard + k)), f = ground.floor(px, pz);
            if (f - 1 >= line.y[j] - 1 - k) meet = k;
            else if (ground.classify(px, f, pz) == RoadGroundProbe.FLUID) break;   // water first: the road is walled and railed there, as the capital's shores
        }
        line.bankFit[2 * j + side] = (byte) (meet + 2);
        return meet;
    }

    /** RD-10: how far out a bank reaches (a fill is at most fillLimit high; a causeway's bank runs on into the water). */
    public static final int BANK_REACH = 20;

    /** RD-10: the bank's face at the column just outside (x, z), away from sample i's centreline (MIN_VALUE: no bank reaches it). */
    private static int outerBank(RoadLine line, int i, int x, int z, int hard, RoadGroundProbe ground) {
        double dx = x - line.x[i], dz = z - line.z[i], l = Math.hypot(dx, dz);
        if (l < 0.5) return Integer.MIN_VALUE;
        return bankFace(line, i, (int) Math.round(x + dx / l), (int) Math.round(z + dz / l), hard, ground);
    }

    /** RD-10: the column just outside (x, z), away from sample i's centreline, lies on another road's hard width. */
    private static boolean outerRoad(RoadLine line, int i, int x, int z, RoadGroundProbe ground) {
        double dx = x - line.x[i], dz = z - line.z[i], l = Math.hypot(dx, dz);
        if (l < 0.5) return false;
        return ground.otherHard((int) Math.round(x + dx / l), (int) Math.round(z + dz / l));
    }

    /**
     * The columns one section lays: column -> {lateral, y, kind, sampleIndex, x, z}, each from the sample with the lowest lateral.
     * Depends on that section's samples only (RD-7: every section of the road computes the same map for a neighbour).
     */
    static Map<Long, int[]> columns(RoadLine line, int section, RoadParams p) {
        Map<Long, int[]> cols = new HashMap<>();
        int from = section * SECTION, to = Math.min(line.n, from + SECTION);
        int hw = p.halfWidth, sh = p.shoulders();
        boolean trees = !p.mut(RoadParams.MUT_NO_TREE), bat = !p.mut(RoadParams.MUT_NARROW);
        // user 11-12 real-ground bench: at a tie the sample that lays the column as road body (a deck to its rails, pavement and
        // shoulders) takes it from one for which it is soft ground: where a viaduct began at a bend a ground sample took its deck's
        // outer row (5 from both) and laid nothing there, a hole in the deck
        int[] tie = p.mut(RoadParams.MUT_SOFT_TIE) ? null : new int[]{hw + 3, hw + sh};
        for (int i = Math.max(0, from); i < to; i++) {
            byte k = line.kind[i];
            if (!RoadKind.built(k)) continue;
            double nx = -line.dz[i], nz = line.dx[i];
            // hard footprint: bridges 9-wide deck + a rail column each side, ground roads pavement + shoulders (RD-3: + verge);
            // soft footprint beyond it (RD-3): stepped batter and felled trees, skipped column by column instead of blocking the section
            int hard = RoadKind.elevated(k) ? hw + 3 : hw + sh;
            int soft = hard + (RoadKind.elevated(k) ? (trees ? p.treeReach : 0) : Math.max(bat ? p.cutWiden + p.batterCols() : 0, trees ? p.treeReach : 0));
            for (int l = -soft; l <= soft; l++) {
                int x = (int) Math.round(line.x[i] + nx * l), z = (int) Math.round(line.z[i] + nz * l);
                put(cols, x, z, Math.abs(l), line.y[i], k, i, tie);
            }
        }
        // close gaps on curves: a pavement column's 4-neighbours become at least shoulder; RD-3: on a bridge the whole deck (holes in
        // the outer deck on curves, screenshot 10-30). RD-10: on a bridge twice — a 45° bend over five samples (the strait truss into its
        // east viaduct) left holes two columns from any cross-section's deck column on the outer side: the deck columns the first pass
        // added fill on in the second
        for (int pass = 0; pass < (p.mut(RoadParams.MUT_DECK_ONE_PASS) ? 1 : 2); pass++)
            for (int[] c : cols.values().toArray(new int[0][])) {
                if (c[0] > (RoadKind.elevated((byte) c[2]) ? hw + 2 : hw) || pass > 0 && !RoadKind.elevated((byte) c[2])) continue;
                int x = c[4], z = c[5];
                put(cols, x + 1, z, c[0] + 1, c[1], (byte) c[2], c[3], tie);
                put(cols, x - 1, z, c[0] + 1, c[1], (byte) c[2], c[3], tie);
                put(cols, x, z + 1, c[0] + 1, c[1], (byte) c[2], c[3], tie);
                put(cols, x, z - 1, c[0] + 1, c[1], (byte) c[2], c[3], tie);
            }
        // RD-3 round 6 (screenshot: pillars left in a cut): rounded cross-sections of a diagonal road miss columns beyond the
        // pavement too, and at a section end a far sample of the curve may hold a column with a big lateral: every column is at most
        // its neighbour's lateral + 1 (two passes: steep diagonals miss two columns side by side)
        for (int pass = 0; pass < 2 && !p.mut(RoadParams.MUT_SHORT_BATTER); pass++)
            for (int[] c : cols.values().toArray(new int[0][])) {
                if (c[0] <= hw || RoadKind.elevated((byte) c[2])) continue;
                int x = c[4], z = c[5], l = c[0] + 1, y = c[1], i = c[3];
                byte k = (byte) c[2];
                put(cols, x + 1, z, l, y, k, i, tie);
                put(cols, x - 1, z, l, y, k, i, tie);
                put(cols, x, z + 1, l, y, k, i, tie);
                put(cols, x, z - 1, l, y, k, i, tie);
            }
        return cols;
    }

    /**
     * RD-7: {@link #columns} through a small cache of the last maps built on this thread. Each section asks for its neighbours' maps
     * as well (about six at 0.35 ms each); the builder and the verifier walk an edge's sections in order, so most are asked for
     * again by the next section. Bounded (16 maps, about 1.5 MB); the maps are only read.
     */
    static Map<Long, int[]> cachedColumns(RoadLine line, int section, RoadParams p) {
        RoadColumnCache c = COLUMNS.get();
        long sig = columnSig(p);
        for (int k = 0; k < RoadColumnCache.SIZE; k++) if (c.line[k] == line && c.section[k] == section && c.sig[k] == sig) return c.map[k];
        Map<Long, int[]> m = columns(line, section, p);
        c.line[c.next] = line; c.section[c.next] = section; c.sig[c.next] = sig; c.map[c.next] = m;
        c.next = (c.next + 1) % RoadColumnCache.SIZE;
        return m;
    }

    /** The parameters {@link #columns} depends on (RD-8: also the key of {@link RoadGraph#levels}). */
    static long columnSig(RoadParams p) {
        return p.halfWidth | (long) p.shoulders() << 8 | (long) p.treeReach << 16 | (long) p.cutWiden << 24 | (long) p.batterCols() << 32
                | (p.mut(RoadParams.MUT_NO_TREE) ? 1L << 48 : 0) | (p.mut(RoadParams.MUT_NARROW) ? 1L << 49 : 0) | (p.mut(RoadParams.MUT_SHORT_BATTER) ? 1L << 50 : 0)
                | (p.mut(RoadParams.MUT_DECK_ONE_PASS) ? 1L << 51 : 0) | (p.mut(RoadParams.MUT_SOFT_TIE) ? 1L << 52 : 0);
    }

    /** Top-level holder (project rule: data the tick path uses is a top-level class). */
    private static final ThreadLocal<RoadColumnCache> COLUMNS = ThreadLocal.withInitial(RoadColumnCache::new);

    /** Farthest a section's column can lie from one of its samples (cross-section, curve-gap pass, two batter passes, rounding). */
    static int columnReach(RoadParams p) {
        int ground = p.halfWidth + p.shoulders() + Math.max(p.mut(RoadParams.MUT_NARROW) ? 0 : p.cutWiden + p.batterCols(), p.mut(RoadParams.MUT_NO_TREE) ? 0 : p.treeReach);
        int deck = p.halfWidth + 3 + (p.mut(RoadParams.MUT_NO_TREE) ? 0 : p.treeReach);
        return Math.max(ground, deck) + 4;
    }

    /**
     * RD-7: per column of this section (and one column round it) the entry {lateral, y, kind, sampleIndex, x, z, section} of the
     * section that lays it: the lowest lateral over every section of the line whose footprint can reach it (the neighbours; on a
     * hairpin or where a ring road closes, sections further along too), ties to the lower section index. Geometry only (no ground
     * probe), so each section gives the same answer for a shared column, whatever order the builder lays them in.
     */
    static Map<Long, int[]> owners(RoadLine line, int section, Map<Long, int[]> cols, RoadParams p) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int[] c : cols.values()) { minX = Math.min(minX, c[4]); maxX = Math.max(maxX, c[4]); minZ = Math.min(minZ, c[5]); maxZ = Math.max(maxZ, c[5]); }
        Map<Long, int[]> best = new HashMap<>(cols.size() * 2);
        if (cols.isEmpty()) return best;
        minX--; maxX++; minZ--; maxZ++;   // the slab rule asks for the 4-neighbours of this section's columns
        int r = columnReach(p), sections = line.sections(SECTION);
        for (int t = 0; t < sections; t++) {
            Map<Long, int[]> m = cols;
            if (t != section) {
                int sx0 = Integer.MAX_VALUE, sx1 = Integer.MIN_VALUE, sz0 = Integer.MAX_VALUE, sz1 = Integer.MIN_VALUE;
                for (int i = t * SECTION, e = Math.min(line.n, i + SECTION); i < e; i++) {
                    if (!RoadKind.built(line.kind[i])) continue;
                    sx0 = Math.min(sx0, line.x[i]); sx1 = Math.max(sx1, line.x[i]); sz0 = Math.min(sz0, line.z[i]); sz1 = Math.max(sz1, line.z[i]);
                }
                if (sx0 == Integer.MAX_VALUE || sx0 - r > maxX || sx1 + r < minX || sz0 - r > maxZ || sz1 + r < minZ) continue;
                m = cachedColumns(line, t, p);
            }
            for (int[] c : m.values()) {
                if (c[4] < minX || c[4] > maxX || c[5] < minZ || c[5] > maxZ) continue;
                long k = key(c[4], c[5]);
                int[] b = best.get(k);
                if (b == null || c[0] < b[0]) best.put(k, new int[]{c[0], c[1], c[2], c[3], c[4], c[5], t});
            }
        }
        return best;
    }

    /** A column vehicles drive on: pavement of a ground road (tunnel bores included), a bridge deck between its rails. */
    static boolean drivable(int[] c, int hw) {
        return c != null && c[0] <= (RoadKind.elevated((byte) c[2]) ? hw + 2 : hw);
    }

    /**
     * RD-8: a 4-neighbour of the column is drivable one block higher (pavement or deck top at y + 1) once every road is built: in
     * the column laid there by this road or, at a junction, by the road that wins it ({@link RoadLevels#rank}; roads more than
     * clearance above or below are not part of the junction). {@code buf} is scratch for {@link RoadGroundProbe#others}.
     */
    static boolean rises(Map<Long, int[]> best, int x, int z, int y, RoadParams p, RoadGroundProbe ground, int self, long[] buf) {
        return higher(best, x + 1, z, y, p, ground, self, buf) || higher(best, x - 1, z, y, p, ground, self, buf)
                || higher(best, x, z + 1, y, p, ground, self, buf) || higher(best, x, z - 1, y, p, ground, self, buf);
    }

    private static boolean higher(Map<Long, int[]> best, int nx, int nz, int y, RoadParams p, RoadGroundProbe ground, int self, long[] buf) {
        int hw = p.halfWidth;
        int[] c = best.get(key(nx, nz));
        long win = Long.MAX_VALUE;
        boolean up = false;
        if (c != null && c[0] <= (RoadKind.elevated((byte) c[2]) ? hw + 3 : hw + p.shoulders()) && Math.abs(c[1] - y) <= p.clearance) {
            win = RoadLevels.rank(drivable(c, hw), c[0], self);
            up = drivable(c, hw) && c[1] == y + 1;
        }
        for (int j = 0, n = ground.others(nx, nz, buf); j < n; j++) {
            int oy = RoadLevels.y(buf[j]);
            if (Math.abs(oy - y) > p.clearance) continue;
            long r = RoadLevels.rank(buf[j], p);
            if (r < win) { win = r; up = RoadLevels.drivable(buf[j], p) && oy == y + 1; }
        }
        return up;
    }

    /** RD-7: a 4-neighbour of the column is a drivable column of this road one block higher (pavement or deck top at y + 1) that no
     *  other road covers. Since RD-8 only the {@link RoadParams#MUT_NO_JUNCTION_MERGE} mutation. */
    static boolean rises(Map<Long, int[]> best, int x, int z, int y, int hw, RoadGroundProbe ground) {
        return higher(best, x + 1, z, y, hw, ground) || higher(best, x - 1, z, y, hw, ground) || higher(best, x, z + 1, y, hw, ground) || higher(best, x, z - 1, y, hw, ground);
    }

    private static boolean higher(Map<Long, int[]> best, int nx, int nz, int y, int hw, RoadGroundProbe ground) {
        int[] c = best.get(key(nx, nz));
        return drivable(c, hw) && c[1] == y + 1 && !ground.otherHard(nx, nz);
    }

    static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    /**
     * RD-3: sample i has tunnelCover blocks of earth over its clearance on the centerline and on both sides (one column past the
     * lining: a thin side would open the bore to the sky). Cached on the line (round 9: the dressing asks for samples round portals).
     */
    static boolean deep(RoadLine line, int i, RoadParams p, RoadGroundProbe ground) {
        if (i < 0 || i >= line.n || !RoadKind.built(line.kind[i]) || RoadKind.elevated(line.kind[i])) return false;
        if (line.deep == null || line.deep.length != line.n) line.deep = new byte[line.n];
        if (line.deep[i] != 0) return line.deep[i] == 2;
        double nx = -line.dz[i], nz = line.dx[i];
        int side = p.boreHalf() + 2, roof = line.y[i] + p.clearance;
        int lx = (int) Math.round(line.x[i] + nx * side), lz = (int) Math.round(line.z[i] + nz * side);
        int rx = (int) Math.round(line.x[i] - nx * side), rz = (int) Math.round(line.z[i] - nz * side);
        // round 11 (screenshot: tunnel portals standing in a flat forest): the dressing asks about samples up to portalLamps away, in
        // chunks that are not loaded; the game's floor() answers the build height there, which read as deep cover, and the answer was
        // cached on the line until the builder got there and bored a "tunnel" through flat ground. Unknown ground is no tunnel and
        // is asked again later.
        if (!p.mut(RoadParams.MUT_TRUST_UNLOADED) && !(ground.loaded(line.x[i], line.z[i]) && ground.loaded(lx, lz) && ground.loaded(rx, rz))) return false;
        boolean d = ground.floor(line.x[i], line.z[i]) - 1 - roof >= p.tunnelCover
                && ground.floor(lx, lz) - 1 - roof >= p.tunnelCover - 2
                && ground.floor(rx, rz) - 1 - roof >= p.tunnelCover - 2;
        line.deep[i] = (byte) (d ? 2 : 1);
        return d;
    }

    /** A tunnel sample needs cover on itself and both neighbours (screenshots: the old majority vote bored half-open "tunnels"). */
    static boolean tunnel(RoadLine line, int i, RoadParams p, RoadGroundProbe ground) {
        if (p.mut(RoadParams.MUT_NO_TUNNEL)) return false;
        if (bore(line, i, p, ground)) return true;
        // round 13 (user: "inside a tunnel it keeps building gates that block it"): a gully or a dip in the hill over the bore broke
        // the cover for a few samples, each piece got its own pair of portals facing each other inside the mountain. A short gap
        // between two bores with earth still over the roof is part of the tunnel.
        if (p.mut(RoadParams.MUT_TUNNEL_GAPS) || !roofed(line, i, p, ground)) return false;
        int back = 0, fwd = 0;
        for (int k = 1; k <= p.tunnelGap && back == 0; k++) if (bore(line, i - k, p, ground)) back = k;
        for (int k = 1; k <= p.tunnelGap && fwd == 0; k++) if (bore(line, i + k, p, ground)) fwd = k;
        return back > 0 && fwd > 0 && back + fwd <= p.tunnelGap + 1;
    }

    private static boolean bore(RoadLine line, int i, RoadParams p, RoadGroundProbe ground) {
        return deep(line, i - 1, p, ground) && deep(line, i, p, ground) && deep(line, i + 1, p, ground);
    }

    /** Earth over the roof on the centerline (loaded ground only). */
    private static boolean roofed(RoadLine line, int i, RoadParams p, RoadGroundProbe ground) {
        if (i < 0 || i >= line.n || !RoadKind.built(line.kind[i]) || RoadKind.elevated(line.kind[i]) || !ground.loaded(line.x[i], line.z[i])) return false;
        return ground.floor(line.x[i], line.z[i]) - 1 - (line.y[i] + p.clearance) >= 1;
    }

    /**
     * RD-3 round 9 wear: within townReach of a node (and on a ring road) the pavement is paved like a street, beyond wildFrom the
     * crown of a little used track grows over (the palette decides how much, in patches); between them the worn track of RD-3.
     */
    static int pave(RoadLine line, int i, int lateral, boolean edge, RoadParams p) {
        if (p.mut(RoadParams.MUT_PLAIN)) return edge ? RoadKind.OP_SURFACE_EDGE : RoadKind.OP_SURFACE;
        int d = line.ring ? 0 : Math.min(i - line.first, line.last - i);
        if (d <= p.townReach) return RoadKind.OP_SURFACE_TOWN;
        if (edge) return RoadKind.OP_SURFACE_EDGE;
        return lateral == 0 && d > p.wildFrom ? RoadKind.OP_SURFACE_WILD : RoadKind.OP_SURFACE;
    }

    /** RD-3: the pavement rises one block right after (or right before) sample i: its low side gets a half slab. Since RD-7 only the
     *  {@link RoadParams#MUT_SAMPLE_STEPS} mutation (strays at the row's ends, none on diagonals or bridge ramps). */
    static boolean step(RoadLine line, int i, int y) {
        for (int j = i - 1; j <= i + 1; j += 2)
            if (j >= 0 && j < line.n && RoadKind.built(line.kind[j]) && !RoadKind.elevated(line.kind[j]) && line.y[j] == y + 1) return true;
        return false;
    }

    /** {run start, run length} of the elevated run containing sample i. */
    static int[] run(RoadLine line, int i) {
        int rs = i, re = i;
        while (rs > 0 && RoadKind.elevated(line.kind[rs - 1])) rs--;
        while (re + 1 < line.n && RoadKind.elevated(line.kind[re + 1])) re++;
        return new int[]{rs, re - rs + 1};
    }

    static boolean truss(int[] run, RoadParams p) {
        return run[1] >= p.trussMin && !p.mut(RoadParams.MUT_NO_TRUSS);
    }

    /** Position of sample i inside its span (piers at 0..2), spans of {@code span} samples centred on the run. */
    static int spanPos(int i, int[] run, int span) {
        return Math.floorMod(i - run[0] - ((run[1] - 3) % span) / 2, span);
    }

    /** Height of the truss top chord above the deck at span position m: 7 at the piers rising to 11 mid-span (a bowed top chord). */
    static int trussHeight(int m, int span) {
        return 7 + (int) Math.round(4 * Math.sin(Math.PI * m / span));
    }

    /** Free height of the bore at a lateral offset: a round-shouldered vault, 6 in the middle, 5 over the pavement, 4 at the shoulders. */
    /** Clear height of a bore column (an arch: highest in the middle). Round 13: 9 wide, 7 / 6 / 5 high (was 7 wide, 6 / 5 / 4). */
    static int bore(int lateral, RoadParams p) {
        if (p.mut(RoadParams.MUT_NARROW_TUNNEL)) return lateral <= 1 ? 6 : lateral <= p.halfWidth ? 5 : 4;
        int half = p.boreHalf();
        return lateral <= half - 2 ? 7 : lateral <= half - 1 ? 6 : 5;
    }

    /**
     * RD-3: one column of a tunnel sample. Bore (pavement, shoulders and verge out to {@link RoadParams#boreHalf}, cleared to
     * {@link #bore}) with a lining block above it, side walls one column out, a lantern hanging from the crown every 12 samples; at a
     * portal sample a headwall up to y+10 three columns past the bore with a trim ring round the opening. Columns beyond are left
     * alone (no batter or felling inside a hill). {@code slab}: a pavement column on the low side of a step (RD-7).
     */
    private static int[] tunnel(int x, int y, int z, int fr, int lateral, int i, boolean portal, boolean slab, RoadParams p, RoadGroundProbe ground, long salt, int[] buf, int[] cnt, boolean lift) {
        int hw = p.halfWidth, half = p.boreHalf();
        if (lateral > (portal ? half + 3 : half + 1)) return buf;
        if (portal) {
            int open = lateral <= half ? bore(lateral, p) : 0;
            for (int yy = y - 1; yy <= y + 10; yy++) {
                int cls = ground.classify(x, yy, z);
                if (cls == RoadGroundProbe.KEEP) return null;
                int op;
                if (lateral <= half && yy >= y && yy < y + open) op = cls == RoadGroundProbe.AIR ? -1 : RoadKind.OP_CLEAR;
                else if (lateral <= hw && yy == y - 1) op = RoadKind.OP_SURFACE;
                else if ((lateral <= half && yy == y + open) || (lateral == half + 1 && yy >= y && yy <= y + bore(half, p))) op = RoadKind.OP_PORTAL_TRIM;
                else op = RoadKind.OP_PORTAL;
                if (op >= 0) buf = add(buf, cnt[0]++, x, yy, z, op, lateral);
            }
            if (slab) buf = add(buf, cnt[0]++, x, y, z, RoadKind.OP_STEP_SLAB, lateral);
            return buf;
        }
        if (lateral == half + 1) {
            for (int yy = y - 1; yy <= y + bore(half, p); yy++) {
                if (ground.classify(x, yy, z) == RoadGroundProbe.KEEP) return null;
                buf = add(buf, cnt[0]++, x, yy, z, RoadKind.OP_LINING, lateral);
            }
            return buf;
        }
        int h = bore(lateral, p);
        for (int yy = y; yy < y + h; yy++) {
            int cls = ground.classify(x, yy, z);
            if (cls == RoadGroundProbe.KEEP) return null;
            if (cls != RoadGroundProbe.AIR) buf = add(buf, cnt[0]++, x, yy, z, RoadKind.OP_CLEAR, lateral);
        }
        // a thin-covered column the majority vote counted in: the bore reached the surface, plants on it go too
        if (lift && y + h - 1 == fr - 1) { buf = plants(ground, x, fr, z, buf, cnt, lateral); if (buf == null) return null; }
        if (ground.classify(x, y + h, z) == RoadGroundProbe.KEEP || ground.classify(x, y - 1, z) == RoadGroundProbe.KEEP) return null;
        buf = add(buf, cnt[0]++, x, y + h, z, RoadKind.OP_LINING, lateral);
        if (lateral == 0 && i % 12 == 0) buf = add(buf, cnt[0]++, x, y + h - 1, z, RoadKind.OP_LIGHT, lateral);
        boolean edge = lateral == hw && hash(x, z, salt) % 10 < 4;
        buf = add(buf, cnt[0]++, x, y - 1, z, lateral <= hw ? (edge ? RoadKind.OP_SURFACE_EDGE : RoadKind.OP_SURFACE) : RoadKind.OP_SHOULDER, lateral); // a bore keeps one material
        if (slab) buf = add(buf, cnt[0]++, x, y, z, RoadKind.OP_STEP_SLAB, lateral);
        return buf;
    }

    /**
     * RD-3: what stands under a bridge deck column. A tall arch bridge (an elevated run at least grandSpan long: wide water, a big
     * pit) gets 3-sample piers every grandArch samples down to the floor, a 2-block arch ring between them (crown just under the
     * deck, rise up to grandArch/2 - 1, never into the water) and open spandrel posts every 4 samples on the outer columns; a short
     * bridge gets 2-sample piers every pierSpacing and a shallow soffit of upside-down stairs and a crown slab. {@code cnt[0]} is the
     * op count in and out; returns the buffer or null when a KEEP block is in the way.
     */
    private static int[] under(RoadLine line, int i, int x, int z, int y, int fr, int lateral, RoadParams p, RoadGroundProbe ground, int[] buf, int[] cnt) {
        int rs = i, re = i;
        while (rs > 0 && RoadKind.elevated(line.kind[rs - 1])) rs--;
        while (re + 1 < line.n && RoadKind.elevated(line.kind[re + 1])) re++;
        int len = re - rs + 1, hw = p.halfWidth;
        boolean grand = len >= p.grandSpan && !p.mut(RoadParams.MUT_LOW_DECK);
        boolean dry = fr <= y - 2 && y - 2 - fr <= p.abutment && !p.mut(RoadParams.MUT_NARROW);
        for (int yy = fr; dry && yy <= y - 2; yy++) if (ground.classify(x, yy, z) == RoadGroundProbe.FLUID) dry = false; // over water it stays a bridge (no dam)
        if (dry) {
            // RD-3 abutment (screenshot: the bridge met the land weakly): low over the ground the deck stands on solid masonry
            for (int yy = y - 2; yy >= fr; yy--) {
                int cls = ground.classify(x, yy, z);
                if (cls == RoadGroundProbe.KEEP) return null;
                if (cls != RoadGroundProbe.NATURAL) buf = add(buf, cnt[0]++, x, yy, z, RoadKind.OP_PIER, lateral);
            }
            return buf;
        }
        // Short wet crossings have no in-stream piers. A long crossing uses a narrow
        // central support and a horizontal cap, leaving both sides open below it.
        if (fr <= y - 2 && ground.classify(x, fr, z) == RoadGroundProbe.FLUID
                && (len <= 48 || lateral > 1)) {
            if (ground.classify(x, y - 2, z) == RoadGroundProbe.AIR)
                buf = add(buf, cnt[0]++, x, y - 2, z, RoadKind.OP_GIRDER, lateral);
            return buf;
        }
        int[] rn = new int[]{rs, len};
        if (truss(rn, p)) {
            // RD-3 truss bridge: 3-thick piers every trussSpan down to the floor, a girder under the rest of the deck
            int tm = spanPos(i, rn, p.trussSpan);
            if (tm < 3 && lateral <= hw + 1) {
                for (int yy = y - 2; yy >= Math.max(ground.minY(), fr - 1) && yy >= y - 2 - 120; yy--) {
                    int cls = ground.classify(x, yy, z);
                    if (cls == RoadGroundProbe.KEEP) return null;
                    buf = add(buf, cnt[0]++, x, yy, z, RoadKind.OP_PIER, lateral);
                    if (cls == RoadGroundProbe.NATURAL) break;
                }
            } else if (ground.classify(x, y - 2, z) == RoadGroundProbe.AIR) buf = add(buf, cnt[0]++, x, y - 2, z, RoadKind.OP_GIRDER, lateral);
            return buf;
        }
        if (lateral > (grand ? hw + 1 : hw)) return buf;
        int span = grand ? Math.max(12, p.grandArch) : Math.max(4, p.pierSpacing), thick = grand ? 3 : 2;
        int m = grand ? Math.floorMod(i - rs - ((len - thick) % span) / 2, span) : i % span;
        if (m < thick) {
            for (int yy = y - 2; yy >= Math.max(ground.minY(), fr - 1) && yy >= y - 2 - (grand ? 120 : 80); yy--) {
                int cls = ground.classify(x, yy, z);
                if (cls == RoadGroundProbe.KEEP) return null;
                buf = add(buf, cnt[0]++, x, yy, z, RoadKind.OP_PIER, lateral);
                if (cls == RoadGroundProbe.NATURAL) break; // reached solid ground
            }
            return buf;
        }
        if (grand) {
            int sy = y - 2;
            while (sy > y - 2 - 120 && sy > ground.minY() && ground.classify(x, sy, z) == RoadGroundProbe.AIR) sy--;
            int rise = Math.min(span / 2 - 1, (y - 3) - (sy + 2));
            if (rise < 3) return buf;
            int spring = y - 3 - rise, w = span - thick, a = m - thick;
            double u = (a + 0.5 - w / 2.0) / (w / 2.0);
            int yi = spring + (int) Math.round(rise * Math.sqrt(Math.max(0, 1 - u * u)));
            for (int yy = yi; yy <= Math.min(yi + 1, y - 2); yy++)
                if (ground.classify(x, yy, z) == RoadGroundProbe.AIR) buf = add(buf, cnt[0]++, x, yy, z, RoadKind.OP_PIER, lateral);
            if (lateral == hw + 1 && a % 4 == 0)
                for (int yy = yi + 2; yy <= y - 2; yy++) if (ground.classify(x, yy, z) == RoadGroundProbe.AIR) buf = add(buf, cnt[0]++, x, yy, z, RoadKind.OP_PIER, lateral);
            return buf;
        }
        // short bridge: shallow soffit (upside-down stairs whose back faces the nearer pier, a slab at the crown)
        int d = Math.min(m - 1, span - m);
        double sgn = m - 1 <= span - m ? -1 : 1;
        int f = RoadKind.facing(sgn * line.dx[i], sgn * line.dz[i]);
        if (d == 1) {
            if (ground.classify(x, y - 2, z) == RoadGroundProbe.AIR && ground.classify(x, y - 3, z) == RoadGroundProbe.AIR) {
                buf = add(buf, cnt[0]++, x, y - 2, z, RoadKind.OP_PIER, lateral);
                buf = add(buf, cnt[0]++, x, y - 3, z, RoadKind.OP_STAIR_TOP + f, lateral);
            }
        } else if (ground.classify(x, y - 2, z) == RoadGroundProbe.AIR)
            buf = add(buf, cnt[0]++, x, y - 2, z, d == 2 ? RoadKind.OP_STAIR_TOP + f : RoadKind.OP_SLAB_TOP, lateral);
        return buf;
    }

    /**
     * RD-3: plants standing on ground the road removed (tall grass, flowers, snow; two blocks for double plants) go with it instead
     * of floating. {@code cnt[0]} is the op count in and out; returns the (possibly grown) buffer, or null when a KEEP block stands there.
     */
    private static int[] plants(RoadGroundProbe ground, int x, int y0, int z, int[] buf, int[] cnt, int lateral) {
        for (int yy = y0; yy <= y0 + 1; yy++) {
            int cls = ground.classify(x, yy, z);
            if (cls == RoadGroundProbe.KEEP) return null;
            if (cls != RoadGroundProbe.PLANT || ground.tree(x, yy, z)) break; // trees are felled by their own pass
            buf = add(buf, cnt[0]++, x, yy, z, RoadKind.OP_CLEAR, lateral);
        }
        return buf;
    }

    private static void put(Map<Long, int[]> cols, int x, int z, int lateral, int y, byte kind, int i, int[] tie) {
        long key = key(x, z);
        int[] c = cols.get(key);
        if (c == null) cols.put(key, new int[]{lateral, y, kind, i, x, z});
        else if (lateral < c[0] || tie != null && lateral == c[0] && lateral <= body(kind, tie) && c[0] > body((byte) c[2], tie)) { c[0] = lateral; c[1] = y; c[2] = kind; c[3] = i; }
    }

    /** The farthest lateral a sample of this kind lays as road body: {deck to its rails, pavement and shoulders}. */
    private static int body(byte kind, int[] tie) {
        return RoadKind.elevated(kind) ? tie[0] : tie[1];
    }

    private static int[] add(int[] buf, int n, int x, int y, int z, int kind, int lateral) {
        if ((n + 1) * 5 > buf.length) buf = java.util.Arrays.copyOf(buf, buf.length * 2);
        buf[n * 5] = x; buf[n * 5 + 1] = y; buf[n * 5 + 2] = z; buf[n * 5 + 3] = kind; buf[n * 5 + 4] = lateral;
        return buf;
    }

    static int hash(int x, int z, long salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt;
        h ^= h >>> 31; h *= 0x7FB5D329728EA185L; h ^= h >>> 27;
        return (int) (h & 0x7fffffff);
    }
}
