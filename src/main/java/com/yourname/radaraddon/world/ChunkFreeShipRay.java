package com.yourname.radaraddon.world;

import com.yourname.radaraddon.vs2.NativeShipRayRequest;

/** Server-owned pending segment; no entity retained by the physics request. */
final class ChunkFreeShipRay {
    final long tick;
    final NativeShipRayRequest request;
    ChunkFreeShipRay(long tick, NativeShipRayRequest request) {
        this.tick = tick;
        this.request = request;
    }
}
