package com.yourname.radaraddon.gps;

/** Worker-visible cancellation identity. Does not retain a level/server/player. */
final class GpsSeedEpoch {
    final long id;final GpsSeedBlueprint blueprint;volatile boolean active=true;
    GpsSeedEpoch(long id,GpsSeedBlueprint blueprint){this.id=id;this.blueprint=blueprint;}
}
