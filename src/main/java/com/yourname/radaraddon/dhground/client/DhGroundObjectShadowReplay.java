package com.yourname.radaraddon.dhground.client;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
/** Bounded cursor for an exposed rectangle of the camera's toroidal shadow window; never scans the cache table. */
final class DhGroundObjectShadowReplay {
    final int minX, maxX, maxZ;
    int x, z;
    DhGroundObjectShadowReplay(int minX, int minZ, int maxX, int maxZ) { this.minX = x = minX; z = minZ; this.maxX = maxX; this.maxZ = maxZ; }
    boolean done() { return x >= maxX || z >= maxZ; }
    long next() { long key = DhGroundObjectChunk.key(x, z); if (++x == maxX) { x = minX; z++; } return key; }
}
