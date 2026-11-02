package com.yourname.radaraddon.campaign.city;

/** CITY-1: the ground a city is planned on (game: real or generator heights; offline: a synthetic field). */
public interface CityTerrain {
    /** y of the top solid ground block (through trees and plants). */
    int ground(int x, int z);

    /** y of the water surface over the column, or Integer.MIN_VALUE where there is none. */
    int water(int x, int z);

    int seaLevel();

    default boolean wet(int x, int z) {
        return water(x, z) > ground(x, z);
    }
}
