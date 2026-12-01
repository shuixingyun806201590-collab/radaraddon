package com.yourname.radaraddon.bread.cannon;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** One synchronous native launcher invocation. Admission alone is not an ammunition commit. */
final class RackNativeShot {
    final ServerLevel level;
    final BlockPos pos;
    final ServerPlayer operator;
    int admitted;
    boolean admitting;
    RackNativeShot(ServerLevel level,BlockPos pos,ServerPlayer operator) { this.level=level;this.pos=pos.immutable();this.operator=operator; }
    boolean matches(Object level,BlockPos pos) { return this.level==level && this.pos.equals(pos); }
}
