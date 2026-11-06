package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S0: one capture sector's seed - its kind, its name in the player's words, where it is anchored. The sector itself is
 * every city cell nearer this seed than any other (weighted; {@link SiegeSectors}); the radius only spaces the seeds apart.
 * Pure Java (no Minecraft), top-level (project rule for data types).
 */
public final class SiegeZone {
    public static final int SQUARE = 0, AIRPORT = 1, STATION = 2, HARBOUR = 3, HOME = 4;
    /** Seed spacing radius per kind (PL-016 4.2), metres = cells. */
    public static final int[] RADIUS = {30, 40, 32, 36, 28};
    /** Voronoi weight per kind (distance divided by it): the square a little smaller, the big works a little larger. */
    public static final double[] WEIGHT = {0.8, 1.12, 1.12, 1.12, 1.0};
    static final String[] NAMES = {"广场", "机场", "火车站", "港口", "居民区"};

    public final int kind;
    /** "A".."D" for a residential sector, "" otherwise. */
    public final String letter;
    public final int x, z, level;

    public SiegeZone(int kind, String letter, int x, int z, int level) {
        this.kind = kind;
        this.letter = letter == null ? "" : letter;
        this.x = x;
        this.z = z;
        this.level = level;
    }

    public String name() {
        return letter.isEmpty() ? NAMES[kind] : NAMES[kind] + " " + letter;
    }

    @Override
    public String toString() {
        return name() + "@" + x + "," + z;
    }
}
