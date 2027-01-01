package com.yourname.radaraddon.vehicle.building;

/** Probe a moving lower shell point relative to the same origin as the input cells. */
@FunctionalInterface
public interface StructureContact {
    boolean touches(double x, double y, double z);
}
