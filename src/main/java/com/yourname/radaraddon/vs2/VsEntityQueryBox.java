package com.yourname.radaraddon.vs2;

/**
 * Pure rules for a box handed to {@code Level.getEntities}: VS's "Get Entities Mixin" logs
 * {@code Collision box is too big! ... returning empty list} and answers nothing for a box with a side over ~1000 blocks, and a box with one
 * corner in a shipyard (|x| or |z| in the millions) and the other in the world is always that big (LOG-1, server logs 10-30). No Minecraft
 * types, so tools/ai/test_vs_query_box.py compiles it with plain javac.
 */
public final class VsEntityQueryBox {
    /** A corner at or past this |x| or |z| is a shipyard coordinate (VS shipyards start around 28.7 million blocks out). */
    public static final double SHIPYARD_EDGE = 100_000.0;
    /** Largest side we query in one call; VS refuses at ~1000. */
    public static final double MAX_SPAN = 900.0;

    private VsEntityQueryBox() {}

    public static boolean shipyardPoint(double x, double z) {
        return Math.abs(x) >= SHIPYARD_EDGE || Math.abs(z) >= SHIPYARD_EDGE;
    }

    /**
     * A box spanning a shipyard point and a world point (or a non-finite horizontal bound). Checking the two corners alone is not enough:
     * the box of shipyard point (-2.68e7, 1.229e7) and world point (1050, -4502) has min corner (-2.68e7, -4502) and max corner
     * (1050, 1.229e7), both "in a shipyard" by one axis (log 10-30, class A). No real box spans SHIPYARD_EDGE on one axis.
     */
    public static boolean mixesShipyardAndWorld(double minX, double minZ, double maxX, double maxZ) {
        if (!Double.isFinite(minX) || !Double.isFinite(maxX) || !Double.isFinite(minZ) || !Double.isFinite(maxZ)) return true;
        if (shipyardPoint(minX, minZ) != shipyardPoint(maxX, maxZ)) return true;
        return Math.abs(maxX - minX) >= SHIPYARD_EDGE || Math.abs(maxZ - minZ) >= SHIPYARD_EDGE;
    }

    /** VS would refuse this box: mixed frames, or any side over MAX_SPAN. */
    public static boolean tooBig(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if (mixesShipyardAndWorld(minX, minZ, maxX, maxZ)) return true;
        return maxX - minX > MAX_SPAN || maxY - minY > MAX_SPAN || maxZ - minZ > MAX_SPAN;
    }
}
