package com.yourname.radaraddon.campaign.city;

/** CITY-1: the ground a city is planned on (game: real or generator heights; offline: a synthetic field). */
public interface CityTerrain {
    /** y of the top solid ground block (through trees and plants). */
    int ground(int x, int z);

    /** y of the water surface over the column, or Integer.MIN_VALUE where there is none. */
    int water(int x, int z);

    int seaLevel();

    /** Negative vetoes a site. Positive favours an approach with the railway beyond the road. */
    default double accessBonus(int x,int z,int radius) { return 0; }

    default boolean wet(int x, int z) {
        return water(x, z) > ground(x, z);
    }

    /** V55 hydrology of the original snapshot. Views must preserve this before draining or grading. */
    default boolean channel(int x, int z) {
        return false;
    }

    /** CITY-3: a column the virtual run found someone's block in: nothing of the city goes there. */
    default boolean blocked(int x, int z) {
        return false;
    }
}
