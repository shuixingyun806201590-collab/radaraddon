package com.yourname.radaraddon.dhground;

/** Tracks real outstanding MC futures even after their private subscriber has timed out or changed worlds. */
final class DhGroundObjectGenerationGate {
    private int count;
    private long epoch;
    synchronized DhGroundObjectGenerationPermit acquire(int limit) {
        if (count >= Math.max(0, Math.min(DhGroundObjectPrepareQueue.MAX_ACTIVE, limit))) return null;
        count++; return new DhGroundObjectGenerationPermit(this, epoch);
    }
    synchronized void release(long expectedEpoch) { if (expectedEpoch == epoch && count > 0) count--; }
    synchronized int count() { return count; }
    /** Only an actually stopped Minecraft server, never a world/connection/config change, permits this reset. */
    synchronized void stopped() { epoch++; count = 0; }
}
