package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8: the few block facts cover search needs. The runtime answers from loaded chunks only (an unloaded cell is "not
 * solid, not standable"); offline tests answer from a small grid. Top-level (project rule).
 */
public interface SoldierGround {
    /** A full-ish solid block that stops a round (walls, sandbags, crates). */
    boolean solid(int x, int y, int z);

    default boolean lowCover(int x,int y,int z){return solid(x,y,z);}

    /** A soldier can stand with feet in this cell: firm floor below, feet and head cells free, no water or lava. */
    boolean standable(int x, int y, int z);

    /** SOLDIER-2: sky above this cell (an open street, square or yard). Unknown (unloaded): false. */
    default boolean open(int x, int y, int z) {
        return false;
    }

    /** SOLDIER-4B3: the cell's chunk is loaded (a line through an unloaded one counts as blocked). Offline grids: always. */
    default boolean loaded(int x, int z) {
        return true;
    }
}
