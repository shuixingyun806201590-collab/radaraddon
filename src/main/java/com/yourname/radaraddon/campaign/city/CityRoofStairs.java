package com.yourname.radaraddon.campaign.city;

/**
 * User 11-08 ("有个房子的屋顶有问题 台阶建反了"): four templates (the 1941 wooden barracks' and the town hall's hipped roofs, the
 * Speicher turret's and the shipping office's clock-tower copper caps) laid their roof stairs back to front - the tall half on the
 * eave, a trough between the courses, the attic showing through. tools/ai/city_kit.py lays them right now and its gate
 * (reversed_roof_stairs) keeps them so; this finds such a stair among what a town built, by its neighbours, so towns built before
 * are mended in the game (CampaignCityRoofFix). A bottom stair under the open sky (nothing of the town over it) is turned round when
 * <ul>
 * <li>the next course up stands behind its step side and nothing of the town over its tall back (where two houses' roofs meet,
 * the neighbour's wall stands there: left);</li>
 * <li>or, the last course under a ridge or a cap, the full block beside it is on its step side and its tall back looks over the
 * course below;</li>
 * <li>or, at a hip's corner (no course straight up either side, its own course's stairs on two sides at its height), the one
 * course up on a diagonal lies behind it.</li>
 * </ul>
 * Offline over the templates as they were: 747 of their 767 back-to-front stairs (not the 12 against the town hall's tower nor the
 * 8 at the very top of the clock towers), none wrong, nothing found in the fixed templates; over every scene's whole plan (streets,
 * stations, earthworks, bridges): nothing found (tools/ai/test_city_roof_stairs.py). Pure: no game class.
 */
public final class CityRoofStairs {
    private CityRoofStairs() {}

    /** How far up its column a stair must have nothing of the town over it (a roof is under the sky; a chair is under a ceiling). */
    public static final int COLUMN = 32;

    /** The facing a bottom stair (its id, facing) at x, y, z should have, or null when it is right or not a roof's. */
    public static String turned(String id, String facing, int x, int y, int z, CityRoofBlocks b) {
        if (id == null || !id.endsWith("_stairs")) return null;
        int dx, dz;
        switch (facing) {
            case "north": dx = 0; dz = -1; break;
            case "south": dx = 0; dz = 1; break;
            case "east": dx = 1; dz = 0; break;
            case "west": dx = -1; dz = 0; break;
            default: return null;
        }
        if (b.id(x, y + 1, z) != null) return null;
        for (int k = y + 2; k <= y + COLUMN; k++) if (cover(b.id(x, k, z))) return null;
        String fam = id.substring(0, id.length() - "_stairs".length());
        String over = b.id(x + dx, y + 1, z + dz);                      // over its tall back: open on a roof laid back to front
        boolean back = course(b.id(x - dx, y + 1, z - dz), fam);
        if (back && over == null) return opposite(facing);
        if (back || over != null) return null;                         // a valley between two houses' roofs, a wall, the next course
        if (full(b.id(x - dx, y, z - dz), fam) && b.id(x + dx, y, z + dz) == null && course(b.id(x + dx, y - 1, z + dz), fam)) return opposite(facing);
        if (course(b.id(x + dz, y + 1, z + dx), fam) || course(b.id(x - dz, y + 1, z - dx), fam)) return null;
        // a hip's corner has its own course's stairs on two sides at its height (CITY-32 plans: two benches on a slope, one a block
        // over the other on a diagonal, were taken for one)
        int beside = 0;
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { String o = b.id(x + d[0], y, z + d[1]); if (o != null && o.endsWith("_stairs")) beside++; }
        if (beside < 2) return null;
        int n = 0, ex = 0, ez = 0;
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2)
                if (course(b.id(x + sx, y + 1, z + sz), fam)) { n++; ex = sx; ez = sz; }
        return n == 1 && dx * ex + dz * ez < 0 ? opposite(facing) : null;
    }

    /** A roof course: a stair, or a block of the stair's own family. */
    static boolean course(String id, String fam) {
        return id != null && (id.endsWith("_stairs") || id.startsWith(fam));
    }

    /** A full block of the stair's family (the ridge, a cap's core). */
    static boolean full(String id, String fam) {
        return id != null && id.startsWith(fam) && !id.endsWith("_stairs") && !id.endsWith("_slab") && !id.endsWith("_wall");
    }

    /** Something over a stair that roofs it: not a chain, a lantern, a rod, glass, bars, a fence, a banner or a sign. */
    static boolean cover(String id) {
        return id != null && !id.contains("chain") && !id.contains("lantern") && !id.endsWith("_rod") && !id.contains("pane")
                && !id.contains("bars") && !id.contains("fence") && !id.contains("banner") && !id.contains("sign") && !id.equals("light");
    }

    public static String opposite(String facing) {
        switch (facing) {
            case "north": return "south";
            case "south": return "north";
            case "east": return "west";
            default: return "east";
        }
    }
}
