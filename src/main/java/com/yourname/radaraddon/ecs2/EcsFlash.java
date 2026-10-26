package com.yourname.radaraddon.ecs2;

/** A short-lived PPI marker (hit / lost / miss) at the last measured position, relative to the console. */
public record EcsFlash(EcsLogCode code, float dx, float dy, float dz, long tick) {}
