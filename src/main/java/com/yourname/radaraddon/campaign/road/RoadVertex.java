package com.yourname.radaraddon.campaign.road;

/** A place the road network connects: campaign node, depot, captured site, or the zone gate (entry on the player side). */
public final class RoadVertex {
    public static final int NODE = 0, DEPOT = 1, SITE = 2, GATE = 3, CITY = 4;
    public final int id, x, z, kind;

    public RoadVertex(int id, int x, int z, int kind) {
        this.id = id;
        this.x = x;
        this.z = z;
        this.kind = kind;
    }

    /** Identity for incremental updates: same id at the same place = same vertex, edges are kept. */
    public long key() {
        return ((long) id << 48) ^ ((long) (x & 0xffffff) << 24) ^ (z & 0xffffff);
    }

    public double dist(RoadVertex o) {
        return Math.hypot(x - o.x, z - o.z);
    }

    @Override
    public String toString() {
        return "v" + id + "(" + x + "," + z + ")";
    }
}
