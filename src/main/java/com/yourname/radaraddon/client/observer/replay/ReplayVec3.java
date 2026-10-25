package com.yourname.radaraddon.client.observer.replay;

/** Immutable coordinates independent of the active Minecraft world. */
public record ReplayVec3(double x, double y, double z) {
    public boolean finite() { return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z); }
}
