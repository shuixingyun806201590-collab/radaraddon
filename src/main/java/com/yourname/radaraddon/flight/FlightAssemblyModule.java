package com.yourname.radaraddon.flight;

/** Immutable coaxial cylindrical segment. Geometry and masses are gameplay data, not weapon measurements. */
public record FlightAssemblyModule(double centerZ,double length,double radius,double dryKg,double fuelKg) {
    public FlightAssemblyModule {
        if(!Double.isFinite(centerZ)||!positive(length)||!positive(radius)||!positive(dryKg)
                ||!Double.isFinite(fuelKg)||fuelKg<0)throw new IllegalArgumentException("Assembly module");
    }
    private static boolean positive(double v){return Double.isFinite(v)&&v>0;}
}
