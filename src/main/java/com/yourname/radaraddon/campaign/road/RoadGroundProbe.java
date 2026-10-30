package com.yourname.radaraddon.campaign.road;

/**
 * The real ground a section is built on (loaded chunks in the game, the synthetic height field offline). Column classes
 * follow CampaignBases.clearable: natural blocks may be cleared or replaced, anything that looks like a player's stays.
 */
public interface RoadGroundProbe {
    int AIR = 0, FLUID = 1, PLANT = 2, NATURAL = 3, KEEP = 4;

    /** First free y above the real ground (through vegetation and leaves; water counts as free). */
    int floor(int x, int z);

    /** What stands at a block: AIR, FLUID, PLANT (replaceable / leaves / logs), NATURAL (dirt, stone, sand...), KEEP (player, block entity, protected, bedrock). */
    int classify(int x, int y, int z);

    /** RD-3: a natural tree block (log or non-persistent leaves) the road may fell; never true for a KEEP block. */
    default boolean tree(int x, int y, int z) {
        return false;
    }

    /** RD-3: a natural block that falls when unsupported (sand, gravel): a cut must not leave one over a removed block. */
    default boolean falls(int x, int y, int z) {
        return false;
    }

    /** Lowest and highest buildable y. */
    int minY();

    int maxY();
}
