package com.yourname.radaraddon.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Server-thread-only, bounded by the player's original vanilla view, never the shipyard. */
final class FlightChunkPlayer {
    final ServerLevel world;
    final FlightRadiusState radius;
    final LongOpenHashSet known = new LongOpenHashSet(), sent = new LongOpenHashSet();
    Vec3 previous;
    double vx, vy, vz, agl = Double.NaN;
    int cx, cz, original, told = -1, landingX, landingZ;
    boolean landing, recovering;
    /** Chunks inside the current radius were still owed at the end of the last step. */
    boolean ringPending;
    boolean recoveryDebt, recoveryBusy;
    boolean meshCoverage;
    boolean toldActive;
    int toldOriginal;
    long lastTick, held, unloaded, delivered;
    long sendTick = Long.MIN_VALUE;
    int pacedInTick, peakPaced;

    FlightChunkPlayer(ServerLevel level, int view, long tick) {
        world = level;
        original = view;
        radius = new FlightRadiusState(view, tick);
        lastTick = tick;
    }

    boolean active() { return radius.active(original) || recovering; }
}
