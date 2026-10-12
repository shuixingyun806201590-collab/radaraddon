package com.yourname.radaraddon.flight;

/** Fixed two-stage schedule. Acceleration inputs determine force at the initial wet mass once. */
public record FlightAssemblyEngine(double boostSeconds,double sustainSeconds,double boostAcceleration,
        double sustainAcceleration,double boostFuelFraction) {
    public FlightAssemblyEngine {
        if(!positive(boostSeconds)||!positive(sustainSeconds)||!positive(boostAcceleration)||!positive(sustainAcceleration)
                ||!Double.isFinite(boostFuelFraction)||boostFuelFraction<=0||boostFuelFraction>=1)
            throw new IllegalArgumentException("Assembly engine");
    }
    private static boolean positive(double v){return Double.isFinite(v)&&v>0;}
}
