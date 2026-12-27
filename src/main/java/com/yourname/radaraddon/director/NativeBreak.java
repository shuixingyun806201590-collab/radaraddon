package com.yourname.radaraddon.director;

/** Immutable server observation. Positions are world coordinates and tick is the level game time. */
public record NativeBreak(String kind, long ship, long tick, double x, double y, double z, String detail, String entity) {}
