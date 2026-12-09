package com.yourname.radaraddon.dhground;

import net.minecraft.server.level.ServerLevel;

/** Server-thread world lifecycle. Workers receive snapshots, never this holder. */
final class DhGroundObjectWorld {
    final ServerLevel level;
    final DhGroundObjectStore store;
    final long epoch;
    long lastWanted;
    DhGroundObjectWorld(ServerLevel level, DhGroundObjectStore store, long epoch, long tick) {
        this.level = level; this.store = store; this.epoch = epoch; this.lastWanted = tick;
    }
}
