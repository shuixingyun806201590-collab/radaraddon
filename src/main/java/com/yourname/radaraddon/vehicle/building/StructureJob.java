package com.yourname.radaraddon.vehicle.building;

/** One queued seed. Only the current head carries a partially evaluated search. */
final class StructureJob implements Comparable<StructureJob> {
    final StructureSite site;
    final long seed, impact, due, order;
    final int depth;
    StructureScan scan;

    StructureJob(StructureSite site, long seed, long impact, long due, long order, int depth) {
        this.site=site;
        this.seed=seed;
        this.impact=impact;
        this.due=due;
        this.order=order;
        this.depth=depth;
    }

    @Override public int compareTo(StructureJob other) {
        int byTime=Long.compare(due, other.due);
        return byTime!=0 ? byTime : Long.compare(order, other.order);
    }
}
