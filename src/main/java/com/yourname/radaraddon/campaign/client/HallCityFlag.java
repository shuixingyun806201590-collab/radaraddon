package com.yourname.radaraddon.campaign.client;

/** World location and its projection onto the same sheet as the coast. */
public record HallCityFlag(int x, int z, float u, float v, boolean held, boolean capital) {}
