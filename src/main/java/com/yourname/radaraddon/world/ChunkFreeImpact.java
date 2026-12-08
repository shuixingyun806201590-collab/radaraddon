package com.yourname.radaraddon.world;

import net.minecraft.world.phys.BlockHitResult;

/** Historical flight time, not asynchronous completion order, determines the first impact. */
record ChunkFreeImpact(long tick, double fraction, BlockHitResult hit, long shipId, net.minecraft.world.phys.Vec3 localPoint) {
    ChunkFreeImpact(long tick,double fraction,BlockHitResult hit,long shipId){this(tick,fraction,hit,shipId,null);}
    static ChunkFreeImpact first(ChunkFreeImpact a, ChunkFreeImpact b) {
        if (a == null) return b;
        if (b == null) return a;
        if (b.tick < a.tick || b.tick == a.tick && (b.fraction < a.fraction
                || b.fraction == a.fraction && a.shipId == 0 && b.shipId != 0)) return b;
        return a;
    }
}
