package com.yourname.radaraddon.campaign.road;

/**
 * The real ground a section is built on (loaded chunks in the game, the synthetic height field offline). Column classes
 * follow CampaignBases.clearable: natural blocks may be cleared or replaced, anything that looks like a player's stays.
 */
public interface RoadGroundProbe {
    int AIR = 0, FLUID = 1, PLANT = 2, NATURAL = 3, KEEP = 4;

    /** First free y above the real ground (through vegetation and leaves; water counts as free). */
    int floor(int x, int z);

    /** What stands at a block: AIR, FLUID, PLANT (replaceable / leaves / logs), NATURAL (dirt, stone, sand...), KEEP (player, block entity, protected, bedrock). */
    int classify(int x, int y, int z);

    /** RD-3: a natural tree block (log or non-persistent leaves) the road may fell; never true for a KEEP block. */
    default boolean tree(int x, int y, int z) {
        return false;
    }

    /** RD-3: a natural block that falls when unsupported (sand, gravel): a cut must not leave one over a removed block. */
    default boolean falls(int x, int y, int z) {
        return false;
    }

    /** RD-3 round 11: the column's chunk is loaded. Where it is not, floor() and classify() know nothing (the game answers the
     *  build height and KEEP), so nothing may be decided, let alone remembered, from them. */
    default boolean loaded(int x, int z) {
        return true;
    }

    /** RD-3 round 10: this column lies on the pavement or shoulders of a planned road (any edge, this one included), so roadside
     *  dressing keeps off it. Without a road network the answer is no. */
    default boolean road(int x, int z) {
        return false;
    }

    /** RD-5: this column is the drivable surface of another road (where a bridge's rails must not stand). */
    default boolean otherRoad(int x, int z) {
        return false;
    }

    /** RD-7: this column lies on the hard width (pavement and shoulders; deck and rails) of another road, where this road's batter,
     *  topsoil and verge plants must not go. */
    default boolean otherHard(int x, int z) {
        return false;
    }

    /**
     * RD-8 (junctions where two roads meet at different heights): the columns other roads lay at (x, z). One entry per other usable
     * road whose hard width (pavement and shoulders; deck and rails) covers the column, as its own sections lay it: walking level,
     * lateral, waypoint kind, edge id and whether the section laying it is done ({@link RoadLevels#answer}), written to {@code out}
     * (as many as fit); returns how many. Without a road network none.
     */
    default int others(int x, int z, long[] out) {
        return 0;
    }

    /** RD-8: id of the edge this probe builds ({@link #forEdge}; ties at a junction go to the lower id), -1 when none. */
    default int edge() {
        return -1;
    }

    /** Lowest and highest buildable y. */
    int minY();

    int maxY();

    /** {@code base} that also knows where the roads are: the hard width (pavement and shoulders) of every usable edge. */
    static RoadGroundProbe withRoads(RoadGroundProbe base, RoadMask roads) {
        return new RoadGroundProbe() {
            @Override public int floor(int x, int z) { return base.floor(x, z); }
            @Override public int classify(int x, int y, int z) { return base.classify(x, y, z); }
            @Override public boolean tree(int x, int y, int z) { return base.tree(x, y, z); }
            @Override public boolean falls(int x, int y, int z) { return base.falls(x, y, z); }
            @Override public boolean road(int x, int z) { return roads.test(x, z) || base.road(x, z); }
            @Override public boolean otherRoad(int x, int z) { return base.otherRoad(x, z); }
            @Override public boolean otherHard(int x, int z) { return base.otherHard(x, z); }
            @Override public int others(int x, int z, long[] out) { return base.others(x, z, out); }
            @Override public int edge() { return base.edge(); }
            @Override public boolean loaded(int x, int z) { return base.loaded(x, z); }
            @Override public int minY() { return base.minY(); }
            @Override public int maxY() { return base.maxY(); }
        };
    }

    /** {@link #withRoads} for one edge of {@code g}: also knows the other edges' drivable surface (RD-5), hard width (RD-7) and
     *  columns with their levels (RD-8). */
    static RoadGroundProbe forEdge(RoadGroundProbe base, RoadGraph g, int edgeId, RoadParams p) {
        if (g.construction != null) return forEdge(base, g.construction, edgeId, p);
        RoadGroundProbe roads = withRoads(base, g.hardMask(p));
        java.util.List<RoadMask> others = g.pavementOfOthers(edgeId, p), hardOthers = g.hardOfOthers(edgeId, p);
        java.util.Map<Long, RoadEdge[]> chunks = g.hardChunks(p);
        return new RoadGroundProbe() {
            @Override public int floor(int x, int z) { return roads.floor(x, z); }
            @Override public int classify(int x, int y, int z) { return roads.classify(x, y, z); }
            @Override public boolean tree(int x, int y, int z) { return roads.tree(x, y, z); }
            @Override public boolean falls(int x, int y, int z) { return roads.falls(x, y, z); }
            @Override public boolean road(int x, int z) { return roads.road(x, z); }
            @Override public boolean otherRoad(int x, int z) { for (RoadMask m : others) if (m.test(x, z)) return true; return false; }
            @Override public boolean otherHard(int x, int z) { for (RoadMask m : hardOthers) if (m.test(x, z)) return true; return false; }
            @Override public int others(int x, int z, long[] out) {
                RoadEdge[] near = chunks.get(RoadMask.chunkKey(x, z));
                if (near == null) return 0;
                int n = 0;
                for (int k = 0; k < near.length && n < out.length; k++) {
                    RoadEdge e = near[k];
                    // the hard mask holds every column the edge lays hard (a superset): only there are its columns looked up
                    if (e.id == edgeId || !e.usable() || !g.hardOf(e, p).test(x, z)) continue;
                    long c = g.levels(e, p).get(x, z);
                    if (c != 0 && RoadLevels.hard(c, p)) out[n++] = RoadLevels.answer(c, e.id, RoadLevels.done(e, RoadLevels.section(c)));
                }
                return n;
            }
            @Override public int edge() { return edgeId; }
            @Override public boolean loaded(int x, int z) { return roads.loaded(x, z); }
            @Override public int minY() { return roads.minY(); }
            @Override public int maxY() { return roads.maxY(); }
        };
    }
}
