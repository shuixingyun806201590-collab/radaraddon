package com.yourname.radaraddon.beampd.client;

import net.minecraft.world.phys.Vec3;

/** LZ-1 per-turret client bookkeeping for sounds / impact effects (phase last seen, kills last seen). Top-level. */
final class BeamPdClientState {
    int phase = -1;
    int kills = -1;
    Vec3 lastTo;
    BeamPdSound start, loop;

    void stop() {
        if (start != null) start.finish();
        if (loop != null) loop.finish();
        start = null;
        loop = null;
    }
}
