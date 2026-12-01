package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Server-only RF observation. The client receives a bearing, never this position or identity. */
public record CrewArmContact(BlockPos emitter,BlockPos rf,long ship,int kind,Vec3 point) {
    public boolean same(CrewArmContact other) { return other!=null&&emitter.equals(other.emitter)&&rf.equals(other.rf)&&ship==other.ship&&kind==other.kind; }
}
