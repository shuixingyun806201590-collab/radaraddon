package com.yourname.radaraddon.ai.coordination;

/** Block coordinates; an unbound point has no town or sector. */
public record RegionGoal(int x, int z, int town, int sector) {
    public double distance(double px, double pz) { return Math.hypot(px - x - .5, pz - z - .5); }
}
