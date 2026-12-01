package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** One exact native rack trigger, with its real antenna/session/lock generation frozen before creation. */
final class CrewRackRadarScope {
    final ServerLevel level;
    final BlockPos source,sensor;
    final ServerPlayer operator;
    final long vehicle,target;
    final int role;
    final CompoundTag cue;
    boolean admitting;
    CrewRackRadarScope(ServerLevel level,BlockPos source,ServerPlayer operator,long vehicle,int role,CrewRadarSession session) {
        this.level=level;this.source=source.immutable();this.operator=operator;this.vehicle=vehicle;this.role=role;
        this.sensor=session.antenna.getBlockPos().immutable();this.target=session.memory.locked();
        this.cue=CrewRadarLaunch.cue(vehicle,session);
    }
    boolean matches(ServerLevel level,BlockPos source) { return this.level==level && this.source.equals(source); }
}
