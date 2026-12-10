package com.yourname.radaraddon.dh;

/** Physical vanilla work stays counted after our subscriber times out or changes dimension. */
final class DhPoiGenerationGate {
    private int count;
    private long epoch;
    synchronized DhPoiGenerationPermit acquire(int limit) {
        if (count >= Math.max(0, Math.min(4, limit))) return null;
        count++; return new DhPoiGenerationPermit(this, epoch);
    }
    synchronized void release(long expectedEpoch) { if (epoch == expectedEpoch && count > 0) count--; }
    synchronized int count() { return count; }
    /** Only the server-stopped event, never a viewer/config/world change, resets this gate. */
    synchronized void stopped() { epoch++; count = 0; }
}
