package com.yourname.radaraddon.flight;

/** Coaxial assembly model, body +Z; component inertia is measured about its own mass center. */
public record FlightMassCenters(double dryZ,double fuelZ) {
    public static final FlightMassCenters ORIGIN=new FlightMassCenters(0,0);
    public FlightMassCenters {
        if(!Double.isFinite(dryZ)||!Double.isFinite(fuelZ))throw new IllegalArgumentException("Mass center");
    }
}
