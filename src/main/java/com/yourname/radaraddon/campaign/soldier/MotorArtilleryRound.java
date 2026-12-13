package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;

import java.util.UUID;

/** At most five rounds in a normal mission. An unloaded native shell still owns the server-wide slot. */
public final class MotorArtilleryRound {
    final UUID id, mission;
    ResourceKey<Level> dimension;
    int chunkX, chunkZ;
    Entity entity;
    // A freshly unloaded entity cannot be declared absent while its old chunk is still being unloaded.
    boolean waitForUnload;
    int absentChecks;

    MotorArtilleryRound(UUID id, UUID mission, ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        this.id = id;
        this.mission = mission;
        this.dimension = dimension;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    long chunkKey() { return ChunkPos.asLong(chunkX, chunkZ); }
}
