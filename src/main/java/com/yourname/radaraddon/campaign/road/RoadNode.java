package com.yourname.radaraddon.campaign.road;

/** A* search node of RoadRouter (one per visited cell). Top-level type. */
final class RoadNode {
    final int cx, cz;
    double g = Double.POSITIVE_INFINITY, f;
    RoadNode parent;
    boolean closed;

    RoadNode(int cx, int cz) {
        this.cx = cx;
        this.cz = cz;
    }
}
