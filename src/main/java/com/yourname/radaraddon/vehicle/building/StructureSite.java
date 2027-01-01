package com.yourname.radaraddon.vehicle.building;

/** World reads and the single commit point stay on the owning thread. */
interface StructureSite extends StructureWorld {
    boolean detach(StructureCluster cluster, long impact);
}
