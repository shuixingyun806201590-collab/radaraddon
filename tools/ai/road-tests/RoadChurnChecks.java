import com.yourname.radaraddon.campaign.road.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RD-5 gates from the 11-02 game log: (1) every re-plan (virtual detour, building detour, snapshot refresh) routed each kept
 * ferry pair again, so a zone's edges grew 4 -> 8 -> 12 on 4 vertices and parallel roads were built beside each other;
 * (2) where two roads share a bridge, the second one's rails, posts and lanterns stood on the first one's deck.
 */
final class RoadChurnChecks {
    private RoadChurnChecks() {}

    static void run(RoadParams p) {
        ferryReplan(p);
        duplicatesDropped(p);
        sharedDeck(p);
    }

    /** Island with a crossing longer than seaBridgeMaxSpan: one ferry. Re-planning the same vertex set adds no edge. */
    static void ferryReplan(RoadParams base) {
        RoadParams p = base.copy();
        p.seaBridgeMaxSpan = 120;
        RoadScene island = island();
        RoadGraph g = RoadChecks.plan(island, p, null);
        RoadGraph g2 = g;
        for (int round = 0; round < 3; round++) g2 = RoadChecks.plan(island, p, g2.copy());   // three detours / refreshes in a row
        RoadMetrics m = RoadMetrics.of(g, p), m2 = RoadMetrics.of(g2, p);
        System.out.println("rd5 ferry re-plan: first " + m.line() + " | after 3 re-plans e=" + m2.usable + " ferry=" + m2.ferries);
        RoadChecks.check(m.ferries == 1, "rd5: island with a short sea-bridge limit has a ferry (" + m.ferries + ")");
        RoadChecks.check(m2.usable == m.usable && m2.ferries == m.ferries, "rd5: re-plans add no edge (usable " + m.usable + " -> " + m2.usable + ", ferries " + m.ferries + " -> " + m2.ferries + ")");
        RoadChecks.check(maxPerPair(g2) == 1, "rd5: one usable edge per vertex pair after re-plans (" + maxPerPair(g2) + ")");
    }

    /** A saved plan that already carries an unstarted duplicate (made by the old code) loses it on the next re-plan. */
    static void duplicatesDropped(RoadParams p) {
        RoadScene island = island();
        RoadGraph g = RoadChecks.plan(island, p, null);
        RoadGraph dup = g.copy();
        int n = dup.edges.size();
        for (int i = 0; i < n; i++) {
            RoadEdge e = dup.edges.get(i);
            if (!e.usable()) continue;
            RoadEdge c = e.copyMeta();
            c.id = dup.nextEdge++;
            dup.edges.add(c);
        }
        RoadChecks.check(maxPerPair(dup) == 2, "rd5: the duplicate fixture has two edges per pair");
        RoadGraph clean = RoadChecks.plan(island, p, dup);
        RoadChecks.check(maxPerPair(clean) == 1, "rd5: unstarted duplicates dropped on re-plan (" + maxPerPair(clean) + " per pair)");
    }

    /** A second edge laid 4 blocks beside a bridged edge: none of its rail-column ops stands on the first one's deck. */
    static void sharedDeck(RoadParams p) {
        RoadScene river = new RoadScene("rd5-river", 1024, 13).terrain(72, 14, 220, 4).river(520, 0, 30, 4);
        river.vertex(0, 120, 512, RoadVertex.NODE).vertex(1, 900, 512, RoadVertex.NODE);
        RoadGraph g = RoadChecks.plan(river, p, null);
        RoadEdge first = null;
        for (RoadEdge e : g.edges) if (e.usable()) { for (byte k : e.kind) if (RoadKind.elevated(k)) first = e; }
        RoadChecks.check(first != null, "rd5: the river edge has a bridge");
        if (first == null) return;
        RoadEdge twin = first.copyMeta();
        twin.id = g.nextEdge++;
        for (int i = 0; i < twin.pz.length; i++) twin.pz[i] += 4;
        g.edges.add(twin);
        g.invalidate();
        RoadMask deck = g.pavementOfOthers(twin.id, p).get(0);
        RoadLine line = RoadCenterline.build(twin, p);
        RoadGroundProbe probe = RoadGroundProbe.forEdge(river, g, twin.id, p);
        int onDeck = 0, rails = 0;
        for (int sec = 0; sec < line.sections(RoadSection.SECTION); sec++) {
            List<int[]> ops = new ArrayList<>();
            RoadSection.ops(line, sec, p, probe, twin.id * 977L, (x, y, z, kind, lateral) -> ops.add(new int[]{x, y, z, kind}));
            for (int[] o : ops) {
                boolean railish = o[3] == RoadKind.OP_RAIL || o[3] == RoadKind.OP_POST || o[3] == RoadKind.OP_LANTERN || o[3] == RoadKind.OP_TRUSS_CHORD || o[3] == RoadKind.OP_TRUSS_WEB;
                if (!railish) continue;
                rails++;
                if (deck.test(o[0], o[2])) onDeck++;
            }
        }
        System.out.println("rd5 shared deck: rail ops " + rails + ", on the other road's deck " + onDeck);
        RoadChecks.check(rails > 0, "rd5: the twin bridge still has rails on its free side (" + rails + ")");
        RoadChecks.check(onDeck == 0, "rd5: no rail, post, lantern or truss on another road's deck (" + onDeck + ")");
    }

    static RoadScene island() {
        RoadScene island = new RoadScene("rd5-island", 1024, 22).terrain(72, 6, 220, 4);
        for (int x = 0; x < 1024; x++) for (int z = 0; z < 1024; z++) { if (x > 600 && !(Math.hypot(x - 860, z - 512) < 90)) { int i = x * 1024 + z; island.floor[i] = 50; island.water[i] = 70; } }
        island.vertex(0, 140, 512, RoadVertex.NODE).vertex(1, 860, 512, RoadVertex.NODE).vertex(2, 300, 200, RoadVertex.NODE);
        return island;
    }

    static int maxPerPair(RoadGraph g) {
        Map<Long, Integer> n = new HashMap<>();
        int best = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            long k = Math.min(e.a, e.b) * 100_000L + Math.max(e.a, e.b);
            best = Math.max(best, n.merge(k, 1, Integer::sum));
        }
        return best;
    }
}
