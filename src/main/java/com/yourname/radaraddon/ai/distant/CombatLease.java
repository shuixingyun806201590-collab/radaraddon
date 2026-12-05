package com.yourname.radaraddon.ai.distant;

import net.minecraft.server.level.ServerLevel;

/** One server's VS id. Ticket mutations are confined to the server thread. */
final class CombatLease {
    final ServerLevel level;
    final Object owner;
    volatile boolean revoked;
    volatile int band;
    long checked;
    long lastWingAssessment;
    CombatLease(ServerLevel level, Object owner, long checked, int band) {
        this.level = level;
        this.owner = owner;
        this.checked = checked;
        this.lastWingAssessment = checked - 1;
        this.band = band;
    }
}
