package com.yourname.radaraddon.campaign.rail;

/**
 * RAIL-1: the ground a railway is planned over. Pure interface: the game implements it on a zone's ground snapshot (or loaded chunks),
 * the offline checks on terrain dumps and synthetic fields. Never loads a chunk.
 */
public interface RailTerrain {
    /** y of the top solid ground block (through trees and plants). */
    int ground(int x, int z);

    /** y of the water surface over the column, or Integer.MIN_VALUE where there is none. */
    int water(int x, int z);

    /** The line never enters: towns (but their station's way out), villages, campaign ground, the world's edge. */
    default boolean blocked(int x, int z) {
        return false;
    }

    /** The top block of a road's pavement or shoulder at this column (a level crossing lays the track on it), MIN_VALUE: no road. */
    default int road(int x, int z) {
        return Integer.MIN_VALUE;
    }

    default boolean wet(int x, int z) {
        return water(x, z) > ground(x, z);
    }

    /** CITY-28: an extra cost per block of line over this column (a town's spur keeps to its edge); 0 for a line across the land. */
    default double cost(int x, int z) {
        return 0;
    }
}
