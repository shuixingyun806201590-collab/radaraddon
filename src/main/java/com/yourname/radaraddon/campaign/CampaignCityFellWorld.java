package com.yourname.radaraddon.campaign;

import net.minecraft.world.level.block.state.BlockState;

/**
 * CITY-15: what {@link CampaignCityFelling} reads and changes in the world. In the game {@link CampaignCityFellLevel} (a server
 * level, loaded chunks only); offline the felling check's own small world (tools/ai/city-tests/terrain/CityFellingCheck).
 */
interface CampaignCityFellWorld {
    /** The column's chunk is loaded (nothing is known, or changed, elsewhere). */
    boolean loaded(int x, int z);

    /** The column's highest block that is not air (the WORLD_SURFACE heightmap). */
    int top(int x, int z);

    /** Including vines, bamboo, cocoa and nests above the built columns. */
    default boolean mayHaveParts(int x, int y, int z) { return true; }

    /** Conservative section predicate, valid only during one read-only canopy pass. */
    default boolean mayHaveCanopy(int x, int y, int z) { return true; }

    /** A block in a loaded chunk. */
    BlockState get(int x, int y, int z);

    /** Not a campaign village's block and not a protected component: the town may take it down. */
    boolean natural(int x, int y, int z);

    /** Sets air there, telling the neighbours (vines and fruit on it drop, canopy beyond decays). */
    void clear(int x, int y, int z);
}
