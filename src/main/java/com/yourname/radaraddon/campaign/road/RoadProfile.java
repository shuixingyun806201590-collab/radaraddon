package com.yourname.radaraddon.campaign.road;

import java.util.ArrayList;
import java.util.List;

/**
 * Vertical alignment of a routed edge. Target ground per waypoint (floor on land, water surface for a causeway, surface+LOW_DECK for
 * a bridge deck); U = largest grade-feasible profile under the ground (pure cut), D = smallest above it (pure fill), both by a
 * forward/backward pass (distance-transform style); the design is their mean (also grade-feasible: Lipschitz functions are
 * closed under convex combination), lightly smoothed, rounded, and clamped to integer steps. Then kinds: cut/fill/causeway,
 * viaduct where fill exceeds fillLimit, bridge over deep water, apron at both ends.
 */
public final class RoadProfile {
    private RoadProfile() {}

    /** Grey-scale closing (dilate then erode) over a window of {@code w} blocks of path distance: fills dips narrower than w. */
    /** Whole blocks a deck may rise or fall between waypoints this far apart within the grade (the waypoint grade gate). */
    static int stepDown(RoadParams p, double d) { return (int) Math.floor(p.maxGrade * d + 1e-9); }

    static double[] closing(double[] t, double[] dist, double w) {
        return erode(dilate(t, dist, w), dist, w);
    }

    static double[] opening(double[] t, double[] dist, double w) {
        return dilate(erode(t, dist, w), dist, w);
    }

    static double[] dilate(double[] t, double[] dist, double w) {
        int n = t.length;
        double[] out = new double[n];
        int lo = 0, hi = 0;
        for (int i = 0; i < n; i++) {
            while (lo < n && dist[i] - dist[lo] > w / 2) lo++;
            while (hi < n - 1 && dist[hi + 1] - dist[i] <= w / 2) hi++;
            double m = Double.NEGATIVE_INFINITY;
            for (int j = lo; j <= hi; j++) m = Math.max(m, t[j]);
            out[i] = m;
        }
        return out;
    }

    static double[] erode(double[] t, double[] dist, double w) {
        int n = t.length;
        double[] out = new double[n];
        int lo = 0, hi = 0;
        for (int i = 0; i < n; i++) {
            while (lo < n && dist[i] - dist[lo] > w / 2) lo++;
            while (hi < n - 1 && dist[hi + 1] - dist[i] <= w / 2) hi++;
            double m = Double.POSITIVE_INFINITY;
            for (int j = lo; j <= hi; j++) m = Math.min(m, t[j]);
            out[i] = m;
        }
        return out;
    }

    /** Fills e.py / e.kind from e.px/e.pz and the terrain memo; returns earthwork estimates into the edge. */
    public static void design(RoadEdge e, RoadHeights hs, RoadParams p) {
        design(e, hs, p, null);
    }

    /** {@code shared}: deck height of roads already planned per fine cell (RoadPlanner); where this edge rides one, it takes that height. */
    public static void design(RoadEdge e, RoadHeights hs, RoadParams p, java.util.Map<Long, Integer> shared) {
        // Both terrain and road heights are the first free block. Reserve the deck block
        // and the H2 box below it in addition to the requested clear waterway.
        design(e, hs, p, shared, p.navClearance + (p.v9Bridges ? 1 + com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan.BOX_DEPTH : 0));
    }

    /** RD-12: the next lower clearance to try below {@code c} (three quarters, at least navMin), 0 when there is none. */
    static int lower(RoadParams p, int c) {
        if (c <= p.navMin || p.mut(RoadParams.MUT_NAV_FULL_ONLY)) return 0;
        return Math.max(p.navMin, c * 3 / 4);
    }

