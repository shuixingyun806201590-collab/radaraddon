package com.yourname.radaraddon.ai.ground.guards;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** A casualty belongs to this core and this physical hull, never merely to a reusable TAOV pool number. */
final class GroundGuardLife {
    final ServerLevel level;
    final long shipId;
    final Object ship;
    final GroundCoreBlockEntity core;
    final String model;
    AIManagerBlockEntity manager;
    BlockPos mount;
    long seen, nextParts, deadAt, nextRetry;
    int failures;
    double hp = Double.NaN;
    boolean dead, campaignSettled, cleanupDone, coreDestroyed;
    com.yourname.radaraddon.ai.ground.debris.ThrownTurretEntity hullWreck;

    GroundGuardLife(ServerLevel level, long shipId, Object ship, GroundCoreBlockEntity core, String model, long now) {
        this.level = level; this.shipId = shipId; this.ship = ship; this.core = core; this.model = model; seen = now;
    }
}
