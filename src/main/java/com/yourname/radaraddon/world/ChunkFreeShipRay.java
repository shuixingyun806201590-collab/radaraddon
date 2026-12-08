package com.yourname.radaraddon.world;

import com.yourname.radaraddon.vs2.NativeShipRayRequest;

/** Server-owned pending segment; no entity retained by the physics request. */
final class ChunkFreeShipRay {
    final long tick;
    final long target;
    final net.minecraft.world.phys.Vec3 from, to;
    NativeShipRayRequest request;
    int attempts = 1;
    ChunkFreeShipRay(long tick, long target, net.minecraft.world.phys.Vec3 from,
                     net.minecraft.world.phys.Vec3 to, NativeShipRayRequest request) {
        this.tick = tick;
        this.target = target;
        this.from = from;
        this.to = to;
        this.request = request;
    }
}