    /** {@code clearMax}: the highest channel clearance to try (navClearance; 0: no tall crossing, the water crossed low). */
    private static void design(RoadEdge e, RoadHeights hs, RoadParams p, java.util.Map<Long, Integer> shared, int clearMax) {
        boolean tallOk = clearMax > 0;
        int n = e.px.length;
        boolean anyTall = false;
        int usedMax = 0;
        double apronA = RoadNodeAccess.apron(hs.terrain(), p, e.px[0], e.pz[0]);
        double apronB = RoadNodeAccess.apron(hs.terrain(), p, e.px[n - 1], e.pz[n - 1]);
        double[] t = new double[n], dist = new double[n];
        int[] floor = new int[n], depth = new int[n];
        for (int i = 0; i < n; i++) {
            int[] h = hs.fine(e.px[i], e.pz[i]);
            floor[i] = h[0];
            depth[i] = h[1] - h[0];
            t[i] = depth[i] > p.shallowFill ? h[1] + RoadParams.LOW_DECK : depth[i] > 0 ? h[1] : h[0];
            if (i > 0) dist[i] = dist[i - 1] + Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]);
        }
        // RD-3: wide water (a run at least grandSpan long) gets a deck navClearance above the surface so boats pass under the arches.
        // Round 12 (screenshots: a tall bridge ending in the air beside a node on an island; a deck 60 up for kilometres along a coast,
        // 2655 blocks without touching down): water runs closer than two approach ramps are one crossing, tall only when it is mostly
        // water (open water, not a road along the shore). The climb starts on the land the edge has before its node aprons and goes
        // on over the water where that land is short; what is left in the middle is the navigable channel, raised to navClearance (the
        // grade then builds the ramps down to both shores), so the road reaches its nodes on the ground. Round 13 (user: "a railway
        // bridge was to stand 60 above the sea, this one lies on it"): any channel at all keeps the 60, short or not; the water is
        // crossed low only along a coast or where the edge is too short for both ramps.
        // Round 13 (island scene: a tall deck reached its node 35 up): a whole block per waypoint pair is the most a ramp can drop
        // within the grade, floor(maxGrade * spacing), which is 0 where the smoothed waypoints stand under 4 blocks apart (2.8-4.5 on
        // a curve). The climb is therefore measured in those steps (cap), not in blocks of distance: navClearance / maxGrade blocks
        // came short and the deck ran into the node in the air.
        int[] cap = new int[n];
        for (int i = 1; i < n; i++) cap[i] = cap[i - 1] + stepDown(p, dist[i] - dist[i - 1]);
        if (!p.mut(RoadParams.MUT_LOW_DECK)) {
            double ramp = p.navClearance / p.maxGrade;
            int a0 = 0, b0 = n - 1;
            while (a0 < n - 1 && dist[a0] < apronA) a0++;
            while (b0 > 0 && dist[n - 1] - dist[b0] < apronB) b0--;
            List<int[]> runs = new ArrayList<>();
            for (int i = 0; i < n; ) {
                if (depth[i] <= p.shallowFill) { i++; continue; }
                int j = i;
                while (j + 1 < n && depth[j + 1] > p.shallowFill) j++;
                if (dist[j] - dist[i] + 1 >= p.grandSpan) runs.add(new int[]{i, j});
                i = j + 1;
            }
            for (int r = 0; r < runs.size(); ) {
                int q = r;
                double water = dist[runs.get(r)[1]] - dist[runs.get(r)[0]] + 1;
                while (q + 1 < runs.size() && dist[runs.get(q + 1)[0]] - dist[runs.get(q)[1]] < 2 * ramp) { q++; water += dist[runs.get(q)[1]] - dist[runs.get(q)[0]] + 1; }
                int ci = runs.get(r)[0], cj = runs.get(q)[1];
                double span = dist[cj] - dist[ci] + 1;
                // RD-12 (user 11-09 "跨海桥还是经常生成在海平面上 把路堵住了"): the highest clearance whose ramps fit, navClearance first,
                // then three quarters of it each try down to navMin; only where not even navMin fits is the water crossed low
                double from = dist[ci], to = dist[cj];
                int used = 0;
                for (int c = clearMax; c > 0 && tallOk; c = lower(p, c)) {
                    from = dist[ci];
                    to = dist[cj];
                    if (!p.mut(RoadParams.MUT_TALL_ANYWHERE)) {
                        int rise = c;                                                   // climb left to do over the water
                        int ka = a0, kb = b0;
                        while (ka < n - 1 && cap[ka] - cap[a0] < rise) ka++;
                        while (kb > 0 && cap[b0] - cap[kb] < rise) kb--;
                        from = Math.max(from, cap[ka] - cap[a0] >= rise ? dist[ka] : Double.MAX_VALUE);
                        to = Math.min(to, cap[b0] - cap[kb] >= rise ? dist[kb] : -Double.MAX_VALUE);
                    }
                    if (to >= from && (!p.mut(RoadParams.MUT_SHORT_CHANNEL_LOW) || to - from + 1 >= p.grandSpan)) { used = c; break; }
                }
                boolean tall = p.mut(RoadParams.MUT_TALL_ANYWHERE) || tallOk && water >= p.openWater * span && used > 0;
                if (p.mut(RoadParams.MUT_TALL_ANYWHERE) && used == 0) used = p.navClearance;
                anyTall |= tall;
                if (tall) usedMax = Math.max(usedMax, used);
                if (tall)
                    for (int g = r; g <= q; g++)
                        for (int k = runs.get(g)[0]; k <= runs.get(g)[1]; k++)
                            if (dist[k] >= from && dist[k] <= to && (e.kind.length != n || e.kind[k] != RoadKind.GAP)) t[k] = floor[k] + depth[k] + used; // a ferry gap is not built: no climb to it
                r = q + 1;
            }
        }
        if (!p.mut(RoadParams.MUT_NO_GRADE)) {
            // narrow dips (gullies, canyons) are bridged at rim level rather than half-descended: morphological closing of the
            // target; narrow ridges no taller than a double cut are cut through: limited opening (Galin: bridges over dips, cuts through rises)
            double[] ridge = p.mut(RoadParams.MUT_NO_TUNNEL) ? t : opening(t, dist, p.tunnelWindow);
            // RD-3: a ridge more than a double cut above the opened profile is tunnelled; the whole ridge (its flanks within half the
            // window of the core) comes down to the opened level, so the road runs under it instead of climbing to a short bore at the top
            if (!p.mut(RoadParams.MUT_NO_TUNNEL)) {
                boolean[] core = new boolean[n];
                for (int i = 0; i < n; i++) core[i] = depth[i] == 0 && t[i] - ridge[i] > 2 * p.cutLimit && t[i] - ridge[i] <= p.tunnelMaxRise;
                double[] low = t.clone();
                for (int i = 0, lo = 0; i < n; i++) {
                    if (!core[i]) continue;
                    while (dist[i] - dist[lo] > p.tunnelWindow / 2) lo++;
                    for (int j = lo; j < n && dist[j] - dist[i] <= p.tunnelWindow / 2; j++) if (depth[j] == 0 && t[j] > ridge[j]) low[j] = ridge[j];
                }
                System.arraycopy(low, 0, t, 0, n);
            }
            double[] closed = closing(t, dist, p.dipWindow);
            double[] opened = opening(t, dist, p.dipWindow);
            double[] pit = p.mut(RoadParams.MUT_LOW_DECK) ? closed : closing(t, dist, p.pitWindow);
            for (int i = 0; i < n; i++) {
                if (depth[i] == 0 && closed[i] - t[i] > p.fillLimit) t[i] = closed[i];
                else if (depth[i] == 0 && pit[i] - t[i] > p.pitDepth) t[i] = pit[i]; // RD-3: a big pit is spanned at rim level (tall viaduct)
                else if (depth[i] == 0 && t[i] - opened[i] > 0 && t[i] - opened[i] <= 2 * p.cutLimit) t[i] = opened[i];
            }
        }
        // RD-12 (user 11-09 "和城市衔接的路会上下断开"): at a town's own way in the road ends at the level its main street begins at
        double pinA = RoadNodeAccess.pin(hs.terrain(), p, e.px[0], e.pz[0]), pinB = RoadNodeAccess.pin(hs.terrain(), p, e.px[n - 1], e.pz[n - 1]);
        if (!Double.isNaN(pinA)) t[0] = pinA;
        if (!Double.isNaN(pinB)) t[n - 1] = pinB;
        // RD-3: on a road already planned (reuse), the deck is that road's: one corridor, one height (no bridge stacked over a tunnel)
        if (shared != null && !shared.isEmpty())
            for (int i = 0; i < n; i++) {
                Integer y0 = shared.get(RoadHeights.key(hs.cellOf(e.px[i]), hs.cellOf(e.pz[i])));
                if (y0 != null) t[i] = y0;
            }
        double[] y = new double[n];
        if (p.mut(RoadParams.MUT_NO_GRADE)) System.arraycopy(t, 0, y, 0, n);
        else {
            double r = p.maxGrade;
            double[] u = t.clone(), d = t.clone();
            for (int i = 1; i < n; i++) { double s = r * (dist[i] - dist[i - 1]); u[i] = Math.min(u[i], u[i - 1] + s); d[i] = Math.max(d[i], d[i - 1] - s); }
            for (int i = n - 2; i >= 0; i--) { double s = r * (dist[i + 1] - dist[i]); u[i] = Math.min(u[i], u[i + 1] + s); d[i] = Math.max(d[i], d[i + 1] - s); }
            for (int i = 0; i < n; i++) y[i] = 0.5 * (u[i] + d[i]);
            if (!p.mut(RoadParams.MUT_NO_SMOOTH))
                for (int pass = 0; pass < 2; pass++) {
                    double[] s = y.clone();
                    for (int i = 1; i < n - 1; i++) s[i] = 0.25 * y[i - 1] + 0.5 * y[i] + 0.25 * y[i + 1];
                    y = s;
                }
        }
        int[] py = new int[n];
        for (int i = 0; i < n; i++) py[i] = (int) Math.round(y[i]);
        if (!p.mut(RoadParams.MUT_NO_GRADE)) {
            for (int i = 1; i < n; i++) { int s = stepDown(p, dist[i] - dist[i - 1]); py[i] = Math.max(py[i - 1] - s, Math.min(py[i - 1] + s, py[i])); }
            for (int i = n - 2; i >= 0; i--) { int s = stepDown(p, dist[i + 1] - dist[i]); py[i] = Math.max(py[i + 1] - s, Math.min(py[i + 1] + s, py[i])); }
        }
        // RD-12: the ends at a town's way in exactly at its street's level, the grade kept back from them (a town's gate stands on
        // dry ground: the deck pass below does not lift it)
        if (!Double.isNaN(pinB)) {
            py[n - 1] = (int) pinB;
            for (int i = n - 2; i >= 0; i--) { int s = stepDown(p, dist[i + 1] - dist[i]); py[i] = Math.max(py[i + 1] - s, Math.min(py[i + 1] + s, py[i])); }
        }
        if (!Double.isNaN(pinA)) {
            py[0] = (int) pinA;
            for (int i = 1; i < n; i++) { int s = stepDown(p, dist[i] - dist[i - 1]); py[i] = Math.max(py[i - 1] - s, Math.min(py[i - 1] + s, py[i])); }
        }
        // bridge decks never dip into the water even after rounding; approaches are lifted (never decks lowered) to keep the grade
        boolean lifted = false;
        for (int i = 0; i < n; i++) { int want = (int) Math.max(floor[i] + depth[i] + RoadParams.LOW_DECK, depth[i] > p.shallowFill ? Math.ceil(t[i]) : 0); if (depth[i] > p.shallowFill && py[i] < want) { py[i] = want; lifted = true; } }
        if (lifted && !p.mut(RoadParams.MUT_NO_GRADE)) {
            for (int i = n - 2; i >= 0; i--) py[i] = Math.max(py[i], py[i + 1] - stepDown(p, dist[i + 1] - dist[i]));
            for (int i = 1; i < n; i++) py[i] = Math.max(py[i], py[i - 1] - stepDown(p, dist[i] - dist[i - 1]));
        }
        byte[] kind = new byte[n];
        int cut = 0, fill = 0, bridgeBlocks = 0, bridges = 0;
        double total = dist[n - 1];
        for (int i = 0; i < n; i++) {
            int diff = py[i] - floor[i];
            byte k;
            if (depth[i] > p.shallowFill) k = RoadKind.BRIDGE;
            else if (p.v9Bridges && diff >= 24) k = RoadKind.CANYON;
            else if (diff > p.fillLimit) k = RoadKind.VIADUCT;
            else if (depth[i] > 0) k = RoadKind.CAUSEWAY;
            else if (diff > 0) k = RoadKind.FILL;
            else if (diff < 0) k = RoadKind.CUT;
            else k = RoadKind.GROUND;
            if (e.a != e.b && !p.mut(RoadParams.MUT_NO_APRON) && (Math.hypot(e.px[i] - e.px[0], e.pz[i] - e.pz[0]) < apronA || Math.hypot(e.px[i] - e.px[n - 1], e.pz[i] - e.pz[n - 1]) < apronB)) k = RoadKind.APRON; // a ring (a == b) joins built roads: no apron
            if (e.kind.length == n && e.kind[i] == RoadKind.GAP) k = RoadKind.GAP; // ferry gap set by the planner
            kind[i] = k;
            double span = i == 0 ? 0 : dist[i] - dist[i - 1];
            int width = 2 * p.halfWidth + 3;
            if (k == RoadKind.CUT) cut += (int) Math.round(-diff * span * width);
            else if (k == RoadKind.FILL || k == RoadKind.CAUSEWAY) fill += (int) Math.round(diff * span * width);
            else if (RoadKind.elevated(k)) { bridgeBlocks += (int) Math.round(span); if (i == 0 || !RoadKind.elevated(kind[i - 1])) bridges++; }
        }
        // RD-3 (screenshot: two bridge stubs reaching into the water from both shores): on a ferry edge the elevated run touching a
        // gap is not built either; the road ends on the shore
        for (int pass = 0; pass < 2; pass++)
            for (int i = 0; i < n; i++) {
                int j = pass == 0 ? i : n - 1 - i, prev = pass == 0 ? j - 1 : j + 1;
                if (prev >= 0 && prev < n && kind[prev] == RoadKind.GAP && RoadKind.elevated(kind[j]) && !p.mut(RoadParams.MUT_LOW_DECK)) kind[j] = RoadKind.GAP;
            }
        e.py = py;
        e.kind = kind;
        e.length = total;
        e.cutBlocks = cut;
        e.fillBlocks = fill;
        e.bridgeBlocks = bridgeBlocks;
        e.bridges = bridges;
        // RD-3 round 13b (full-size zones: narrows bridges 60 up whose approach viaducts made 900-1200-block structures): a tall
        // crossing whose whole elevated run, ramps included, is longer than a built bridge (builtSpan) is crossed low instead
        // RD-12: first a lower channel (shorter ramps), crossed low only when even navMin makes it too long
        if (anyTall && !p.mut(RoadParams.MUT_TALL_ANYWHERE) && !p.mut(RoadParams.MUT_TALL_OVERLONG) && RoadMetrics.span(e, p) > p.builtSpan())
            design(e, hs, p, shared, lower(p, usedMax));
    }
}
