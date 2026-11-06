package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S5 (user 11-06 in game: town defenders built on roofs / in courtyards wedged between house walls, one standing on its end, some
 * sunk in the ground): where a defending T-72's hull may be built in a town, decided on what the game reads around one candidate cell.
 * The game side ({@code CampaignGroundTanks.siegeSpot}) reads, over the hull's square (its largest half extent, rotation-proof, plus a
 * block of margin), each column's top block and whether the three blocks under it are solid, and whether the hull's box over the floor
 * is clear; this class says yes or why not. Pure Java, top-level.
 */
public final class SiegeSpotCheck {
    public static final int OK = 0, UNLOADED = 1, OFF_LEVEL = 2, ROOF = 3, UNEVEN = 4, BLOCKED = 5, WATER = 6;
    public static final String[] WHY = {"open street", "chunk not loaded", "not at street level", "roof or floor over a room",
            "uneven ground under the hull", "walls or blocks in the hull's box", "water"};
    /** The floor may be this far above / below the sector's street level (a hills town's terraces; a roof stands higher). */
    public static final int LEVEL_SLACK = 4;
    /** Solid blocks needed under each column's top: ground, not a roof over a room. */
    public static final int SOLID_BELOW = 3;

    private SiegeSpotCheck() {
    }

    /**
     * floor: the centre column's top block y; street: the sector seed's street level (block y of the pavement); tops / solidBelow: per
     * column of the hull's square; boxClear: nothing but air / plants / old wrecks in the hull's box over the floor; wet: fluid at the floor.
     */
    public static int verdict(boolean loaded, int floor, int street, int[] tops, boolean[] solidBelow, boolean boxClear, boolean wet) {
        if (!loaded) return UNLOADED;
        if (wet) return WATER;
        if (Math.abs(floor - street) > LEVEL_SLACK) return OFF_LEVEL;
        for (int i = 0; i < tops.length; i++) {
            if (tops[i] == Integer.MIN_VALUE) return UNLOADED;
            if (tops[i] > floor || tops[i] < floor - 1) return UNEVEN;
            if (!solidBelow[i]) return ROOF;
        }
        return boxClear ? OK : BLOCKED;
    }
}
