package com.yourname.radaraddon.campaign.road;

/** Per-waypoint road kind and per-block construction op kinds (RD-1). Plain constants: serialized as bytes. */
public final class RoadKind {
    private RoadKind() {}

    // waypoint kinds
    public static final byte GROUND = 0, CUT = 1, FILL = 2, CAUSEWAY = 3, BRIDGE = 4, VIADUCT = 5, GAP = 6, APRON = 7;

    // construction op kinds (RoadSection → builder palette)
    public static final int OP_SURFACE = 0, OP_SURFACE_EDGE = 1, OP_SHOULDER = 2, OP_FILL = 3, OP_WALL = 4, OP_CLEAR = 5,
            OP_DECK = 6, OP_RAIL = 7, OP_PIER = 8, OP_DRAIN = 9;
    public static final int OPS = 10;
    public static final String[] OP_NAMES = {"surface", "edge", "shoulder", "fill", "wall", "clear", "deck", "rail", "pier", "drain"};

    public static boolean elevated(byte k) {
        return k == BRIDGE || k == VIADUCT;
    }

    public static boolean built(byte k) {
        return k != GAP && k != APRON;
    }

    public static String name(byte k) {
        return switch (k) {
            case GROUND -> "ground"; case CUT -> "cut"; case FILL -> "fill"; case CAUSEWAY -> "causeway"; case BRIDGE -> "bridge";
            case VIADUCT -> "viaduct"; case GAP -> "gap"; case APRON -> "apron"; default -> "?" + k;
        };
    }
}
