package com.yourname.radaraddon.campaign.road;

import static com.yourname.radaraddon.campaign.road.RoadSection.add;

/** V2–V8 saved campaigns only. Replaying a pending section or crater repair must continue
 * the exact original arch, beam, truss and lantern pitch at the saved section boundary. */
final class LegacyRoadBridge {
    private LegacyRoadBridge() {}

    static int[] column(RoadLine line, int i, int x, int z, int y, int fr, int lateral, RoadParams p,
                        RoadGroundProbe ground, int[] buf, int[] cnt, int top, int over, boolean slab, boolean trees) {
        int hw = p.halfWidth, n = cnt[0], m = i % Math.max(4, p.pierSpacing);
        if (lateral > hw) {
            // bridge shoulders and one more column are decked (9-wide deck); the outermost column carries the rail
            int cls = ground.classify(x, y - 1, z);
            if (cls == RoadGroundProbe.KEEP) return null;
            buf = add(buf, n++, x, y - 1, z, RoadKind.OP_DECK, lateral);
            if (lateral <= hw + 2) { // RD-3: a tall arch bridge's piers and arch ring span the shoulders too; abutments the whole deck
                cnt[0] = n;
                buf = under(line, i, x, z, y, fr, lateral, p, ground, buf, cnt);
                if (buf == null) return null;
                n = cnt[0];
            }
            int[] rn = RoadSection.run(line, i);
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
                    if (cls == RoadGroundProbe.KEEP) return null;
                    buf = add(buf, n++, x, yy, z, op, lateral);
                }
            } else if (rail) {
                cls = ground.classify(x, y, z);
                if (cls == RoadGroundProbe.KEEP) return null;
                if (m == 0) { // RD-3: a post with a lantern over every pier
                    buf = add(buf, n++, x, y, z, RoadKind.OP_POST, lateral);
                    cls = ground.classify(x, y + 1, z);
                    if (cls == RoadGroundProbe.KEEP) return null;
                    buf = add(buf, n++, x, y + 1, z, RoadKind.OP_LANTERN, lateral);
                } else buf = add(buf, n++, x, y, z, RoadKind.OP_RAIL, lateral);
            } else {
                for (int yy = y; yy <= top; yy++) {
                    cls = ground.classify(x, yy, z);
                    if (cls == RoadGroundProbe.KEEP) return null;
                    if (cls != RoadGroundProbe.AIR || yy <= over) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
                }
                if (slab) buf = add(buf, n++, x, y, z, RoadKind.OP_STEP_SLAB, lateral);
                if (tr && spanPos(i, rn, p.trussSpan) % 8 == 4) buf = add(buf, n++, x, y + trussHeight(spanPos(i, rn, p.trussSpan), p.trussSpan), z, RoadKind.OP_TRUSS_CHORD, lateral); // overhead bracing
                if (!tr && lateral == hw + 2 && (y - 2 - fr > p.abutment || ground.classify(x, y - 2, z) == RoadGroundProbe.FLUID || ground.classify(x, fr, z) == RoadGroundProbe.FLUID)) { // RD-3: cornice under the deck edge, its full back toward the road
                    cls = ground.classify(x, y - 2, z);
                    if (cls == RoadGroundProbe.AIR) buf = add(buf, n++, x, y - 2, z, RoadKind.OP_STAIR_TOP + RoadKind.facing(line.x[i] - x, line.z[i] - z), lateral);
                }
            }
        } else {
            // clearance and cut above the pavement
            for (int yy = y; yy <= top; yy++) {
                int cls = ground.classify(x, yy, z);
                if (cls == RoadGroundProbe.KEEP) return null;
                if (cls != RoadGroundProbe.AIR || yy <= over) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
            }
                buf = add(buf, n++, x, y - 1, z, RoadKind.OP_DECK, lateral);
                if (slab) buf = add(buf, n++, x, y, z, RoadKind.OP_STEP_SLAB, lateral);
                int[] rn = RoadSection.run(line, i);
                if (truss(rn, p) && spanPos(i, rn, p.trussSpan) % 8 == 4) { // RD-3: truss cross beam over the road
                    int bh = y + trussHeight(spanPos(i, rn, p.trussSpan), p.trussSpan);
                    if (ground.classify(x, bh, z) == RoadGroundProbe.KEEP) return null;
                    buf = add(buf, n++, x, bh, z, RoadKind.OP_TRUSS_CHORD, lateral);
                }
                cnt[0] = n;
                buf = under(line, i, x, z, y, fr, lateral, p, ground, buf, cnt);
                if (buf == null) return null;
                n = cnt[0];
            if (trees) for (int yy = top + 1; yy <= y + p.treeHeight; yy++)
                if (ground.tree(x, yy, z)) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
        }
        cnt[0] = n;
        return buf;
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
}
