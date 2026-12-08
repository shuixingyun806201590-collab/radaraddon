package com.yourname.radaraddon.vs2;

/** No native handles escape the physics callback. An incomplete result is not a miss. */
public record NativeVoxelRayHit(double fraction,int x,int y,int z,boolean complete) {
    public boolean hit(){return complete && Double.isFinite(fraction);}
}
