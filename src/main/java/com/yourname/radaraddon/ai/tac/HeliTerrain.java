package com.yourname.radaraddon.ai.tac;

@FunctionalInterface
public interface HeliTerrain {
    /** NaN indicates an unavailable column. No synchronous loads. */
    double height(double x,double z);
    default double strip(TacV at,TacV side) {
        return Math.max(height(at.x,at.z), Math.max(height(at.x+side.x,at.z+side.z),height(at.x-side.x,at.z-side.z)));
    }
}
