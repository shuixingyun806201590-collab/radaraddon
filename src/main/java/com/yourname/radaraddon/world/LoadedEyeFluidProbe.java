package com.yourname.radaraddon.world;

/** Passive carrier eye probes must not load terrain just to ask whether eyes are wet.
 * This does not change movement/collision or fluid lookup for passengers and projectiles. */
public interface LoadedEyeFluidProbe {}
