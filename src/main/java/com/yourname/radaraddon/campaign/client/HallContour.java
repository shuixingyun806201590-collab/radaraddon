package com.yourname.radaraddon.campaign.client;

/** A segment of the coast, inland distance bands or fallback sector border. */
public record HallContour(float u1, float v1, float u2, float v2, boolean coast) {}
