package com.yourname.radaraddon.testflight.craft;

/** Immutable server-to-Lua snapshot; never carries a world or player onto the Lua thread. */
public record CraftFrame(long deadline, boolean manual, double throttle, double pitch, double roll,
                         double lookX, double lookY, double lookZ) {
    public boolean live() { return System.nanoTime() - deadline < 0; }
}
