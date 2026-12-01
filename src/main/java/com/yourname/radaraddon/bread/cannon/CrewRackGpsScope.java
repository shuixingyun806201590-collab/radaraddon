package com.yourname.radaraddon.bread.cannon;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** One authorized synchronous launch intent; no nearby-entity search and no global pending GPS. */
final class CrewRackGpsScope {
    final ServerLevel level;
    final BlockPos source;
    final ServerPlayer operator;
    final Vec3 point;
    boolean admitting;
    CrewRackGpsScope(ServerLevel level,BlockPos source,ServerPlayer operator,Vec3 point) {
        this.level=level;this.source=source.immutable();this.operator=operator;this.point=point;
    }
    boolean matches(ServerLevel level,BlockPos source) { return this.level==level && this.source.equals(source); }
}
