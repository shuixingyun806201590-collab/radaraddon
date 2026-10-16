package com.yourname.radaraddon.eo;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Bounded prelaunch sensor state; never a radar authorization or a saved target lock. */
final class OpticalAiPending {
    final BlockPos rack;
    final OpticalTrack track=new OpticalTrack();
    long targetShip,launchShip,lastRequest;
    Vec3 origin,axis;
    boolean local;
    /** Infrared head (Kh-38MT): thermal channel and an INFRARED launch context, which its launcher requires. */
    boolean infrared;
    OpticalAiPending(BlockPos rack){this.rack=rack.immutable();}
}
