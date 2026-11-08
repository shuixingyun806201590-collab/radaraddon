package com.yourname.radaraddon.campaign.city;

/** The town's own blocks round a roof stair (CityRoofStairs; top-level: the game's tick reads through it). */
public interface CityRoofBlocks {
    /** The id there without its namespace or properties ("brick_stairs"), null for air or a block the town did not place. */
    String id(int x, int y, int z);
}
