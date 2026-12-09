package com.yourname.radaraddon.campaign.city;

/** Stable identity of the world and the already saved city plan; no reference to a running server. */
public record CityPondIdentity(long worldSeed, long citySeed, int city, int x, int z, int radius, int planner) {}
