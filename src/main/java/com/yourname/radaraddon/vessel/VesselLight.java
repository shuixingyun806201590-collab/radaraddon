package com.yourname.radaraddon.vessel;

/** Positions remain in full-resolution cell space, even when the displayed mesh is coarse. */
public record VesselLight(float x,float y,float z,int rgb,int type,float strength) {
    public static final int LAMP=0, PORT=1, STARBOARD=2, STROBE=3, EXHAUST=4;
}
