import com.yourname.radaraddon.campaign.road.*;

import java.util.*;

/**
 * RD-9 (user 11-03 "把已建好的路接缝补半砖也做了"): the seams of roads built before their junction partner. Two replays of a scene,
 * each audited as RD-7/RD-8 audit the plain build ({@link RoadReplay}):
 * <ul>
 *   <li><b>upgrade</b>: every section laid under the RD-7 rules (no junction merge, no slab where another road's hard width covers a
 *   column: what an existing world holds), then the one-time pass ({@link RoadSeams#junctions}) lays the seam band again;</li>
 *   <li><b>late partner</b>: the roads built one after the other, each knowing only the roads planned before it (the later roads do
 *   not exist yet); each section finished queues the done sections round it ({@link RoadSeams#partners}), laid again in its seam
 *   band as the builder does.</li>
 * </ul>
 * Gates: no one-block rise at a junction without its slab, no junction column topped by the road that does not hold it.
 */
final class RoadSeamChecks {
    static final class Result {
        final RoadReplay replay = new RoadReplay();
        final Set<Long> blocked = new HashSet<>();
        int seamSections, seamOps;
    }

    /** Lays one section into the replay; false when it met a kept block. */
    private static boolean lay(RoadScene s, RoadGraph g, RoadParams p, RoadEdge e, RoadLine line, int sec, boolean seam, Result r) {
        List<int[]> ops = new ArrayList<>();
        RoadGroundProbe probe = RoadGroundProbe.forEdge(s, g, e.id, p);
        RoadOps sink = (x, y, z, kind, lateral) -> ops.add(new int[]{x, y, z, kind, lateral});
        boolean ok = seam ? RoadSeams.ops(line, sec, p, probe, e.id * 977L, sink) : RoadSection.ops(line, sec, p, probe, e.id * 977L, sink);
        if (!ok) return false;
        if (seam) { r.seamSections++; r.seamOps += ops.size(); }
        for (int[] o : ops) r.replay.op(e.id, sec, o[0], o[1], o[2], o[3], o[4], o[4] > p.halfWidth + p.shoulders() && s.tree(o[0], o[1], o[2]));
        return true;
    }

    private static void done(RoadEdge e, int sec) {
        if (sec >> 6 >= e.done.length) e.done = Arrays.copyOf(e.done, (sec >> 6) + 1);
        e.done[sec >> 6] |= 1L << (sec & 63);
    }

    /** An existing world built under the RD-7 rules, then the one-time seam pass. {@code g}'s progress is restored afterwards. */
    static Result upgrade(RoadScene s, RoadGraph g, RoadParams p) {
        Result r = new Result();
        Map<RoadEdge, long[]> progress = new IdentityHashMap<>();
        for (RoadEdge e : g.edges) { progress.put(e, e.done); if (e.usable()) e.done = new long[0]; }
        RoadParams old = p.copy();
        old.mutation = RoadParams.MUT_NO_JUNCTION_MERGE;
        Map<Integer, RoadLine> lines = new HashMap<>();
        for (RoadEdge e : g.edges) if (e.usable()) lines.put(e.id, RoadCenterline.build(e, p));
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = lines.get(e.id);
            for (int sec = 0; sec < line.sections(RoadSection.SECTION); sec++) {
                done(e, sec);
                if (!lay(s, g, old, e, line, sec, false, r)) r.blocked.add(e.id * 100_000L + sec);
            }
        }
        if (!p.mut(RoadParams.MUT_NO_SEAM_REPAIR))
            for (long k : RoadSeams.junctions(g, p, lines::get)) {
                int id = (int) (k >>> 32), sec = (int) k;
                if (r.blocked.contains(id * 100_000L + sec)) continue;
                lay(s, g, p, g.edge(id), lines.get(id), sec, true, r);
            }
        r.replay.finish(g, p, r.blocked);
        for (Map.Entry<RoadEdge, long[]> en : progress.entrySet()) en.getKey().done = en.getValue();
        return r;
    }

    /**
     * The roads built in turn, each planned (and its probe built) with only the roads before it in the network; every section built
     * for the first time lays again the seam band of the done sections round it, as CampaignRoadBuilder does.
     */
    static Result latePartner(RoadScene s, RoadGraph g, RoadParams p) {
        Result r = new Result();
        List<RoadEdge> order = new ArrayList<>();
        for (RoadEdge e : g.edges) if (e.usable()) order.add(e);
        Map<Integer, RoadLine> lines = new HashMap<>();
        for (RoadEdge e : order) lines.put(e.id, RoadCenterline.build(e, p));
        Map<Integer, long[]> progress = new HashMap<>();
        for (int k = 0; k < order.size(); k++) {
            RoadGraph gk = g.copy();
            Set<Integer> known = new HashSet<>();
            for (int j = 0; j <= k; j++) known.add(order.get(j).id);
            for (RoadEdge e : gk.edges) {
                if (!e.usable()) continue;
                if (!known.contains(e.id)) e.state = RoadEdge.RETIRED;
                e.done = progress.getOrDefault(e.id, new long[0]).clone();
            }
            RoadEdge ek = gk.edge(order.get(k).id);
            RoadLine line = lines.get(ek.id);
            for (int sec = 0; sec < line.sections(RoadSection.SECTION); sec++) {
                done(ek, sec);
                if (!lay(s, gk, p, ek, line, sec, false, r)) { r.blocked.add(ek.id * 100_000L + sec); continue; }
                if (p.mut(RoadParams.MUT_NO_SEAM_REPAIR)) continue;
                for (long q : RoadSeams.partners(gk, p, ek.id, sec, lines::get)) {
                    int id = (int) (q >>> 32), s2 = (int) q;
                    if (r.blocked.contains(id * 100_000L + s2)) continue;
                    lay(s, gk, p, gk.edge(id), lines.get(id), s2, true, r);
                }
            }
            progress.put(ek.id, ek.done.clone());
        }
        Map<RoadEdge, long[]> keep = new IdentityHashMap<>();
        for (RoadEdge e : g.edges) { keep.put(e, e.done); if (e.usable()) e.done = progress.getOrDefault(e.id, new long[0]); }
        r.replay.finish(g, p, r.blocked);
        for (Map.Entry<RoadEdge, long[]> en : keep.entrySet()) en.getKey().done = en.getValue();
        return r;
    }

    static void gates(RoadScene s, RoadGraph g, RoadParams p) {
        for (int pass = 0; pass < 2; pass++) {
            Result r = pass == 0 ? upgrade(s, g, p) : latePartner(s, g, p);
            String what = pass == 0 ? "upgrade" : "late partner";
            RoadReplay q = r.replay;
            System.out.println("  seams " + s.name + " " + what + ": seam sections " + r.seamSections + " (" + r.seamOps + " ops), " + q.line());
            RoadChecks.check(q.risesJunction + q.risesOther == 0, s.name + ": RD-9 " + what + ": one-block rises at a junction with no slab " + q.risesJunction + " + " + q.risesOther + " between roads" + (q.junctionAt.isEmpty() ? "" : " first " + q.junctionAt));
            RoadChecks.check(q.misplaced == 0, s.name + ": RD-9 " + what + ": junction columns topped by the road that does not hold them " + q.misplaced + "/" + q.junctionColumns + (q.misplacedAt.isEmpty() ? "" : " first " + q.misplacedAt));
        }
    }
}
