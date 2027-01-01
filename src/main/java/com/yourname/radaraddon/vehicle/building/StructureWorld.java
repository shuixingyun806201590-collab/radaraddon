package com.yourname.radaraddon.vehicle.building;

/** Read only loaded cells. Return a StructureScan classification, UNKNOWN at unavailable boundaries. */
@FunctionalInterface
public interface StructureWorld {
    int cell(int x, int y, int z);
}
