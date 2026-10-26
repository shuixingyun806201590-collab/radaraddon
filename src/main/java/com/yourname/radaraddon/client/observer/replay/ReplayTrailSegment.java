package com.yourname.radaraddon.client.observer.replay;

/** An observed pair of adjacent samples, never a guessed flight path or kill event. */
public record ReplayTrailSegment(ReplayVec3 from, ReplayVec3 to, long timeMillis, long bodyId, boolean projectile, int color) {}
