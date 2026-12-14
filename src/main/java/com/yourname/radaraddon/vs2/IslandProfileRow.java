package com.yourname.radaraddon.vs2;

/** One measured interval. Island numbers belong to the peak observation, never to the ship. */
public record IslandProfileRow(long id, String name, String location, String structure,
        String membership, String change, String controller, long[] group, float[] history,
        float meanMs, float peakMs, float javaMs, int calls, long forces, long torques, int samples, int solo) {}
