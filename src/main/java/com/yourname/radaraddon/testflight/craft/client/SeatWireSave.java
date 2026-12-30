package com.yourname.radaraddon.testflight.craft.client;

@FunctionalInterface
public interface SeatWireSave {
    void apply(int[] keys, int toggleMask, String[] notes);
}
