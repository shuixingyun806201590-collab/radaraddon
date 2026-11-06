package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S5 (user 11-06 in game: town defenders built on roofs / in courtyards wedged between house walls, one standing on its end, some
 * sunk in the ground): where a defending T-72's hull may be built in a town, decided on what the game reads around one candidate cell.
 * The game side ({@code CampaignGroundTanks.siegeSpot}) reads, over the hull's square (its largest half extent, rotation-proof, plus a
 * block of margin), each column's top block and whether the three blocks under it are solid, and whether the hull's box over the floor
 * is clear; this class says yes or why not. Pure Java, top-level.
 * <p>
 * 11-06 (second report, after a world reload: five defenders built in a row on the beach by the player's spawn, one on the water, far
 * from the besieged town): a cell must also lie in one of the town's sectors, away from campaign nodes, the world spawn and players
 * ({@link #place}); a defender standing outside its town is put back on its sector's seed ({@link #inTown}).
 */
public final class SiegeSpotCheck {
    public static final int OK = 0, UNLOADED = 1, OFF_LEVEL = 2, ROOF = 3, UNEVEN = 4, BLOCKED = 5, WATER = 6, OUTSIDE = 7, NODE = 8,
            SPAWN = 9, PLAYER = 10;
    public static final String[] WHY = {"open street", "chunk not loaded", "not at street level", "roof or floor over a room",
            "uneven ground under the hull", "walls or blocks in the hull's box", "water", "outside the town's sectors",
            "too near a campaign node", "too near the world spawn", "a player too close"};
    /** The floor may be this far above / below the sector's street level (a hills town's terraces; a roof stands higher). */
    public static final int LEVEL_SLACK = 4;
    /** Solid blocks needed under each column's top: ground, not a roof over a room. */
    public static final int SOLID_BELOW = 3;
    /** No hull within this of a campaign node's centre, the world spawn, a player (metres). */
    public static final double NODE_KEEP = 48.0, SPAWN_KEEP = 48.0, PLAYER_KEEP = 12.0;
    /** A defender this far past its town's radius (and in no sector) is out of town: virtual, real hull (it may chase a little). */
    public static final double VIRTUAL_SLACK = 16.0, REAL_SLACK = 96.0;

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

    /**
     * Whether a candidate cell may hold a defender at all, before its ground is read: sector = the town sector of the cell (-1 outside
     * the town); node / spawn / player = distance to the nearest campaign node centre, the world spawn, the nearest player.
     */
    public static int place(int sector, double node, double spawn, double player) {
        if (sector < 0) return OUTSIDE;
        if (node < NODE_KEEP) return NODE;
        if (spawn < SPAWN_KEEP) return SPAWN;
        if (player < PLAYER_KEEP) return PLAYER;
        return OK;
    }

    /** Whether a defender stands in its town: in one of its sectors, or within the town's radius (+ slack: more for a real hull). */
    public static boolean inTown(int sector, double fromCentre, double radius, boolean real) {
        return sector >= 0 || fromCentre <= radius + (real ? REAL_SLACK : VIRTUAL_SLACK);
    }
}
