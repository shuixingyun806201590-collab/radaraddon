package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S5 (11-12 audit): a square patch of ground columns read once for {@link SiegeSpotSearch} - per column its top block y
 * ({@link Integer#MIN_VALUE}: chunk not loaded, never read), whether the {@link SiegeSpotCheck#SOLID_BELOW} blocks under the top are
 * solid (a roof has a room under it; water is not solid), and its ceiling: the highest y over the top that is still clear before the
 * first obstacle (air, plants, old wrecks; a hull needs the box over the floor clear), read up to {@link SiegeSpotCheck#DROP} + the
 * hull's height over the top (a column {@code DROP} under the floor needs that much). The game fills it from the world
 * ({@code CampaignGroundTanks.siegeSpot}), the offline checks from a planned town. Pure Java, top-level.
 */
public final class SiegeSpotPatch {
    public final int x0, z0, side;
    public final int[] top, ceil;
    public final boolean[] solid;

    /** A patch of side x side columns with its north-west corner at (x0, z0); every column starts unloaded. */
    public SiegeSpotPatch(int x0, int z0, int side) {
        this.x0 = x0;
        this.z0 = z0;
        this.side = side;
        top = new int[side * side];
        ceil = new int[side * side];
        solid = new boolean[side * side];
        java.util.Arrays.fill(top, Integer.MIN_VALUE);
    }

    /** A patch centred on (cx, cz) wide enough to try every centre within reach with a hull square of half extent half. */
    public static SiegeSpotPatch around(int cx, int cz, int reach, int half) {
        int r = reach + half;
        return new SiegeSpotPatch(cx - r, cz - r, 2 * r + 1);
    }

    public boolean inside(int x, int z) {
        return x >= x0 && z >= z0 && x < x0 + side && z < z0 + side;
    }

    public int index(int x, int z) {
        return (z - z0) * side + (x - x0);
    }

    /** Column (x, z): its top block y, solid ground under it, and its ceiling (top when nothing over it is clear). */
    public void set(int x, int z, int top, boolean solid, int ceil) {
        if (!inside(x, z)) return;
        int i = index(x, z);
        this.top[i] = top;
        this.solid[i] = solid;
        this.ceil[i] = ceil;
    }

    /** The top block y of (x, z); {@link Integer#MIN_VALUE} outside the patch or not loaded. */
    public int topAt(int x, int z) {
        return inside(x, z) ? top[index(x, z)] : Integer.MIN_VALUE;
    }
}
