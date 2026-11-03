import com.yourname.radaraddon.campaign.road.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RD-7 (user 11-03 screenshot: step slabs replaced by verge flowers, stray slabs on the grass beside the road, none where a bridge
 * deck meets the road): lays a scene's sections one after the other as CampaignRoadBuilder does, a later op at the same block
 * replacing an earlier one, and audits the blocks the player ends up with. Only blocks the audit looks at are kept (road body,
 * step slabs, and whatever is laid over them later).
 */
final class RoadReplay {
    private static final int[][] NB = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    /** block -> {kind, edge, section, lateral, x, y, z, edge * 100000 + section of the last body block laid there (-1 none)} */
    private final Map<Long, int[]> world = new HashMap<>();
    /** every step slab laid: block -> {edge, section, x, y, z} */
    private final Map<Long, int[]> slabs = new HashMap<>();
    /** step slabs laid / gone at the end (another op over them: same edge, other edge) / standing at no step / on a bridge deck */
    int laid, lost, lostOther, stray, onDeck;
    /** one-block rises between drivable columns with no slab on the low side: of one road, of one road where another road's hard
     *  width covers a column (a junction), between two roads */
    int rises, risesJunction, risesOther;
    /** a road body block (pavement, shoulder, deck) of one section replaced by another section's batter clear, topsoil, verge plant
     *  or retaining wall */
    int softOverBody;
    String lostAt = "", strayAt = "", riseAt = "", softAt = "";

    /** {@code tree}: the scene had a tree block here. Felling asks the live world in the game, where a road block laid over the
     *  trunk's foot is no tree any more; the scene's ground does not change, so such a clear is not replayed over a laid block. */
    void op(int edge, int section, int x, int y, int z, int kind, int lateral, boolean tree) {
        long k = RoadChecks.key3(x, y, z);
        int[] w = world.get(k);
        boolean body = body(kind);
        if (w == null && !body && kind != RoadKind.OP_STEP_SLAB) return;
        if (w != null && tree && kind == RoadKind.OP_CLEAR && w[0] != RoadKind.OP_CLEAR) return;
        int laidBy = body ? edge * 100_000 + section : w != null ? w[7] : -1;
        world.put(k, new int[]{kind, edge, section, lateral, x, y, z, laidBy});
        if (kind == RoadKind.OP_STEP_SLAB) slabs.put(k, new int[]{edge, section, x, y, z});
    }

    static boolean body(int kind) {
        return RoadKind.pavement(kind) || kind == RoadKind.OP_DECK || kind == RoadKind.OP_SHOULDER;
    }

    void finish(RoadGraph g, RoadParams p) {
        int hw = p.halfWidth;
        Map<Long, Integer> top = new HashMap<>();      // column -> highest body block
        Map<Long, int[]> topOp = new HashMap<>();      // column -> that block's entry
        for (int[] w : world.values()) {
            if (!body(w[0])) continue;
            long c = RoadScene.key(w[4], w[6]);
            Integer t = top.get(c);
            if (t == null || w[5] > t) { top.put(c, w[5]); topOp.put(c, w); }
        }
        laid = slabs.size();
        for (Map.Entry<Long, int[]> en : slabs.entrySet()) {
            int[] w = world.get(en.getKey()), o = en.getValue();
            int x = o[2], y = o[3], z = o[4];
            if (w[0] != RoadKind.OP_STEP_SLAB) {
                if (w[1] != o[0]) lostOther++; else lost++;
                if (lostAt.isEmpty()) lostAt = x + "," + y + "," + z + " (edge " + o[0] + " section " + o[1] + ") under " + RoadKind.OP_NAMES[w[0]] + " of edge " + w[1] + " section " + w[2];
                continue;
            }
            Integer under = top.get(RoadScene.key(x, z));
            boolean step = false;
            for (int[] d : NB) { Integer nb = top.get(RoadScene.key(x + d[0], z + d[1])); if (nb != null && nb == y) step = true; }
            if (!step || under == null || under != y - 1) { if (stray++ == 0) strayAt = x + "," + y + "," + z + " (edge " + o[0] + " section " + o[1] + ") body under it " + under; }
            else if (topOp.get(RoadScene.key(x, z))[0] == RoadKind.OP_DECK) onDeck++;
        }
        Map<Integer, List<RoadMask>> others = new HashMap<>();
        for (int[] w : topOp.values()) {
            if (!(RoadKind.pavement(w[0]) || w[0] == RoadKind.OP_DECK) || w[3] > hw) continue;
            int x = w[4], y = w[5], z = w[6];
            int[] above = world.get(RoadChecks.key3(x, y + 1, z));
            if (above != null && above[0] == RoadKind.OP_STEP_SLAB) continue;
            for (int[] d : NB) {
                int[] nb = topOp.get(RoadScene.key(x + d[0], z + d[1]));
                if (nb == null || nb[5] != y + 1 || nb[3] > hw || !(RoadKind.pavement(nb[0]) || nb[0] == RoadKind.OP_DECK)) continue;
                if (nb[1] != w[1]) { risesOther++; break; }
                List<RoadMask> o = others.computeIfAbsent(w[1], e -> g.hardOfOthers(e, p));
                boolean junction = false;
                for (RoadMask m : o) if (m.test(x, z) || m.test(x + d[0], z + d[1])) junction = true;
                if (junction) { risesJunction++; break; }
                if (rises++ == 0) riseAt = x + "," + y + "," + z + " " + RoadKind.OP_NAMES[w[0]] + " (edge " + w[1] + " section " + w[2] + ") -> " + RoadKind.OP_NAMES[nb[0]] + " (section " + nb[2] + ")";
                break;
            }
        }
        for (int[] w : world.values()) {
            boolean soft = w[0] == RoadKind.OP_TOPSOIL || w[0] == RoadKind.OP_VERGE_PLANT || w[0] == RoadKind.OP_RETAIN || (w[0] == RoadKind.OP_CLEAR && w[3] > hw + 3);
            if (soft && w[7] >= 0 && w[7] != w[1] * 100_000 + w[2]) { if (softOverBody++ == 0) softAt = w[4] + "," + w[5] + "," + w[6] + " " + RoadKind.OP_NAMES[w[0]] + " (edge " + w[1] + " section " + w[2] + ") over the body of edge " + w[7] / 100_000 + " section " + w[7] % 100_000; }
        }
    }

    String line() {
        return "step slabs " + laid + " (on decks " + onDeck + "), lost " + lost + " + " + lostOther + " to another road, stray " + stray + ", rises without slab " + rises
                + " (junctions " + risesJunction + ", between roads " + risesOther + "), body under soft ops " + softOverBody;
    }
}
