package com.yourname.radaraddon.campaign.road;

import com.yourname.radaraddon.worldgen.continent.BridgeMaterial;

/** Per-waypoint road kind and per-block construction op kinds (RD-1). Plain constants: serialized as bytes. */
public final class RoadKind {
    private RoadKind() {}

    // waypoint kinds
    public static final byte GROUND = 0, CUT = 1, FILL = 2, CAUSEWAY = 3, BRIDGE = 4, VIADUCT = 5, GAP = 6, APRON = 7,
            CANYON = 8, STRAIT = 9; // STRAIT tags the wider columns of an H2 in memory

    // construction op kinds (RoadSection → builder palette)
    public static final int OP_SURFACE = 0, OP_SURFACE_EDGE = 1, OP_SHOULDER = 2, OP_FILL = 3, OP_WALL = 4, OP_CLEAR = 5,
            OP_DECK = 6, OP_RAIL = 7, OP_PIER = 8, OP_DRAIN = 9,
            // RD-3 dressing (user 10-30 reference: stone arch bridge): a rail post on every pier with a lantern on it; upside-down
            // stairs for the deck cornice and the arch soffit between piers (OP_STAIR_TOP + facing: 0 north, 1 east, 2 south, 3 west,
            // the stair's full back toward that side); a top slab at the crown of each arch.
            OP_POST = 10, OP_LANTERN = 11, OP_STAIR_TOP = 12, OP_SLAB_TOP = 16,
            // RD-3 tunnels (user 10-30 reference: stone portal): bore lining, portal headwall, the arch trim round the opening, a
            // lantern hanging from the crown
            OP_LINING = 17, OP_PORTAL = 18, OP_PORTAL_TRIM = 19, OP_LIGHT = 20,
            // RD-3 steel truss sea bridge (user 10-30 reference: railway truss bridge): chords and cross beams, web members, the girder
            // under the deck
            OP_TRUSS_CHORD = 21, OP_TRUSS_WEB = 22, OP_GIRDER = 23,
            // RD-3: a bottom slab on the low side of a one-block step in the pavement (two half steps instead of one full block)
            OP_STEP_SLAB = 24,
            // RD-3 round 9 dressing (user 10-31 "增加细节或者沉浸感", RoadDressing): pavement near a node paved like a town street and
            // overgrown in the wild; topsoil and verge plants on cut ground; lamp posts; standing signs (+ facing) naming the far end;
            // navigation lights under a wide-water deck and lighthouses at its ends; rest stops (pad, benches + facing, hay, a water
            // cauldron); retaining walls at the foot of tall cuts; node checkpoints beside the road (sandbags, guard booth, flag)
            OP_SURFACE_TOWN = 25, OP_SURFACE_WILD = 26, OP_TOPSOIL = 27, OP_VERGE_PLANT = 28, OP_LAMP_POST = 29, OP_SIGN = 30,
            OP_NAV_LIGHT = 34, OP_BEACON = 35, OP_TOWER = 36, OP_BENCH = 37, OP_HAY = 41, OP_CAULDRON = 42, OP_PAD = 43, OP_RETAIN = 44,
            OP_SANDBAG = 45, OP_BOOTH = 46, OP_ROOF = 47, OP_FLAG = 48;
    public static final int OP_BRIDGE = 49;
    public static final String[] OP_NAMES = BridgeMaterial.append(new String[]{"surface", "edge", "shoulder", "fill", "wall", "clear", "deck", "rail", "pier", "drain", "post", "lantern",
            "stair-n", "stair-e", "stair-s", "stair-w", "slab", "lining", "portal", "trim", "light", "chord", "web", "girder", "step",
            "town", "wild", "topsoil", "verge-plant", "lamp-post", "sign-n", "sign-e", "sign-s", "sign-w", "nav-light", "beacon", "tower",
            "bench-n", "bench-e", "bench-s", "bench-w", "hay", "cauldron", "pad", "retain", "sandbag", "booth", "roof", "flag"}, false);
    public static final int OPS = OP_NAMES.length;

    /** Pavement ops (the drivable surface). */
    public static boolean pavement(int op) {
        return op == OP_SURFACE || op == OP_SURFACE_EDGE || op == OP_SURFACE_TOWN || op == OP_SURFACE_WILD;
    }

    /** Facing index (0 N, 1 E, 2 S, 3 W) of a horizontal vector (Minecraft: north = -Z, east = +X). */
    public static int facing(double fx, double fz) {
        if (Math.abs(fx) > Math.abs(fz)) return fx > 0 ? 1 : 3;
        return fz > 0 ? 2 : 0;
    }

    public static boolean elevated(byte k) {
        return k == BRIDGE || k == VIADUCT || k == CANYON || k == STRAIT;
    }

    public static boolean built(byte k) {
        return k != GAP && k != APRON;
    }

    public static String name(byte k) {
        return switch (k) {
            case GROUND -> "ground"; case CUT -> "cut"; case FILL -> "fill"; case CAUSEWAY -> "causeway"; case BRIDGE -> "bridge";
            case VIADUCT -> "viaduct"; case CANYON -> "canyon"; case STRAIT -> "strait"; case GAP -> "gap"; case APRON -> "apron"; default -> "?" + k;
        };
    }
}
